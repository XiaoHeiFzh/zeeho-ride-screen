package io.github.shaonialife.carptocar.zeeho

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import java.util.concurrent.atomic.AtomicBoolean

/** Dashboard stage. Failure or stop here never tears down the Honor source. */
class ZeehoOutputController(
    private val context: Context,
    val diagnostic: Boolean,
    private val explicitNetworkHandle: Long?,
) {
    enum class Phase { STOPPED, WAIT_SOURCE, WAIT_WIFI, PXC_HANDSHAKE, WAIT_VIDEO, SENDING, RECONNECTING, ERROR }
    data class Snapshot(val phase: Phase, val detail: String, val framesSent: Long,
                        val path: ZeehoFramePolicy.Path, val diagnostic: Boolean, val thermal: Int,
                        val targetSize: ZeehoVideoSize, val sessionId: String = "")

    private val running = AtomicBoolean(false)
    @Volatile private var phase = Phase.STOPPED
    @Volatile private var detail = "未连接仪表"
    @Volatile private var sent = 0L
    @Volatile private var path = ZeehoFramePolicy.Path.WAIT_FOR_SPS
    @Volatile private var thermal = 0
    @Volatile private var targetSize = ZeehoVideoSize(1024, 480)
    private var worker: Thread? = null
    @Volatile private var finished = true
    @Volatile private var lease: ZeehoOutputLink? = null
    @Volatile private var session: ZeehoSession? = null
    @Volatile private var gate: ZeehoFrameGate? = null
    @Volatile private var transcoder: ZeehoTranscoder? = null
    @Volatile private var subscriptionToken: Any? = null
    @Volatile private var lastKeyframeRequestAt = 0L
    @Volatile private var sessionId = java.util.UUID.randomUUID().toString()

    fun snapshot() = Snapshot(phase, detail, sent, path, diagnostic, thermal, targetSize, sessionId)
    fun isRunning() = running.get()
    fun isFinished() = finished

    fun start() {
        if (!running.compareAndSet(false, true)) return
        finished = false
        sent = 0; path = ZeehoFramePolicy.Path.WAIT_FOR_SPS
        worker = Thread(::run, "zeeho-output").apply { isDaemon = true; start() }
    }

    fun stop() {
        running.set(false)
        gate?.close()
        session?.abort()
        worker?.interrupt()
        transition(Phase.STOPPED, "仪表输出已停止")
    }

    private fun run() {
        var failures = 0
        var attempts = 0
        try {
            while (running.get()) {
                if (attempts++ > 0) {
                    sessionId = java.util.UUID.randomUUID().toString()
                    sent = 0
                    path = ZeehoFramePolicy.Path.WAIT_FOR_SPS
                }
                val sentBefore = sent
                val attemptStartedAt = SystemClock.elapsedRealtime()
                var retryDelay = 0L
                try {
                    runAttempt()
                    if (running.get()) error("仪表连接已断开")
                } catch (failure: Exception) {
                    if (!running.get()) break
                    if (failure is InterruptedException) throw failure
                    failures = ZeehoOutputRecovery.nextFailureCount(
                        failures, sent > sentBefore, SystemClock.elapsedRealtime() - attemptStartedAt)
                    retryDelay = ZeehoOutputRecovery.delayMillis(failures, failure)
                    if (retryDelay == 0L) {
                        transition(Phase.ERROR, ZeehoOutputRecovery.userMessage(failure))
                        ZeehoStages.log("仪表端", "输出失败：${failure.javaClass.simpleName} · ${failure.message ?: "无详细信息"}")
                        break
                    }
                    transition(Phase.RECONNECTING, "连接暂时中断，${retryDelay / 1_000} 秒后自动重试（第 $failures 次）；可结束本次连接")
                    ZeehoStages.log("仪表端", "会话 $sessionId 自动重连第 $failures 次：${failure.javaClass.simpleName} · ${failure.message}")
                    val source = ZeehoStages.sourceSnapshot()
                    val age = if (source.lastFrameAtMillis == 0L) "无帧"
                        else "${((SystemClock.elapsedRealtime() - source.lastFrameAtMillis).coerceAtLeast(0)) / 1_000}s"
                    ZeehoStages.log("仪表端", "重连现场：源=${source.phase}/${source.frames}帧/最近$age；" +
                        "已发=$sent 帧；网络丢失=${lease?.isLost ?: "未建立"}；视频路径=$path")
                } finally {
                    releaseAttempt(closeNetwork = retryDelay == 0L || lease?.isLost == true)
                }
                if (running.get() && retryDelay > 0) Thread.sleep(retryDelay)
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            running.set(false)
            releaseAttempt(closeNetwork = true)
            finished = true
            ZeehoStages.outputWorkerEnded(this)
        }
    }

    private fun releaseAttempt(closeNetwork: Boolean) {
        detachSource()
        transcoder?.stop(); transcoder = null
        gate?.close(); gate = null
        session?.close(); session = null
        if (closeNetwork) { lease?.close(); lease = null }
    }

    private fun runAttempt() {
            val profile = ZeehoStages.profile(context)
            transition(Phase.WAIT_WIFI, if (profile.transport == ZeehoDashboardProfile.Transport.P2P)
                "正在连接仪表 WLAN 直连；如有系统配对提示请确认"
                else "寻找已记住的仪表 Wi-Fi；如有系统弹窗请确认")
            targetSize = ZeehoVideoSize(profile.width, profile.height)
            val onLost = {
                if (running.get()) {
                    detail = "仪表连接已断开；CarLife+ 取流仍保持"
                    ZeehoStages.log("仪表端", "会话 $sessionId 网络丢失")
                    gate?.close()
                }
            }
            val reusable = lease?.takeIf { it.canReuse() }
            if (reusable == null) { lease?.close(); lease = null }
            val network: ZeehoOutputLink = reusable ?: if (profile.transport == ZeehoDashboardProfile.Transport.P2P)
                ZeehoP2pLink.acquire(context, profile, onLost) { transition(Phase.WAIT_WIFI, it) }
            else ZeehoNetworkSelector(context).acquire(
                profile, explicitNetworkHandle, ZeehoStages.credential(context), onLost,
            ) ?: error("未找到匹配的仪表 Wi-Fi；请在设置中填写 SSID，或通过系统 Wi-Fi 面板连接并明确选择网络")
            lease = network
            ZeehoStages.log("仪表端", "连接方式 ${profile.transport}，本机 ${network.localIp}，仪表 ${network.targetIp}")
            if (!running.get()) return
            if (!diagnostic) {
                // The local CarLife+ sockets reset during P2P negotiation on this Honor phone.
                // Acquire the instrument link before asking that engine to stream.
                transition(Phase.WAIT_SOURCE, "仪表网络已就绪，等待 CarLife+ 真实画面；请在车联应用中选择无线 WLAN 连接")
                ZeehoStages.startSource(context)
                var waitStartedAt = SystemClock.elapsedRealtime()
                val waitGap = ZeehoResumeGap().apply { tick(waitStartedAt, true) }
                while (running.get() && !network.isLost && !sourceLive()) {
                    val now = SystemClock.elapsedRealtime()
                    val missedMillis = waitGap.tick(now, true)
                    if (missedMillis > 0) {
                        // A frozen worker cannot receive frames. Resume the wait budget when it wakes.
                        waitStartedAt = now
                        ZeehoStages.log("仪表端", "等待车联画面时后台暂停约 ${missedMillis / 1_000} 秒；重新计时并继续等待")
                    }
                    if (ZeehoPowerPolicy.sourceWaitExpired(now, waitStartedAt))
                        error("两分钟内没有收到连续的 CarLife+ 画面")
                    Thread.sleep(250)
                }
                if (network.isLost) error("仪表连接已断开")
                if (!running.get()) return
            }
            transition(Phase.PXC_HANDSHAKE, "正在与仪表建立 PXC 会话")
            val identity = ZeehoStages.identity(context)
            var attempt = 0
            var connected: ZeehoSession? = null
            while (running.get() && connected == null) {
                attempt++
                val candidate = ZeehoSession(network.localIp, network.targetIp, ZeehoPorts.DEFAULT,
                    identity, profile, { ZeehoStages.log("仪表端", it) },
                    { socket -> network.bindSocket(socket) })
                session = candidate
                if (!running.get()) { candidate.abort(); return }
                try { candidate.start(); connected = candidate }
                catch (failure: java.io.IOException) {
                    candidate.close()
                    if (!ZeehoRetryPolicy.shouldRetryHandshake(attempt, failure)) throw failure
                    detail = "仪表握手暂时无响应，正在进行最后一次重试"
                    ZeehoStages.log("仪表端", "会话 $sessionId PXC 握手第 $attempt 次失败：" +
                        "${failure.javaClass.simpleName} · ${failure.message}；准备重试")
                    Thread.sleep(1_500)
                }
            }
            val pxc = connected ?: return
            if (!running.get()) return
            targetSize = pxc.negotiatedVideoSize()
                ?: error("仪表未返回有效视频尺寸")
            ZeehoStages.log("仪表端", "协商画面尺寸：$targetSize")
            ZeehoStages.recordHandshake(context)
            val frames = ZeehoFrameGate(6)
            gate = frames
            if (diagnostic) {
                if (targetSize != ZeehoVideoSize(1024, 480))
                    error("当前测试图只适用于 1024×480；$targetSize 请使用真实车联画面测试")
                transition(Phase.WAIT_VIDEO, "正在加载独立诊断测试图（非 CarLife+ 画面）")
                val image = ZeehoTestPattern.load(context)
                detail = "测试图已加载，等待仪表拉取第一帧"
                while (running.get() && !network.isLost) {
                    pxc.sendH264(image)
                    sent++
                    if (sent == 1L) {
                        transition(Phase.SENDING, "测试图帧已发送；请在停车状态确认仪表是否显示 TEST 标识")
                    }
                    Thread.sleep(800)
                }
            } else {
                val still = ZeehoFrameKeepalive()
                attachSource(frames, still)
                transition(Phase.WAIT_VIDEO, "仪表已连接，等待 CarLife+ 新关键帧")
                ZeehoStages.cachedCsd()?.let(frames::seedCsd)
                lastKeyframeRequestAt = 0L
                requestKeyframeIfDue()
                var lastThermalAt = 0L
                var heldFrames = 0L
                fun sendStillIfDue() {
                    val now = SystemClock.elapsedRealtime()
                    val image = still.frameDue(now) ?: return
                    pxc.sendH264(image)
                    still.held(now)
                    sent++
                    heldFrames++
                    if (heldFrames == 1L || heldFrames % 5L == 0L)
                        ZeehoStages.log("仪表端", "车联视频暂时无新帧，向仪表发送保活关键帧 $heldFrames 次；P2P 会话保持中")
                }
                while (running.get() && !network.isLost) {
                    val now = SystemClock.elapsedRealtime()
                    if (!sourceLive()) {
                        if (!ZeehoOutputRecovery.waitForSource(ZeehoStages.sourceSnapshot().phase))
                            error("CarLife+ 取流已停止，请重新打开车联连接")
                        if (phase != Phase.WAIT_VIDEO) {
                            ZeehoStages.log("仪表端", "源画面停帧：保活关键帧可用=${still.hasFrame()}，已发送=$sent 帧")
                            transition(Phase.WAIT_VIDEO, "CarLife+ 画面暂时中断，正在等待自动恢复；仪表连接保持中")
                        }
                        requestKeyframeIfDue()
                        sendStillIfDue()
                        Thread.sleep(100)
                        continue
                    }
                    if (now - lastThermalAt > 5_000) {
                        lastThermalAt = now
                        thermal = runCatching { context.getSystemService(PowerManager::class.java).currentThermalStatus }.getOrDefault(0)
                        transcoder?.setLowPowerMode(thermal >= PowerManager.THERMAL_STATUS_MODERATE)
                    }
                    val frame = frames.poll(250)
                    if (frame == null) { sendStillIfDue(); continue }
                    pxc.sendH264(frame.data)
                    still.sent(frame.data, frame.keyFrame, SystemClock.elapsedRealtime())
                    sent++
                    if (phase != Phase.SENDING) {
                        transition(Phase.SENDING, "已向仪表发送视频帧；请目视确认仪表真实画面")
                    }
                }
            }
            if (network.isLost) error("仪表连接已断开")
    }

    private fun sourceLive(): Boolean = when (ZeehoStages.sourceSnapshot().phase) {
        SourceEvidence.Phase.VIDEO_RECEIVING, SourceEvidence.Phase.PREVIEW_READY -> true
        else -> false
    }

    private fun transition(next: Phase, message: String) {
        phase = next
        detail = message
        ZeehoStages.log("仪表端", if (next == Phase.ERROR) "会话 $sessionId · 输出错误"
            else "会话 $sessionId · $next · $message")
    }

    private fun attachSource(frames: ZeehoFrameGate, still: ZeehoFrameKeepalive) {
        var observed = 0L
        var firstAt = 0L
        var lastKeyframeRequestAt = 0L
        val onCsd: (ByteArray) -> Unit = { data -> frames.seedCsd(data); transcoder?.seedCsd(data) }
        val onRestart: (String) -> Unit = { reason ->
            frames.sourceRestart(); transcoder?.stop(); transcoder = null
            still.sourceRestart(reason)
            path = ZeehoFramePolicy.Path.WAIT_FOR_SPS
            observed = 0; firstAt = 0
            ZeehoStages.log("仪表端", "源画面重启：$reason")
        }
        val onFrame: (ByteArray, Boolean, Long?) -> Unit = { data, key, _ ->
            if (running.get()) {
                val state = ZeehoStages.sourceSnapshot()
                val now = SystemClock.elapsedRealtime()
                if (firstAt == 0L) firstAt = now
                observed++
                if (path == ZeehoFramePolicy.Path.WAIT_FOR_SPS && observed >= 5 && now - firstAt >= 700 &&
                    state.width > 0 && state.height > 0) {
                    val fps = observed * 1000f / (now - firstAt).coerceAtLeast(1)
                    path = ZeehoFramePolicy.chooseWithRequestedRate(state.width, state.height, fps,
                        ZeehoSourceController.REQUESTED_FPS, targetSize.width, targetSize.height)
                    ZeehoStages.log("仪表端", "视频路径：$path · 源 ${state.width}×${state.height} " +
                        "恢复窗口 ${"%.1f".format(java.util.Locale.ROOT, fps)} FPS · " +
                        "请求 ${ZeehoSourceController.REQUESTED_FPS} FPS · 仪表 $targetSize")
                    if (path == ZeehoFramePolicy.Path.CONVERT) {
                        transcoder = ZeehoTranscoder(state.width, state.height,
                            targetSize.width, targetSize.height,
                            { encoded, encodedKey -> frames.offer(encoded, encodedKey) },
                            { error ->
                                if (running.get()) {
                                    transition(Phase.ERROR, error)
                                    session?.close(); frames.close()
                                }
                            }).also { converter ->
                                ZeehoStages.cachedCsd()?.let(converter::seedCsd)
                                converter.start()
                            }
                    }
                }
                val accepted = when (path) {
                    ZeehoFramePolicy.Path.PASSTHROUGH -> frames.offer(data, key)
                    ZeehoFramePolicy.Path.CONVERT -> transcoder?.offer(data, key) ?: false
                    else -> false
                }
                if (!accepted && frames.needsKeyframe() && reserveKeyframeRequest(now)) {
                    Thread({ ZeehoStages.requestKeyframe() }, "zeeho-request-idr").apply { isDaemon = true; start() }
                }
            }
        }
        subscriptionToken = ZeehoStages.subscribeOutput(ZeehoStages.OutputSubscription(onFrame, onCsd, onRestart))
    }

    private fun detachSource() {
        subscriptionToken?.let(ZeehoStages::unsubscribeOutput)
        subscriptionToken = null
    }

    private fun requestKeyframeIfDue() {
        val now = SystemClock.elapsedRealtime()
        if (reserveKeyframeRequest(now)) ZeehoStages.requestKeyframe()
    }

    private fun reserveKeyframeRequest(now: Long): Boolean =
        synchronized(this) {
            if (now - lastKeyframeRequestAt < 8_000L) return@synchronized false
            lastKeyframeRequestAt = now
            true
        }
}
