package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeehoAutoRideEndPolicyTest {
    @Test fun shortLinkLossRecoversButProlongedLossEndsAutoRide() {
        val policy = ZeehoAutoRideEndPolicy()
        assertFalse(policy.tick(1_000, true, "SENDING"))
        assertFalse(policy.tick(10_000, true, "RECONNECTING"))
        assertFalse(policy.tick(50_000, true, "RECONNECTING"))
        assertFalse(policy.tick(60_000, true, "SENDING"))
        assertFalse(policy.tick(70_000, true, "RECONNECTING"))
        assertFalse(policy.tick(100_000, true, "WAIT_WIFI"))
        assertFalse(policy.tick(161_000, true, "RECONNECTING"))
        assertTrue(policy.tick(221_000, true, "RECONNECTING"))
    }

    @Test fun aPreviouslyConnectedRideKeepsItsFullWifiDiscoveryBudget() {
        val policy = ZeehoAutoRideEndPolicy()
        assertFalse(policy.tick(0, true, "SENDING"))
        assertFalse(policy.tick(10_000, true, "RECONNECTING"))
        assertFalse(policy.tick(100_000, true, "WAIT_WIFI"))
        assertFalse(policy.tick(135_000, true, "RECONNECTING"))
    }

    @Test fun manualRideNeverAutoEndsAndTerminalErrorGetsGracePeriod() {
        val policy = ZeehoAutoRideEndPolicy()
        assertFalse(policy.tick(0, false, "ERROR"))
        assertFalse(policy.tick(0, true, "WAIT_WIFI"))
        assertFalse(policy.tick(120_000, true, "WAIT_WIFI"))
        assertFalse(policy.tick(121_000, true, "ERROR"))
        assertTrue(policy.tick(152_000, true, "ERROR"))
    }
}
