package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeehoCarLifeLaunchTargetTest {
    @Test fun `OnePlus Car Plus is selected without Honor packages`() {
        assertEquals(ZeehoCarLifeLaunchTarget.ONEPLUS,
            ZeehoCarLifeLaunchTarget.detect(setOf("com.oplus.ocar", "com.baidu.carlife.oppo")))
    }

    @Test fun `Honor remains preferred when both vehicle apps exist`() {
        assertEquals(ZeehoCarLifeLaunchTarget.HONOR,
            ZeehoCarLifeLaunchTarget.detect(setOf("com.hihonor.auto", "com.baidu.carlife.honor", "com.oplus.ocar")))
    }

    @Test fun `missing host is not treated as launchable`() {
        assertEquals(null, ZeehoCarLifeLaunchTarget.detect(setOf("com.baidu.carlife.oppo")))
    }

    @Test fun `Xiaomi and vivo hosts can be selected without a Baidu package`() {
        assertEquals(ZeehoCarLifeLaunchTarget.XIAOMI,
            ZeehoCarLifeLaunchTarget.detect(setOf("com.miui.carlink")))
        assertEquals(ZeehoCarLifeLaunchTarget.VIVO,
            ZeehoCarLifeLaunchTarget.detect(setOf("com.vivo.carlauncher")))
    }

    @Test fun `Honor uses accessibility regardless of automatic or explicit selection`() {
        assertTrue(ZeehoCarLifeLaunchTarget.HONOR.requiresAccessibility)
        assertFalse(ZeehoCarLifeSourcePrefs.directEntry(ZeehoCarLifeLaunchTarget.HONOR))
    }

    @Test fun `other OEM hosts launch directly without accessibility`() {
        assertFalse(ZeehoCarLifeLaunchTarget.ONEPLUS.requiresAccessibility)
        assertFalse(ZeehoCarLifeLaunchTarget.XIAOMI.requiresAccessibility)
        assertFalse(ZeehoCarLifeLaunchTarget.VIVO.requiresAccessibility)
        assertTrue(ZeehoCarLifeSourcePrefs.directEntry(ZeehoCarLifeLaunchTarget.ONEPLUS))
        assertTrue(ZeehoCarLifeSourcePrefs.directEntry(ZeehoCarLifeLaunchTarget.XIAOMI))
        assertTrue(ZeehoCarLifeSourcePrefs.directEntry(ZeehoCarLifeLaunchTarget.VIVO))
    }
}
