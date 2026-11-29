package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeehoNfcAutoPolicyTest {
    @Test fun requiresExplicitOptInAndExactSavedP2pIdentity() {
        assertFalse(ZeehoNfcAutoPolicy.mayStart(false, true, false, false))
        assertFalse(ZeehoNfcAutoPolicy.mayStart(true, false, false, false))
        assertFalse(ZeehoNfcAutoPolicy.mayStart(true, true, true, false))
        assertFalse(ZeehoNfcAutoPolicy.mayStart(true, true, false, true))
        assertTrue(ZeehoNfcAutoPolicy.mayStart(true, true, false, false))
    }

    @Test fun rejectedWhenProfileHasNoCompleteAddress() {
        assertFalse(ZeehoNfcAutoPolicy.hasExactIdentity("ZEEHO-def456", null))
        assertFalse(ZeehoNfcAutoPolicy.hasExactIdentity("ZEEHO-def456", "aa:bb"))
        assertTrue(ZeehoNfcAutoPolicy.hasExactIdentity("ZEEHO-def456", "aa:bb:cc:dd:ee:ff"))
    }
}
