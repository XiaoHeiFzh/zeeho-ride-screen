package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeehoAccessibilityStateTest {
    private val pkg = "io.github.shaonialife.carptocar"
    private val service = "$pkg.zeeho.ZeehoCarLifeAutomationService"

    @Test fun secureSettingCanConfirmEnabledWhenManagerListIsEmpty() {
        val secure = "other.app/.Other:$pkg/.zeeho.ZeehoCarLifeAutomationService"
        assertTrue(ZeehoAccessibilityState.enabled(pkg, service, emptyList(), secure))
    }

    @Test fun managerAcceptsFullAndShortComponentNames() {
        assertTrue(ZeehoAccessibilityState.enabled(pkg, service, listOf("$pkg/$service"), null))
        assertTrue(ZeehoAccessibilityState.enabled(pkg, service,
            listOf("$pkg/.zeeho.ZeehoCarLifeAutomationService"), null))
    }

    @Test fun similarNameOrOtherPackageCannotEnableAutomation() {
        assertFalse(ZeehoAccessibilityState.enabled(pkg, service,
            listOf("other.app/$service"), "other.app/$service"))
        assertFalse(ZeehoAccessibilityState.enabled(pkg, service,
            emptyList(), "$pkg/.zeeho.ZeehoCarLifeAutomationServiceExtra"))
    }
}
