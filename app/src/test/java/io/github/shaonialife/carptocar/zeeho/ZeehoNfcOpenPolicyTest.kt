package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeehoNfcOpenPolicyTest {
    @Test fun opensWhenReaderFieldEndsAndDebouncesRepeatedTaps() {
        val policy = ZeehoNfcOpenPolicy()
        assertFalse(policy.onFieldChanged(true, 1_000))
        assertTrue(policy.onFieldChanged(false, 1_400))
        assertFalse(policy.onFieldChanged(true, 2_000))
        assertFalse(policy.onFieldChanged(false, 2_300))
        assertFalse(policy.onFieldChanged(false, 3_000))
        assertFalse(policy.onFieldChanged(true, 32_000))
        assertTrue(policy.onFieldChanged(false, 32_500))
    }

    @Test fun ignoresLossWithoutDetectionAndLongReaderContact() {
        val policy = ZeehoNfcOpenPolicy()
        assertFalse(policy.onFieldChanged(false, 1_000))
        assertFalse(policy.onFieldChanged(true, 2_000))
        assertFalse(policy.onFieldChanged(true, 3_000))
        assertFalse(policy.onFieldChanged(false, 34_000))
    }
}
