package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeehoLinkFreshnessTest {
    @Test fun `reuse requires same peer and both addresses`() {
        assertTrue(ZeehoLinkFreshness.matches("192.168.49.2", "192.168.49.1",
            "192.168.49.2", "192.168.49.1", true))
        assertFalse(ZeehoLinkFreshness.matches("192.168.49.3", "192.168.49.1",
            "192.168.49.2", "192.168.49.1", true))
        assertFalse(ZeehoLinkFreshness.matches("192.168.49.2", "192.168.49.1",
            "192.168.49.2", "192.168.49.1", false))
    }
}
