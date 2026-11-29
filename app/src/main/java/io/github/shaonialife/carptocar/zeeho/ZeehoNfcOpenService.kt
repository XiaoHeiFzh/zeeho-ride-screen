package io.github.shaonialife.carptocar.zeeho

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.shaonialife.carptocar.R

/** NFC field listener. Optional auto mode checks the saved instrument identity before pairing. */
class ZeehoNfcOpenService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val policy = ZeehoNfcOpenPolicy()
    private var registration: ZeehoNfcFieldRegistration? = null
    private var pendingOpen: Runnable? = null
    private val endLog = Runnable { ZeehoStages.endNfcLogSession() }

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "NFC 刷车打开骑行屏", NotificationManager.IMPORTANCE_LOW))
        ZeehoStages.initialize(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            ZeehoNfcOpenPrefs.setEnabled(this, false)
            ZeehoNfcOpenPrefs.setAutoConnect(this, false)
            ZeehoStages.log("NFC", "用户关闭 NFC 刷卡唤醒")
            stopSelf()
            return START_NOT_STICKY
        }
        if (!ZeehoNfcOpenPrefs.enabled(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        if (registration == null) {
            try {
                registration = ZeehoNfcFieldRegistration.register(this, ::onField, ::onOffHostAid)
                ZeehoStages.log("NFC", "Android 16 场强回调注册完成；等待刷卡")
                Log.i(TAG, "registration=success")
            } catch (error: Throwable) {
                val cause = error.cause ?: error
                ZeehoStages.log("NFC", "场强回调不可用：${cause.javaClass.simpleName} ${cause.message.orEmpty()}")
                Log.e(TAG, "registration=failed", cause)
                ZeehoNfcOpenPrefs.setEnabled(this, false)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        if (intent?.action == ACTION_DEBUG_SIMULATE && io.github.shaonialife.carptocar.BuildConfig.DEBUG) {
            onField(true)
            main.postDelayed({ onField(false) }, 250)
        }
        return START_STICKY
    }

    private fun onField(present: Boolean) {
        if (!ZeehoNfcOpenPrefs.enabled(this)) return
        main.removeCallbacks(endLog)
        ZeehoStages.beginNfcLogSession()
        ZeehoStages.log("NFC", "读卡器场强${if (present) "出现" else "消失"}")
        Log.i(TAG, "reader_field=${if (present) "present" else "lost"}")
        if (!present) main.postDelayed(endLog, 6_000)
        if (!policy.onFieldChanged(present, SystemClock.elapsedRealtime())) return
        pendingOpen?.let(main::removeCallbacks)
        val action = Runnable { pendingOpen = null; openHome() }
        pendingOpen = action
        main.postDelayed(action, OPEN_DELAY_MILLIS)
    }

    private fun onOffHostAid(aid: String, element: String) {
        main.removeCallbacks(endLog)
        ZeehoStages.beginNfcLogSession()
        ZeehoStages.log("NFC", "安全元件卡片应用被选择：AID=$aid，元件=$element；待实车确认是否为极核电动车 NFC")
        Log.i(TAG, "offhost_aid=$aid element=$element")
        main.postDelayed(endLog, 6_000)
    }

    private fun openHome() {
        if (!ZeehoNfcOpenPrefs.enabled(this)) return
        val profile = ZeehoStages.profile(this)
        val exactIdentity = profile.transport == ZeehoDashboardProfile.Transport.P2P &&
            ZeehoNfcAutoPolicy.hasExactIdentity(profile.ssid, profile.p2pDeviceAddress)
        val auto = ZeehoNfcAutoPolicy.mayStart(ZeehoNfcOpenPrefs.autoConnect(this), exactIdentity,
            ZeehoStages.isOutputRunning(), ZeehoStages.isSourceRunning())
        ZeehoStages.log("NFC", "刷卡候选：自动模式=${ZeehoNfcOpenPrefs.autoConnect(this)}，" +
            "已登记仪表身份=$exactIdentity，已有会话=${ZeehoStages.isOutputRunning() || ZeehoStages.isSourceRunning()}；" +
            "${if (auto) "打开首页后搜索已登记仪表" else "只打开首页"}")
        val overlayGranted = Settings.canDrawOverlays(this)
        ZeehoStages.log("NFC", "刷卡结束，尝试打开骑行屏；后台弹窗权限=$overlayGranted")
        val launch = Intent(this, ZeehoHomeActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (auto) launch.putExtra(ZeehoHomeActivity.EXTRA_NFC_AUTO_CONNECT, true)
        runCatching { startActivity(launch) }
            .onFailure {
                ZeehoStages.log("NFC", "系统拒绝后台打开：${it.javaClass.simpleName}")
                Log.e(TAG, "launch=failed", it)
            }
            .onSuccess { Log.i(TAG, "launch=requested overlay=$overlayGranted") }
        main.postDelayed({
            if (!ZeehoStages.uiVisible) {
                ZeehoStages.log("NFC", "后台打开后首页未显示；已发通知供手动进入")
                notifyOpenFallback(launch)
            }
        }, 3_000)
    }

    private fun notifyOpenFallback(launch: Intent) {
        getSystemService(NotificationManager::class.java)
            .notify(FALLBACK_NOTIFICATION_ID, NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("已检测到 NFC 刷卡")
                .setContentText("点此打开骑行屏")
                .setContentIntent(PendingIntent.getActivity(this, 1, launch,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build())
    }

    override fun onDestroy() {
        pendingOpen?.let(main::removeCallbacks)
        main.removeCallbacks(endLog)
        ZeehoStages.endNfcLogSession()
        registration?.let { runCatching { it.close() } }
        registration = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, ZeehoHomeActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 2,
            Intent(this, ZeehoNfcOpenService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("骑行屏正在等待 NFC 刷车")
            .setContentText(if (ZeehoNfcOpenPrefs.autoConnect(this))
                "刷卡后寻找已登记的极核仪表" else "刷卡后打开骑行屏")
            .setContentIntent(open)
            .addAction(0, "关闭 NFC 唤醒", stop)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val ACTION_STOP = "io.github.shaonialife.carptocar.zeeho.NFC_OPEN_STOP"
        const val ACTION_DEBUG_SIMULATE = "io.github.shaonialife.carptocar.zeeho.NFC_OPEN_DEBUG_SIMULATE"
        private const val CHANNEL = "zeeho_nfc_open"
        private const val TAG = "ZeehoNfcOpen"
        private const val NOTIFICATION_ID = 2060
        private const val FALLBACK_NOTIFICATION_ID = 2061
        private const val OPEN_DELAY_MILLIS = 1_200L

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, ZeehoNfcOpenService::class.java))
        }
    }
}
