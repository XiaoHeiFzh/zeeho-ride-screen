package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeehoCarLifeAutoFlowTest {
    @Test fun `acts only while armed and follows page order`() {
        var time = 1000L
        val flow = ZeehoCarLifeAutoFlow { time }
        assertFalse(flow.active())
        flow.arm()
        assertTrue(flow.active())
        flow.advanced(ZeehoCarLifeAutoFlow.Step.NEXT)
        assertEquals(ZeehoCarLifeAutoFlow.Step.OPEN_WLAN, flow.step)
        listOf(ZeehoCarLifeAutoFlow.Step.OPEN_WLAN, ZeehoCarLifeAutoFlow.Step.NEXT,
            ZeehoCarLifeAutoFlow.Step.CONFIRM, ZeehoCarLifeAutoFlow.Step.START).forEach(flow::advanced)
        assertFalse(flow.active())
        assertEquals(ZeehoCarLifeAutoFlow.Step.DONE, flow.step)
        flow.arm()
        time += 90_000
        assertFalse(flow.active())
    }
}
