package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertEquals
import org.junit.Test

class ZeehoStartDecisionTest {
    private fun profile(transport: ZeehoDashboardProfile.Transport, ssid: String?, address: String?) =
        ZeehoDashboardProfile("AE5i Pro", ssid, null, "192.168.0.1",
            ZeehoDashboardProfile.Security.OPEN, 1024, 480, true,
            ZeehoDashboardProfile.Kind.AE5I_PRO, transport, address)

    @Test fun `first setup respects selected transport`() {
        assertEquals(ZeehoStartDecision.CONFIGURE_WIFI,
            ZeehoStartDecision.forProfile(profile(ZeehoDashboardProfile.Transport.WIFI, null, null)))
        assertEquals(ZeehoStartDecision.ADD_INSTRUMENT,
            ZeehoStartDecision.forProfile(profile(ZeehoDashboardProfile.Transport.P2P, null, null)))
    }

    @Test fun `remembered instrument starts connection directly`() {
        assertEquals(ZeehoStartDecision.CONNECT,
            ZeehoStartDecision.forProfile(profile(ZeehoDashboardProfile.Transport.P2P,
                "ZEEHO-abc123", "12:34:56:78:9a:bc")))
    }

    @Test fun `explicit current wifi can connect even when Android hides its SSID`() {
        assertEquals(ZeehoStartDecision.CONNECT,
            ZeehoStartDecision.forProfile(profile(ZeehoDashboardProfile.Transport.WIFI, null, null), true))
    }
}
