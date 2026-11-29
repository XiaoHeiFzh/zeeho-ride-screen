package io.github.shaonialife.carptocar.zeeho

import android.content.Context
import android.os.SystemClock
import android.view.Surface
import io.github.shaonialife.carptocar.carlife.CarLifeHijack
import java.io.File

/** Process-level owner of the two stages. Output subscribes to source, never owns it. */
object ZeehoStages {
    internal val carLifeLaunchGate = ZeehoCarLifeLaunchGate()
    @Volatile var uiVisible: Boolean = false
    @Volatile var selectedNetworkHandle: Long? = null
    @Volatile private var source: ZeehoSourceController? = null
    @Volatile private var localAudio: ZeehoLocalAudioOutput? = null
    @Volatile var audioTestStatus: String = "可播放测试音检查手机或蓝牙耳机"
        private set
    @Volatile private var output: ZeehoOutputController? = null
    private data class PendingOutput(val context: Context, val diagnostic: Boolean, val networkHandle: Long?)
    @Volatile private var pendingOutput: PendingOutput? = null
    @Volatile private var historyStore: ZeehoSourceHistoryStore? = null
    @Volatile private var profileStore: ZeehoDashboardProfileStore? = null
    @Volatile private var secretStore: ZeehoSecretStore? = null
    @Volatile private var sessionLogStore: ZeehoSessionLogStore? = null
    @Volatile private var activeLogSessionId: String? = null
    @Volatile private var nfcLogActive = false
    @Volatile private var carlifeVersion: String = "未知"
    @Volatile var sourceHistory: SourceVerification? = null
        private set
    @Volatile var sourceError: String? = null
        private set
    data class OutputSubscription(
        val onFrame: (ByteArray, Boolean, Long?) -> Unit,
        val onCsd: (ByteArray) -> Unit,
        val onRestart: (String) -> Unit,
    )
    private val outputSubscription = ZeehoSubscriptionSlot<OutputSubscription>()
    private val sourceCapture = ZeehoH264Capture(8 * 1024 * 1024)
    private val outputConfirmation = ZeehoOutputConfirmation()
    private val previewHealth = ZeehoPreviewHealth()
    private val logs = ArrayDeque<String>()
    @Volatile private var sourceSessionNumber = 0L
    private var lastSavedSourceSessionNumber = 0L

    private val preview = ZeehoPreviewDecoder(
        onError = { previewHealth.fail(it); log("源端", "手机预览失败：$it") },
        onRendered = {
            source?.previewRendered()
            saveVerification()
        },
    )

    fun initialize(context: Context) {
        if (historyStore == null) synchronized(this) {
            if (historyStore == null) {
                historyStore = ZeehoSourceHistoryStore(context)
                sourceHistory = historyStore?.load()
                profileStore = ZeehoDashboardProfileStore(context)
                secretStore = ZeehoSecretStore(context)
                sessionLogStore = ZeehoSessionLogStore(File(context.filesDir, "diagnostics/sessions"))
                // Upgrade the previous single saved password to the network-specific key.
                runCatching {
                    val key = profileStore!!.load().credentialKey()
                    val old = secretStore!!.get("dashboard_wifi")
                    if (key != null && old != null) {
                        if (!secretStore!!.contains(key)) secretStore!!.put(key, old)
                        secretStore!!.remove("dashboard_wifi")
                    }
                }.onFailure { log("仪表端", "旧网络密码迁移失败：${it.javaClass.simpleName}") }
                carlifeVersion = runCatching {
                    context.packageManager.getPackageInfo("com.baidu.carlife.honor", 0).versionName
                }.getOrNull() ?: "未知"
            }
        }
    }

    @Synchronized fun startSource(context: Context) {
        initialize(context)
        if (source?.isRunning == true) return
        beginLogSessionIfNeeded()
        val audio = ZeehoLocalAudioOutput(context.applicationContext) { log("声音", it) }
        audio.setEnabled(audioEnabled(context))
        localAudio = audio
        CarLifeHijack.setLocalAudioOutputs(audio.media, audio.navigation)
        val controller = ZeehoSourceController(
            ZeehoSourceController.LocalCarLifePort(context.applicationContext) { log("源端", it) },
            preview,
            onFrame = { data, key, time ->
                sourceCapture.offer(data, key)
                outputSubscription.get()?.onFrame?.invoke(data, key, time)
            },
            onCsd = { data ->
                sourceCapture.seedCsd(data)
                outputSubscription.get()?.onCsd?.invoke(data)
            },
            onRestart = { reason -> outputSubscription.get()?.onRestart?.invoke(reason) },
        )
        source = controller
        sourceError = null
        sourceSessionNumber++
        log("源端", "取流会话 $sourceSessionNumber 开始，等待本机 CarLife+ 画面")
        try { controller.start() }
        catch (error: Exception) {
            source = null
            CarLifeHijack.setLocalAudioOutputs(null, null)
            localAudio = null
            audio.close()
            sourceError = error.message ?: "CarLife+ 取流启动失败"
            throw error
        }
    }

