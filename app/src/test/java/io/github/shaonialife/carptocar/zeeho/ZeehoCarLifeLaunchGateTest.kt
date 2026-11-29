package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeehoCarLifeLaunchGateTest {
    @Test fun `ride start opens carlife once after instrument link is ready`() {
        val gate = ZeehoCarLifeLaunchGate()
        gate.arm()
        assertFalse(gate.consumeIfReady(ZeehoOutputController.Phase.STOPPED, false))
        assertFalse(gate.consumeIfReady(ZeehoOutputController.Phase.WAIT_WIFI, false))
        assertTrue(gate.consumeIfReady(ZeehoOutputController.Phase.WAIT_SOURCE, false))
        assertFalse(gate.consumeIfReady(ZeehoOutputController.Phase.WAIT_SOURCE, false))
    }

    @Test fun `existing video or failed pairing must not launch carlife`() {
        val gate = ZeehoCarLifeLaunchGate()
        gate.arm()
        assertFalse(gate.consumeIfReady(ZeehoOutputController.Phase.WAIT_SOURCE, true))
        gate.clear()
        assertFalse(gate.consumeIfReady(ZeehoOutputController.Phase.WAIT_SOURCE, false))
        gate.arm()
        assertFalse(gate.consumeIfReady(ZeehoOutputController.Phase.ERROR, false))
        assertFalse(gate.consumeIfReady(ZeehoOutputController.Phase.WAIT_SOURCE, false))
    }
}
