package io.github.shaonialife.carptocar.zeeho;

import org.junit.Test;
import static org.junit.Assert.*;

public class ZeehoProfileSizingTest {
    @Test public void customProfileKeepsAValidManualSize() {
        ZeehoDashboardProfile profile = new ZeehoDashboardProfile("My dash", "DASH", null,
                "192.168.0.1", ZeehoDashboardProfile.Security.OPEN, 800, 480, false);
        assertTrue(profile.valid());
        assertEquals(800, profile.width);
        assertEquals(480, profile.height);
    }

    @Test public void oddAndOversizedGeometryIsRejected() {
        assertFalse(new ZeehoDashboardProfile("Odd", null, null, "192.168.0.1",
                ZeehoDashboardProfile.Security.OPEN, 801, 480, false).valid());
        assertFalse(new ZeehoDashboardProfile("Huge", null, null, "192.168.0.1",
                ZeehoDashboardProfile.Security.OPEN, 4096, 2160, false).valid());
    }

    @Test public void automaticModeAcceptsRequestedSize() {
        ZeehoDashboardProfile profile = new ZeehoDashboardProfile("Auto", null, null,
                "192.168.0.1", ZeehoDashboardProfile.Security.OPEN, 1024, 480, true);
        assertEquals(new ZeehoVideoSize(800, 480),
                ZeehoVideoSize.negotiate(profile, 800, 480));
    }

    @Test public void manualModeRejectsMismatchedSize() {
        ZeehoDashboardProfile profile = new ZeehoDashboardProfile("Manual", null, null,
                "192.168.0.1", ZeehoDashboardProfile.Security.OPEN, 1024, 480, false);
        assertNull(ZeehoVideoSize.negotiate(profile, 800, 480));
    }

    @Test public void oldProtocolPaddingMapsToVisibleHeight() {
        ZeehoDashboardProfile profile = new ZeehoDashboardProfile("Auto", null, null,
                "192.168.0.1", ZeehoDashboardProfile.Security.OPEN, 1024, 480, true);
        assertEquals(new ZeehoVideoSize(1024, 480),
                ZeehoVideoSize.negotiate(profile, 1024, 488));
    }

    @Test public void targetAspectRatioControlsLetterbox() {
        ZeehoVideoSize.Fit fit = ZeehoVideoSize.fit(1024, 480, 800, 600);
        assertEquals(1.0f, fit.x, 0.001f);
        assertEquals(0.625f, fit.y, 0.001f);
    }

    @Test public void targetSizeControlsDirectRelay() {
        assertEquals(ZeehoFramePolicy.Path.PASSTHROUGH,
                ZeehoFramePolicy.choose(800, 480, 20f, 800, 480));
        assertEquals(ZeehoFramePolicy.Path.CONVERT,
                ZeehoFramePolicy.choose(1024, 480, 20f, 800, 480));
    }

    @Test public void largePhoneSourceCanFitAValidDashboardTarget() {
        ZeehoVideoSize.Fit fit = ZeehoVideoSize.fit(2560, 1440, 800, 480);
        assertEquals(1f, fit.x, 0.001f);
        assertEquals(0.9375f, fit.y, 0.001f);
    }
}
