package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertEquals
import org.junit.Test

class ZeehoInitialTransportTest {
    @Test fun `unconfigured install starts with recommended p2p route`() {
        assertEquals(ZeehoDashboardProfile.Transport.P2P,
            ZeehoInitialTransport.choose(null, hasConfiguredWifi = false))
    }

    @Test fun `existing wifi configuration is preserved without a transport marker`() {
        assertEquals(ZeehoDashboardProfile.Transport.WIFI,
            ZeehoInitialTransport.choose(null, hasConfiguredWifi = true))
        assertEquals(ZeehoDashboardProfile.Transport.WIFI,
            ZeehoInitialTransport.choose("WIFI", hasConfiguredWifi = false))
    }

    @Test fun `explicit p2p choice is preserved`() {
        assertEquals(ZeehoDashboardProfile.Transport.P2P,
            ZeehoInitialTransport.choose("P2P", hasConfiguredWifi = true))
    }
}
