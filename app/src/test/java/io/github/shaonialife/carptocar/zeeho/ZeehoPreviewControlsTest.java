package io.github.shaonialife.carptocar.zeeho;

import org.junit.Test;
import static org.junit.Assert.*;

public class ZeehoPreviewControlsTest {
    @Test public void defaultControlsHideAfterFifteenSecondsAndCanBeReopened() {
        ZeehoPreviewControls controls = new ZeehoPreviewControls(ZeehoPreviewControls.DEFAULT_AUTO_HIDE);
        controls.show(1_000);
        assertEquals(15_000, controls.remainingMillis(1_000));
        assertFalse(controls.hideIfDue(15_999));
        assertTrue(controls.hideIfDue(16_000));
        assertFalse(controls.isVisible());
        controls.show(20_000);
        assertTrue(controls.isVisible());
        controls.hide();
        assertFalse(controls.isVisible());
    }

    @Test public void optionalAutoHideWaitsFifteenSecondsAfterLastAction() {
        ZeehoPreviewControls controls = new ZeehoPreviewControls(true);
        controls.show(1_000);
        assertEquals(15_000, controls.remainingMillis(1_000));
        controls.interact(13_000);
        assertFalse(controls.hideIfDue(27_999));
        assertTrue(controls.hideIfDue(28_000));
        assertFalse(controls.isVisible());
    }

    @Test public void holdingVoiceOrDraggingVideoPausesAutoHide() {
        ZeehoPreviewControls controls = new ZeehoPreviewControls(true);
        controls.show(1_000);
        controls.holdStart();
        assertFalse(controls.hideIfDue(50_000));
        controls.holdEnd(50_000);
        assertFalse(controls.hideIfDue(64_999));
        assertTrue(controls.hideIfDue(65_000));
    }

    @Test public void resumingPreviewClearsInterruptedHold() {
        ZeehoPreviewControls controls = new ZeehoPreviewControls(true);
        controls.show(1_000);
        controls.holdStart();
        controls.show(20_000);
        assertTrue(controls.hideIfDue(35_000));
    }
}
