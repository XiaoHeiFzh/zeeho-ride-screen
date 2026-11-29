package io.github.shaonialife.carptocar.zeeho

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import io.github.shaonialife.carptocar.R
import java.util.concurrent.Executors

/** Keeps the independently controlled source and dashboard stages alive. */
class ZeehoBridgeService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val sourceActions = Executors.newSingleThreadExecutor { work ->
        Thread(work, "zeeho-source-actions").apply { isDaemon = true }
    }
    private var backgroundSince = 0L
    private var latestStartId = 0
    private val commands = ZeehoCommandGeneration()
    private val resumeGap = ZeehoResumeGap()
    private val autoEnd = ZeehoAutoRideEndPolicy()
    private var autoRide = false
    private var lastAudioHealthAt = 0L
    private var outputWakeLock: PowerManager.WakeLock? = null
    private var lastMonitorUptime = 0L
    private val monitor = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            val uptime = SystemClock.uptimeMillis()
            val uptimeGap = if (lastMonitorUptime > 0L) uptime - lastMonitorUptime else 0L
            lastMonitorUptime = uptime
            val sourceRunning = ZeehoStages.isSourceRunning()
            val outputRunning = ZeehoStages.isOutputRunning()
            syncOutputWakeLock(outputRunning)
            val outputPhase = ZeehoStages.outputSnapshot().phase.name
            if (autoEnd.tick(now, autoRide, outputPhase)) {
                ZeehoStages.log("自动出行", "仪表输出持续异常，缓冲期已过；停止取流、投屏和声音，阶段=$outputPhase")
                autoRide = false
                commands.next()
                ZeehoStages.carLifeLaunchGate.clear()
                ZeehoStages.stopOutput()
                sourceActions.execute { ZeehoStages.stopSource() }
            }
            val missedMillis = resumeGap.tick(now, sourceRunning || outputRunning)
            if (missedMillis > 0) {
                val source = ZeehoStages.sourceSnapshot()
                val output = ZeehoStages.outputSnapshot()
                ZeehoStages.log("后台", "服务约 ${missedMillis / 1_000} 秒未被调度；" +
                    "其中系统休眠估计=${(missedMillis - uptimeGap).coerceAtLeast(0L) / 1_000} 秒，" +
                    "CPU锁=${outputWakeLock?.isHeld == true}；" +
                    "恢复时源=${source.phase}/${source.frames}帧，仪表=${output.phase}/${output.framesSent}帧")
                if (ZeehoResumeGap.shouldRequestKeyframe(missedMillis, sourceRunning, source.phase)) {
                    sourceActions.execute {
                        if (ZeehoStages.isSourceRunning() &&
                            ZeehoStages.sourceSnapshot().phase == SourceEvidence.Phase.STALE) {
                            ZeehoStages.log("源端", "后台恢复后视频仍停帧，请求 CarLife+ 新关键帧")
                            ZeehoStages.requestKeyframe()
                        }
                    }
                }
            }
            if (ZeehoStages.uiVisible || ZeehoStages.isOutputRunning()) backgroundSince = 0
            else if (ZeehoStages.isSourceRunning()) {
                if (backgroundSince == 0L) backgroundSince = now
                if (ZeehoPowerPolicy.shouldStopSource(now, backgroundSince, false)) {
                    sourceActions.execute {
                        if (!ZeehoStages.uiVisible && !ZeehoStages.isOutputRunning()) {
                            ZeehoStages.log("源端", "后台闲置五分钟，停止取流以节省电量")
                            ZeehoStages.stopSource()
                        }
                    }
                }
            }
            if (!commands.sourceStarting && !ZeehoStages.isSourceRunning() && !ZeehoStages.isOutputRunning()) {
                stopSelfResult(latestStartId); return
            }
            if (!ZeehoStages.uiVisible && ZeehoStages.isOutputRunning()) {
                val source = ZeehoStages.sourceSnapshot()
                val output = ZeehoStages.outputSnapshot()
                val age = if (source.lastFrameAtMillis == 0L) "无帧"
                    else "${((SystemClock.elapsedRealtime() - source.lastFrameAtMillis).coerceAtLeast(0)) / 1_000}s"
                ZeehoStages.log("后台", "连接仍在运行；源=${source.phase}/${source.frames}帧/最近$age；" +
                    "仪表=${output.phase}/${output.framesSent}帧；路径=${output.path}")
            }
            if (sourceRunning && now - lastAudioHealthAt >= 30_000L) {
                lastAudioHealthAt = now
                ZeehoStages.audioStatus()?.let { audio ->
                    ZeehoStages.log("声音", "链路体检：媒体收到=${audio.media.received} 写入音轨=${audio.media.played} " +
                        "队列=${audio.media.bufferedMs}ms 丢弃=${audio.media.dropped} 欠载=${audio.media.underruns} 路由=${audio.media.route}" +
                        "；导航收到=${audio.navigation.received} 写入音轨=${audio.navigation.played} " +
                        "队列=${audio.navigation.bufferedMs}ms 丢弃=${audio.navigation.dropped} 欠载=${audio.navigation.underruns} 路由=${audio.navigation.route}" +
                        listOfNotNull(audio.media.error, audio.navigation.error).firstOrNull()?.let { "；异常=$it" }.orEmpty())
                }
            }
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification())
            main.postDelayed(this, 15_000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "骑行屏连接", NotificationManager.IMPORTANCE_LOW))
        ZeehoStages.initialize(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        latestStartId = startId
        startForeground(NOTIFICATION_ID, notification())
        when (intent?.action) {
            ACTION_END_SESSION -> {
                val ticket = commands.next()
                autoRide = false
                autoEnd.reset()
                ZeehoStages.carLifeLaunchGate.clear()
                ZeehoStages.stopOutput()
                sourceActions.execute {
                    if (commands.isCurrent(ticket)) ZeehoStages.stopSource()
                    main.post {
                        if (commands.isCurrent(ticket) && !ZeehoStages.isSourceRunning() &&
                            !ZeehoStages.isOutputRunning()) stopSelfResult(startId)
                    }
                }
            }
            ACTION_STOP_SOURCE -> {
                val ticket = commands.next()
                sourceActions.execute { if (commands.isCurrent(ticket)) ZeehoStages.stopSource() }
            }
            ACTION_STOP_OUTPUT -> { commands.next(); autoRide = false; autoEnd.reset(); ZeehoStages.carLifeLaunchGate.clear(); ZeehoStages.stopOutput() }
            ACTION_START_RIDE, ACTION_START_RIDE_AUTO -> {
                commands.next()
                autoRide = intent.action == ACTION_START_RIDE_AUTO
                autoEnd.reset()
                if (autoRide) ZeehoStages.log("自动出行", "NFC 候选进入仪表身份验证；只连接本次扫描匹配的已保存地址")
                ZeehoStages.carLifeLaunchGate.arm()
                val handle = if (intent.hasExtra(EXTRA_NETWORK_HANDLE)) intent.getLongExtra(EXTRA_NETWORK_HANDLE, 0) else null
                ZeehoStages.startOutput(this, false, handle)
            }
            ACTION_START_OUTPUT, ACTION_TEST_OUTPUT -> {
                commands.next()
                autoRide = false
                autoEnd.reset()
                ZeehoStages.carLifeLaunchGate.clear()
                val test = intent.action == ACTION_TEST_OUTPUT
                val handle = if (intent.hasExtra(EXTRA_NETWORK_HANDLE)) intent.getLongExtra(EXTRA_NETWORK_HANDLE, 0) else null
                ZeehoStages.startOutput(this, test, handle)
            }
            else -> {
                val ticket = commands.beginSourceStart()
                sourceActions.execute {
                    try {
                        if (commands.isCurrent(ticket)) ZeehoStages.startSource(this)
                    }
                    catch (error: Exception) { ZeehoStages.log("源端", "启动失败：${error.javaClass.simpleName}") }
                    finally { commands.completeSourceStart(ticket) }
                }
            }
        }
        main.removeCallbacks(monitor); main.post(monitor)
        syncOutputWakeLock(ZeehoStages.isOutputRunning())
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        commands.next()
        main.removeCallbacks(monitor)
        syncOutputWakeLock(false)
        sourceActions.shutdownNow()
        ZeehoStages.stopOutput(); ZeehoStages.stopSource()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun syncOutputWakeLock(active: Boolean) {
        if (active) {
            if (outputWakeLock?.isHeld == true) return
            runCatching {
                outputWakeLock = getSystemService(PowerManager::class.java)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RidingScreen:dashboard").apply {
                        setReferenceCounted(false)
                        acquire()
                    }
                ZeehoStages.log("后台", "仪表输出运行中，已保持 CPU 唤醒")
            }.onFailure { ZeehoStages.log("后台", "CPU 保活失败：${it.javaClass.simpleName}") }
        } else if (outputWakeLock != null) {
            runCatching { if (outputWakeLock?.isHeld == true) outputWakeLock?.release() }
            outputWakeLock = null
            ZeehoStages.log("后台", "仪表输出已结束，释放 CPU 唤醒")
        }
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, ZeehoHomeActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val source = ZeehoStages.isSourceRunning()
        val output = ZeehoStages.outputSnapshot()
        val stop = PendingIntent.getService(this, 1, Intent(this, ZeehoBridgeService::class.java).setAction(ACTION_END_SESSION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stage = ZeehoNotificationState.label(output.phase, output.diagnostic, source)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("骑行屏 · $stage")
            .setContentText(if (output.phase == ZeehoOutputController.Phase.WAIT_WIFI &&
                output.detail.contains("系统 WLAN 直连"))
                "请在系统 WLAN 直连中连接仪表，连上后自动继续" else "点此查看连接状态与手机预览")
            .setContentIntent(open)
            .addAction(0, "结束本次连接", stop)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_START_SOURCE = "io.github.shaonialife.carptocar.zeeho.START_SOURCE"
        const val ACTION_START_RIDE = "io.github.shaonialife.carptocar.zeeho.START_RIDE"
        const val ACTION_START_RIDE_AUTO = "io.github.shaonialife.carptocar.zeeho.START_RIDE_AUTO"
        const val ACTION_STOP_SOURCE = "io.github.shaonialife.carptocar.zeeho.STOP_SOURCE"
        const val ACTION_START_OUTPUT = "io.github.shaonialife.carptocar.zeeho.START_OUTPUT"
        const val ACTION_TEST_OUTPUT = "io.github.shaonialife.carptocar.zeeho.TEST_OUTPUT"
        const val ACTION_STOP_OUTPUT = "io.github.shaonialife.carptocar.zeeho.STOP_OUTPUT"
        const val ACTION_END_SESSION = "io.github.shaonialife.carptocar.zeeho.END_SESSION"
        const val EXTRA_NETWORK_HANDLE = "network_handle"
        private const val CHANNEL = "zeeho_bridge"
        private const val NOTIFICATION_ID = 2059
    }
}
