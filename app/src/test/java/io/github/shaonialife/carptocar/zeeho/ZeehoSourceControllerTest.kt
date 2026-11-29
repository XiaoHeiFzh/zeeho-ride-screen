package io.github.shaonialife.carptocar.zeeho

import io.github.shaonialife.carptocar.video.VideoSink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeehoSourceControllerTest {
    @Test fun `frame stall restarts dependent output and waits for IDR`() {
        var now = 1_000L
        val port = FakePort().apply { active = true }
        val preview = FakePreview()
        var restarts = 0
        val source = ZeehoSourceController(port, preview, { now }, { _, _, _ -> }, {}, { restarts++ })
        source.start()
        port.sink!!.seedCsd(hex("00 00 00 01 67 42 80 28 da 00 a0 06 5a 6a 02 02 02 0d a1 42 6a"))
        repeat(6) {
            now += 200
            port.sink!!.submitH264(byteArrayOf(0, 0, 0, 1, if (it == 0) 0x65 else 0x41, 0x11), it == 0, now)
        }
        assertEquals(SourceEvidence.Phase.VIDEO_RECEIVING, source.snapshot().phase)
        now += 3_000
        port.sink!!.submitH264(byteArrayOf(0, 0, 0, 1, 0x41, 0x11), false, now)
        assertEquals(1, restarts)
        assertEquals(SourceEvidence.Phase.CONNECTED_NO_VIDEO, source.snapshot().phase)
        source.stop()
    }

    @Test fun `SPS followed only by P frames remains unverified`() {
        var now = 1_000L
        val port = FakePort().apply { active = true }
        val source = ZeehoSourceController(port, FakePreview(), { now }, { _, _, _ -> }, {}, {})
        source.start()
        port.sink!!.seedCsd(hex("00 00 00 01 67 42 80 28 da 00 a0 06 5a 6a 02 02 02 0d a1 42 6a"))
        repeat(6) {
            now += 200
            port.sink!!.submitH264(byteArrayOf(0, 0, 0, 1, 0x41, 0x11), false, now)
        }
        assertEquals(SourceEvidence.Phase.CONNECTED_NO_VIDEO, source.snapshot().phase)
        source.stop()
    }

    @Test fun `negotiated canvas without SPS is not verified video`() {
        var now = 1_000L
        val port = FakePort().apply { active = true; negotiated = 1024 to 480 }
        val source = ZeehoSourceController(port, FakePreview(), { now }, { _, _, _ -> }, {}, {})
        source.start()
        repeat(6) {
            now += 200
            port.sink!!.submitH264(byteArrayOf(0, 0, 0, 1, 0x41, 0x11), false, now)
        }
        assertEquals(SourceEvidence.Phase.CONNECTED_NO_VIDEO, source.snapshot().phase)
        source.stop()
    }

    @Test fun `source attaches and receives valid video without a dashboard`() {
        var now = 1_000L
        val port = FakePort()
        val preview = FakePreview()
        var forwarded = 0
        val source = ZeehoSourceController(port, preview, { now }, { _, _, _ -> forwarded++ }, {}, {})

        source.start()
        assertNotNull(port.sink)
        assertEquals(1, port.prewarms)
        port.active = true
        assertEquals(SourceEvidence.Phase.CONNECTED_NO_VIDEO, source.snapshot().phase)

        port.sink!!.seedCsd(hex("00 00 00 01 67 42 80 28 da 00 a0 06 5a 6a 02 02 02 0d a1 42 6a"))
        repeat(6) {
            now += 200
            assertTrue(port.sink!!.submitH264(byteArrayOf(0, 0, 0, 1, if (it == 0) 0x65 else 0x41, 0x11), it == 0, now))
        }
        assertEquals(SourceEvidence.Phase.VIDEO_RECEIVING, source.snapshot().phase)
        assertEquals(6, forwarded)
        assertEquals(6, preview.frames)
        source.stop()
        assertEquals(1, port.stops)
        assertEquals(SourceEvidence.Phase.STOPPED, source.snapshot().phase)
    }

    private class FakePort : ZeehoSourceController.Port {
        var sink: VideoSink? = null
        var active = false
        var prewarms = 0
        var stops = 0
        var negotiated: Pair<Int, Int>? = null
        override val isActive get() = active
        override val actualStreamSize: Pair<Int, Int>? get() = negotiated
        override fun prewarm() { prewarms++ }
        override fun attach(sink: VideoSink) { this.sink = sink }
        override fun detach() { sink = null }
        override fun stop() { stops++; active = false }
        override fun requestKeyframe() = Unit
        override fun touch(x: Int, y: Int, down: Boolean) = active
    }

    private class FakePreview : ZeehoSourceController.Preview {
        var frames = 0
        override fun seedCsd(data: ByteArray) = Unit
        override fun offer(data: ByteArray, keyFrame: Boolean) { frames++ }
        override fun sourceRestart() = Unit
        override fun stop() = Unit
    }

    private fun hex(value: String): ByteArray = value.split(' ').map { it.toInt(16).toByte() }.toByteArray()
}
