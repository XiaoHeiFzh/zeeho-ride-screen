package io.github.shaonialife.carptocar.zeeho

import android.content.Context
import android.os.SystemClock
import io.github.shaonialife.carptocar.carlife.CarLifeHijack
import io.github.shaonialife.carptocar.video.H264Sps
import io.github.shaonialife.carptocar.video.VideoSink
import java.util.concurrent.atomic.AtomicBoolean

/** Receives a local CarLife+ stream without depending on dashboard Wi-Fi or a PXC session. */
class ZeehoSourceController(
    private val port: Port,
    private val preview: Preview,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val onFrame: (ByteArray, Boolean, Long?) -> Unit,
    private val onCsd: (ByteArray) -> Unit,
    private val onRestart: (String) -> Unit,
) : VideoSink {
    companion object {
        const val TOUCH_CANVAS_WIDTH = 1024
        const val TOUCH_CANVAS_HEIGHT = 480
        const val REQUESTED_FPS = 20
    }
    interface Port {
        val isActive: Boolean
        val actualStreamSize: Pair<Int, Int>?
        fun prewarm()
        fun attach(sink: VideoSink)
        fun detach()
        fun stop()
        fun requestKeyframe()
        fun touch(x: Int, y: Int, down: Boolean): Boolean
    }

    interface Preview {
        fun seedCsd(data: ByteArray)
        fun offer(data: ByteArray, keyFrame: Boolean)
        fun sourceRestart()
        fun stop()
    }

    private val active = AtomicBoolean(false)
    private val evidence = SourceEvidence()
    @Volatile private var size: Pair<Int, Int>? = null
    @Volatile private var latestCsd: ByteArray? = null
    @Volatile var touchPackets = 0L
        private set
    @Volatile var touchConfirmed = false
        private set

    override val isRunning: Boolean get() = active.get()

    fun start() {
        if (!active.compareAndSet(false, true)) return
        evidence.start(clock())
        size = null
        latestCsd = null
        touchPackets = 0
        touchConfirmed = false
        try {
            port.prewarm()
            port.attach(this)
        } catch (failure: Exception) {
            stop()
            throw failure
        }
    }

    fun stop() {
        if (!active.getAndSet(false)) return
        port.detach()
        port.stop()
        preview.stop()
        evidence.stop(clock())
    }

    fun snapshot(): SourceEvidence.Snapshot {
        if (active.get() && port.isActive) evidence.handshake(clock())
        return evidence.snapshot(clock())
    }

    fun requestKeyframe() = port.requestKeyframe()
    fun cachedCsd(): ByteArray? = latestCsd?.clone()

    fun touch(x: Int, y: Int, down: Boolean): Boolean {
        val sent = active.get() && port.touch(x, y, down)
        if (sent) touchPackets++
        return sent
    }

    fun confirmTouch() { if (touchPackets > 0) touchConfirmed = true }
    fun previewRendered() = evidence.previewRendered(clock())

    override fun seedCsd(annexB: ByteArray) {
        latestCsd = annexB.clone()
        size = H264Sps.parseAnnexB(annexB) ?: size
        preview.seedCsd(annexB)
        onCsd(annexB)
    }

    override fun onSourceRestart(reason: String) {
        evidence.restart(clock())
        size = null
        latestCsd = null
        preview.sourceRestart()
        onRestart(reason)
    }

    override fun noteWriteStall() = Unit

    override fun submitH264(data: ByteArray, keyFrame: Boolean, sourceTimestampMs: Long?): Boolean {
        if (!active.get() || data.size < 5 || data[0] != 0.toByte() || data[1] != 0.toByte()) return false
        val now = clock()
        if (evidence.snapshot(now).phase == SourceEvidence.Phase.STALE) {
            preview.sourceRestart()
            latestCsd?.let(preview::seedCsd)
            onRestart("视频帧停滞后恢复")
            latestCsd?.let(onCsd)
        }
        if (keyFrame) {
            val actual = H264Sps.parseAnnexB(data)
            if (actual != null && size != null && size != actual) {
                evidence.restart(clock())
                preview.sourceRestart()
                onRestart("SPS 分辨率变化")
            }
            if (actual != null) size = actual
        }
        // A negotiated canvas size is not evidence that the incoming H.264 has an SPS.
        val dimensions = size
        val idr = keyFrame && hasNal(data, 5)
        evidence.frame(dimensions?.first ?: 0, dimensions?.second ?: 0, idr, now)
        preview.offer(data, keyFrame)
        onFrame(data, keyFrame, sourceTimestampMs)
        return true
    }

    private fun hasNal(data: ByteArray, type: Int): Boolean {
        for (i in 0 until data.size - 4) {
            if (data[i] == 0.toByte() && data[i + 1] == 0.toByte() &&
                ((data[i + 2] == 1.toByte() && (data[i + 3].toInt() and 31) == type) ||
                    (data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte() && (data[i + 4].toInt() and 31) == type)))
                return true
        }
        return false
    }

    class LocalCarLifePort(private val context: Context, private val log: (String) -> Unit) : Port {
        override val isActive get() = CarLifeHijack.isActive
        override val actualStreamSize get() = CarLifeHijack.actualStreamSize
        override fun prewarm() {
            context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putInt("carlife_fps", REQUESTED_FPS).apply()
            CarLifeHijack.prewarm(context, preferredCanvas = TOUCH_CANVAS_WIDTH to TOUCH_CANVAS_HEIGHT, log = log)
            CarLifeHijack.setViewSize(TOUCH_CANVAS_WIDTH, TOUCH_CANVAS_HEIGHT)
            CarLifeHijack.setRequestedResolution(TOUCH_CANVAS_WIDTH, TOUCH_CANVAS_HEIGHT)
        }
        override fun attach(sink: VideoSink) = CarLifeHijack.attach(sink, log)
        override fun detach() = CarLifeHijack.detach()
        override fun stop() = CarLifeHijack.stop()
        override fun requestKeyframe() = CarLifeHijack.requestVideoKeyframe()
        override fun touch(x: Int, y: Int, down: Boolean) = CarLifeHijack.handleTouch(0, x, y, down)
    }
}
