package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertEquals
import org.junit.Test

class ZeehoP2pSignalHealthTest {
    @Test fun `one absent group observation only requests a recheck`() {
        val health = ZeehoP2pSignalHealth()
        assertEquals(ZeehoP2pSignalHealth.Decision.RECHECK, health.observe(false))
        assertEquals(ZeehoP2pSignalHealth.Decision.HEALTHY, health.observe(true))
        assertEquals(ZeehoP2pSignalHealth.Decision.RECHECK, health.observe(false))
    }

    @Test fun `two confirmed misses report loss`() {
        val health = ZeehoP2pSignalHealth()
        assertEquals(ZeehoP2pSignalHealth.Decision.RECHECK, health.observe(false))
        assertEquals(ZeehoP2pSignalHealth.Decision.LOST, health.observe(false))
    }

    @Test fun `unknown callback does not count as a disconnect`() {
        val health = ZeehoP2pSignalHealth()
        assertEquals(ZeehoP2pSignalHealth.Decision.RECHECK, health.observe(null))
        assertEquals(ZeehoP2pSignalHealth.Decision.RECHECK, health.observe(false))
        assertEquals(ZeehoP2pSignalHealth.Decision.LOST, health.observe(false))
    }
}
