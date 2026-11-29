package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeehoH264CaptureTest {
    private val csd = byteArrayOf(0, 0, 0, 1, 0x67, 1, 0, 0, 0, 1, 0x68, 1)
    private val idr = byteArrayOf(0, 0, 0, 1, 0x65, 2)
    private val delta = byteArrayOf(0, 0, 0, 1, 0x41, 3)

    @Test fun `starts at IDR and prepends cached codec configuration`() {
        val capture = ZeehoH264Capture(1024)
        capture.begin(csd)
        assertFalse(capture.offer(delta, false))
        assertTrue(capture.offer(idr, true))
        assertTrue(capture.offer(delta, false))
        val result = capture.finish()!!
        assertEquals(2, result.frames)
        assertArrayEquals(csd + idr + delta, result.data)
        assertNull(capture.finish())
    }

    @Test fun `self contained keyframe is not prefixed twice`() {
        val capture = ZeehoH264Capture(1024)
        val frame = csd + idr
        capture.begin(csd)
        assertTrue(capture.offer(frame, true))
        assertArrayEquals(frame, capture.finish()!!.data)
    }

    @Test fun `codec configuration arriving after capture start enables the first IDR`() {
        val capture = ZeehoH264Capture(1024)
        capture.begin(null)
        assertFalse(capture.offer(idr, true))
        capture.seedCsd(csd)
        assertTrue(capture.offer(idr, true))
        assertArrayEquals(csd + idr, capture.finish()!!.data)
    }

    @Test fun `fails closed when no decodable keyframe or size limit is reached`() {
        val capture = ZeehoH264Capture(16)
        capture.begin(null)
        assertFalse(capture.offer(delta, false))
        assertNull(capture.finish())
        capture.begin(csd)
        assertFalse(capture.offer(idr, true))
        assertNull(capture.finish())
    }
}
