package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertEquals
import org.junit.Test

class ZeehoP2pDiscoveryPolicyTest {
    @Test fun refreshesTwiceOnlyWhenEarlyDiscoveryIsStalled() {
        assertEquals(ZeehoP2pDiscoveryPolicy.Action.NONE,
            ZeehoP2pDiscoveryPolicy.action(7_999, 7_999, 7_999, 0, false, false))
        assertEquals(ZeehoP2pDiscoveryPolicy.Action.RESTART_STALLED,
            ZeehoP2pDiscoveryPolicy.action(8_000, 8_000, 8_000, 0, false, false))
        assertEquals(ZeehoP2pDiscoveryPolicy.Action.NONE,
            ZeehoP2pDiscoveryPolicy.action(12_000, 12_000, 4_000, 1, false, false))
        assertEquals(ZeehoP2pDiscoveryPolicy.Action.RESTART_STALLED,
            ZeehoP2pDiscoveryPolicy.action(16_000, 16_000, 8_000, 1, false, false))
        assertEquals(ZeehoP2pDiscoveryPolicy.Action.NONE,
            ZeehoP2pDiscoveryPolicy.action(19_000, 19_000, 8_000, 2, false, false))
        assertEquals(ZeehoP2pDiscoveryPolicy.Action.RESTART_STALLED,
            ZeehoP2pDiscoveryPolicy.action(25_000, 25_000, 15_000, 1, false, false))
    }

    @Test fun recoversStoppedDiscoveryWithinABoundAndNeverAfterTargetFound() {
        assertEquals(ZeehoP2pDiscoveryPolicy.Action.RESTART_STOPPED,
            ZeehoP2pDiscoveryPolicy.action(30_000, 20_000, 3_000, 2, true, false))
        assertEquals(ZeehoP2pDiscoveryPolicy.Action.NONE,
            ZeehoP2pDiscoveryPolicy.action(30_000, 20_000, 3_000, 4, true, false))
        assertEquals(ZeehoP2pDiscoveryPolicy.Action.NONE,
            ZeehoP2pDiscoveryPolicy.action(8_000, 8_000, 8_000, 0, true, true))
    }

    @Test fun unrelatedPeerChangesDoNotHideTheMissingInstrument() {
        assertEquals(ZeehoP2pDiscoveryPolicy.Action.RESTART_STALLED,
            ZeehoP2pDiscoveryPolicy.action(10_000, 2_000, 10_000, 0, false, false))
        assertEquals(ZeehoP2pDiscoveryPolicy.Action.RESTART_STALLED,
            ZeehoP2pDiscoveryPolicy.action(32_000, 2_000, 16_000, 2, false, false))
    }

    @Test fun lateRefreshStopsAtFourAcceptedRequestsAndAfterTargetAppears() {
        assertEquals(ZeehoP2pDiscoveryPolicy.Action.RESTART_STALLED,
            ZeehoP2pDiscoveryPolicy.action(49_000, 20_000, 16_000, 3, false, false))
        assertEquals(ZeehoP2pDiscoveryPolicy.Action.NONE,
            ZeehoP2pDiscoveryPolicy.action(49_000, 20_000, 16_000, 4, false, false))
        assertEquals(ZeehoP2pDiscoveryPolicy.Action.NONE,
            ZeehoP2pDiscoveryPolicy.action(49_000, 20_000, 16_000, 3, false, true))
    }
}
