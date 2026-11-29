package io.github.shaonialife.carptocar.zeeho;

import org.junit.Test;
import static org.junit.Assert.*;

public class ZeehoDashboardPresetsTest {
    @Test public void changingPresetDoesNotReuseAnotherDashNetwork() {
        ZeehoDashboardProfile current = new ZeehoDashboardProfile("AE5i Pro", "OLD_DASH", null,
                "192.168.0.1", ZeehoDashboardProfile.Security.WPA2);
        ZeehoDashboardProfile next = ZeehoDashboardPresets.choose(1, current, null);
        assertEquals("AE4 MAX2+ · 6.2 寸", next.name);
        assertNull(next.ssid);
        assertEquals(1024, next.width);
        assertEquals(480, next.height);
    }

    @Test public void newPresetKeepsChosenTransportWithoutReusingOldPeer() {
        ZeehoDashboardProfile current = new ZeehoDashboardProfile("AE5i Pro", "ZEEHO-old", null,
                "192.168.0.1", ZeehoDashboardProfile.Security.OPEN, 1024, 480, true,
                ZeehoDashboardProfile.Kind.AE5I_PRO, ZeehoDashboardProfile.Transport.P2P,
                "02:12:34:56:78:9a");
        ZeehoDashboardProfile next = ZeehoDashboardPresets.choose(1, current, null);
        assertEquals(ZeehoDashboardProfile.Transport.P2P, next.transport);
        assertNull(next.ssid);
        assertNull(next.p2pDeviceAddress);
    }

    @Test public void customSlotRestoresItsSavedSizeAndNetwork() {
        ZeehoDashboardProfile current = new ZeehoDashboardProfile("AE5i Pro", null, null,
                "192.168.0.1", ZeehoDashboardProfile.Security.OPEN);
        ZeehoDashboardProfile custom = new ZeehoDashboardProfile("我的仪表", "CUSTOM", null,
                "192.168.1.1", ZeehoDashboardProfile.Security.OPEN, 800, 480, false);
        assertSame(custom, ZeehoDashboardPresets.choose(2, current, custom));
    }

    @Test public void legacyNamedProfileCountsAsCustom() {
        assertEquals(ZeehoDashboardProfile.Kind.CUSTOM, ZeehoDashboardProfile.legacyKind("我的旧仪表"));
        assertEquals(ZeehoDashboardProfile.Kind.AE5I_PRO, ZeehoDashboardProfile.legacyKind("AE5i Pro"));
    }

    @Test public void savedWifiSecretFollowsNetworkNotModelName() {
        ZeehoDashboardProfile one = new ZeehoDashboardProfile("AE5i Pro", "DASH", null,
                "192.168.0.1", ZeehoDashboardProfile.Security.WPA2);
        ZeehoDashboardProfile two = new ZeehoDashboardProfile("我的仪表", "DASH", null,
                "192.168.0.1", ZeehoDashboardProfile.Security.WPA2);
        ZeehoDashboardProfile other = new ZeehoDashboardProfile("我的仪表", "OTHER", null,
                "192.168.0.1", ZeehoDashboardProfile.Security.WPA2);
        assertEquals(one.credentialKey(), two.credentialKey());
        assertNotEquals(one.credentialKey(), other.credentialKey());
        assertNull(new ZeehoDashboardProfile("Unset", null, null, "192.168.0.1",
                ZeehoDashboardProfile.Security.OPEN).credentialKey());
    }

    @Test public void customSlotIdentitySurvivesPresetLookingDisplayName() {
        ZeehoDashboardProfile custom = new ZeehoDashboardProfile("AE5i Pro", "CUSTOM", null,
                "192.168.0.1", ZeehoDashboardProfile.Security.OPEN, 800, 480, false,
                ZeehoDashboardProfile.Kind.CUSTOM);
        assertEquals(ZeehoDashboardProfile.Kind.CUSTOM, custom.kind);
        assertSame(custom, ZeehoDashboardPresets.choose(2, custom, custom));
        assertNotSame(custom, ZeehoDashboardPresets.choose(0, custom, custom));
    }

    @Test public void renamedPresetRetainsItsPresetIdentity() {
        ZeehoDashboardProfile renamed = new ZeehoDashboardProfile("我的 AE5", "DASH", null,
                "192.168.0.1", ZeehoDashboardProfile.Security.OPEN, 1024, 480, true,
                ZeehoDashboardProfile.Kind.AE5I_PRO);
        assertSame(renamed, ZeehoDashboardPresets.choose(0, renamed, null));
    }

    @Test public void switchingBackRestoresThePresetOwnNetworkAndSize() {
        ZeehoDashboardProfile current = new ZeehoDashboardProfile("AE4", "AE4_WIFI", null,
                "192.168.1.1", ZeehoDashboardProfile.Security.OPEN, 800, 480, false,
                ZeehoDashboardProfile.Kind.AE4_MAX2_PLUS);
        ZeehoDashboardProfile savedAe5 = new ZeehoDashboardProfile("我的 AE5", "AE5_WIFI", null,
                "192.168.2.1", ZeehoDashboardProfile.Security.WPA2, 1024, 480, true,
                ZeehoDashboardProfile.Kind.AE5I_PRO);
        assertSame(savedAe5, ZeehoDashboardPresets.choose(0, current, savedAe5));
    }
}