    @Synchronized fun stopSource() {
        if ((output?.isRunning() == true && output?.diagnostic == false) || pendingOutput?.diagnostic == false)
            stopOutput()
        try { source?.stop() }
        finally {
            CarLifeHijack.setLocalAudioOutputs(null, null)
            localAudio?.close()
            localAudio = null
        }
        if (source != null) log("源端", "取流会话 $sourceSessionNumber 已停止")
        source = null
        endLogSessionIfIdle()
    }

    fun audioEnabled(context: Context): Boolean = context.getSharedPreferences("zeeho_audio", Context.MODE_PRIVATE)
        .getBoolean("enabled", true)

    fun setAudioEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences("zeeho_audio", Context.MODE_PRIVATE).edit().putBoolean("enabled", enabled).apply()
        localAudio?.setEnabled(enabled)
        log("声音", if (enabled) "手机本地声音已开启" else "手机本地声音已关闭")
    }

    internal fun audioStatus(): ZeehoLocalAudioOutput.Status? = localAudio?.status()

    fun testAudio(context: Context) {
        audioTestStatus = "正在播放测试音…"
        ZeehoLocalAudioOutput.playTestTone(context.applicationContext) { message ->
            audioTestStatus = message
            log("声音", message)
        }
    }

    @Synchronized fun startOutput(context: Context, diagnostic: Boolean, explicitNetworkHandle: Long? = null) {
        initialize(context)
        if (output?.isRunning() == true) return
        if (output?.isFinished() == false) {
            pendingOutput = PendingOutput(context.applicationContext, diagnostic, explicitNetworkHandle)
            log("仪表端", "旧连接正在释放，完成后继续连接仪表")
            return
        }
        beginLogSessionIfNeeded()
        output = ZeehoOutputController(context.applicationContext, diagnostic, explicitNetworkHandle).also { it.start() }
    }

    @Synchronized fun stopOutput() {
        pendingOutput = null
        output?.stop()
        endLogSessionIfIdle()
    }
    @Synchronized fun outputWorkerEnded(ended: ZeehoOutputController) {
        if (output === ended) {
            val next = pendingOutput
            pendingOutput = null
            if (next != null) startOutput(next.context, next.diagnostic, next.networkHandle)
        }
        endLogSessionIfIdle()
    }

    private fun beginLogSessionIfNeeded() {
        if (activeLogSessionId == null) activeLogSessionId = sessionLogStore?.begin("仪表桥连接")
    }

    @Synchronized fun beginAccessibilityLogSession(context: Context) {
        initialize(context)
        if (activeLogSessionId == null)
            activeLogSessionId = sessionLogStore?.begin("车联无障碍检测")
    }

    @Synchronized fun beginNfcLogSession() {
        if (activeLogSessionId == null) activeLogSessionId = sessionLogStore?.begin("NFC 感应测试")
        nfcLogActive = true
    }

    @Synchronized fun endNfcLogSession() {
        nfcLogActive = false
        endLogSessionIfIdle()
    }

    private fun endLogSessionIfIdle() {
        if (!nfcLogActive && source?.isRunning != true && !isOutputRunning() && activeLogSessionId != null) {
            sessionLogStore?.end()
            activeLogSessionId = null
        }
    }
    fun isOutputRunning(): Boolean = output?.isRunning() == true || pendingOutput != null
    fun subscribeOutput(subscription: OutputSubscription): Any = outputSubscription.replace(subscription)
    fun unsubscribeOutput(token: Any) = outputSubscription.clear(token)
    fun outputSnapshot(): ZeehoOutputController.Snapshot {
        val snapshot = output?.snapshot() ?: ZeehoOutputController.Snapshot(
            ZeehoOutputController.Phase.STOPPED, "未连接仪表", 0,
            ZeehoFramePolicy.Path.WAIT_FOR_SPS, false, 0, ZeehoVideoSize(1024, 480))
        return if (pendingOutput != null) snapshot.copy(
            phase = ZeehoOutputController.Phase.RECONNECTING,
            detail = "旧连接正在释放，完成后继续连接仪表",
        ) else snapshot
    }

    fun isSourceRunning(): Boolean = source?.isRunning == true
    fun cachedCsd(): ByteArray? = source?.cachedCsd()
    fun requestKeyframe() = source?.requestKeyframe()
    fun startSourceCapture(): Boolean {
        val current = source?.takeIf { it.isRunning } ?: return false
        sourceCapture.begin(current.cachedCsd())
        log("源端", "用户启动 5 秒原始 H.264 诊断采样（上限 8 MB）")
        current.requestKeyframe()
        return true
    }
    fun finishSourceCapture(): ZeehoH264Capture.Result? = sourceCapture.finish().also { result ->
        log("源端", if (result == null) "原始码流采样失败：未取得可导出的 IDR，或超过 8 MB 上限"
            else "原始码流采样完成：${result.frames} 帧，${result.data.size} 字节")
    }
    fun profile(context: Context): ZeehoDashboardProfile { initialize(context); return profileStore!!.load() }
    fun saveProfile(context: Context, value: ZeehoDashboardProfile) { initialize(context); profileStore!!.save(value) }
    fun customProfile(context: Context): ZeehoDashboardProfile? { initialize(context); return profileStore!!.loadCustom() }
    fun savedPreset(context: Context, kind: ZeehoDashboardProfile.Kind): ZeehoDashboardProfile? {
        initialize(context)
        return profileStore!!.loadPreset(kind)
    }
    fun saveCustomProfile(context: Context, value: ZeehoDashboardProfile) { initialize(context); profileStore!!.saveCustom(value) }
    fun credential(context: Context): String? {
        initialize(context)
        return profileStore!!.load().credentialKey()?.let(secretStore!!::get)
    }
    fun saveCredential(context: Context, value: String?) {
        initialize(context)
        val key = profileStore!!.load().credentialKey() ?: return
        if (value.isNullOrEmpty()) secretStore!!.remove(key) else secretStore!!.put(key, value)
    }
    fun identity(context: Context): PxcIdentity {
        initialize(context)
        return ZeehoIdentityStore(context, secretStore!!).loadOrCreate()
    }
    fun recordHandshake(context: Context) { initialize(context); profileStore!!.recordHandshake() }
    fun recordPicture(context: Context) { initialize(context); profileStore!!.recordConfirmedPicture() }
    fun confirmedOutputSessionId(): String? = outputConfirmation.confirmedSessionId
    fun confirmOutputPicture(context: Context, sessionId: String): Boolean {
        initialize(context)
        val current = output?.snapshot() ?: return false
        if (current.sessionId != sessionId || !outputConfirmation.confirm(current)) return false
        profileStore!!.recordConfirmedPicture()
        log("仪表端", "用户目视确认本次真实画面；会话 $sessionId")
        return true
    }
    fun lastHandshakeAt(context: Context): Long { initialize(context); return profileStore!!.lastHandshakeAt() }
    fun lastPictureAt(context: Context): Long { initialize(context); return profileStore!!.lastConfirmedPictureAt() }
    fun sourceSnapshot(): SourceEvidence.Snapshot = source?.snapshot() ?: SourceEvidence().snapshot(SystemClock.elapsedRealtime())
    fun showPreview(surface: Surface) {
        previewHealth.retry()
        preview.start(surface)
        source?.requestKeyframe()
    }
    fun previewError(): String? = previewHealth.error
    fun hidePreview() = preview.stop()
    fun touch(x: Int, y: Int, down: Boolean): Boolean = source?.touch(x, y, down) == true
    fun touchConfirmed(): Boolean = source?.touchConfirmed == true
    fun touchPackets(): Long = source?.touchPackets ?: 0
    fun confirmTouch() { source?.confirmTouch(); saveVerification() }

    fun recentLog(stage: String? = null): String = synchronized(logs) {
        logs.filter { stage == null || it.contains(" [$stage] ") }.joinToString("\n")
    }
    fun savedLogSessions(context: Context): List<ZeehoSessionLogStore.Session> {
        initialize(context)
        return sessionLogStore?.list() ?: emptyList()
    }
    fun readSavedLog(context: Context, id: String, stage: String? = null): String {
        initialize(context)
        return sessionLogStore?.read(id, stage) ?: ""
    }
    fun log(stage: String, message: String) {
        val safe = ZeehoSessionLogStore.redact(message)
        synchronized(logs) {
            if (logs.size >= 180) logs.removeFirst()
            logs.addLast("${System.currentTimeMillis()} [$stage] $safe")
        }
        sessionLogStore?.append(stage, safe)
    }

    fun logUiChange(screen: String, visible: Boolean) {
        if (!isSourceRunning() && !isOutputRunning()) return
        val sourceState = sourceSnapshot()
        val outputState = outputSnapshot()
        val age = if (sourceState.lastFrameAtMillis == 0L) "无帧"
            else "${((SystemClock.elapsedRealtime() - sourceState.lastFrameAtMillis).coerceAtLeast(0)) / 1_000}s"
        log("界面", "$screen ${if (visible) "进入前台" else "离开前台"}；" +
            "源=${sourceState.phase}/${sourceState.frames}帧/最近$age；" +
            "仪表=${outputState.phase}/${outputState.framesSent}帧")
    }

    @Synchronized private fun saveVerification() {
        val current = source ?: return
        val saved = SourceVerification.capture(current.snapshot(), System.currentTimeMillis(),
            current.touchConfirmed, carlifeVersion)
            ?: return
        val previous = sourceHistory
        if (previous != null && lastSavedSourceSessionNumber == sourceSessionNumber &&
            previous.width == saved.width && previous.height == saved.height &&
            previous.fpsMin == saved.fpsMin && previous.fpsMax == saved.fpsMax &&
            previous.carlifeVersion == saved.carlifeVersion && previous.touchConfirmed == saved.touchConfirmed &&
            saved.verifiedAtMillis - previous.verifiedAtMillis < 60_000) return
        sourceHistory = saved
        lastSavedSourceSessionNumber = sourceSessionNumber
        historyStore?.save(saved)
        log("源端", "已保存解码输出记录：${saved.width}×${saved.height}，${saved.fpsMin}–${saved.fpsMax} FPS，用户触摸确认=${saved.touchConfirmed}；画面内容未自动验证")
    }
}
