package io.github.shaonialife.carptocar.zeeho;

import org.junit.Test;
import static org.junit.Assert.*;

public class ZeehoDiagnosticActionsTest {
    @Test public void testImageCannotReplaceALiveOutputSession() {
        assertFalse(ZeehoDiagnosticActions.canSendTestImage(true));
        assertTrue(ZeehoDiagnosticActions.canSendTestImage(false));
    }

    @Test public void rawCaptureRequiresLiveSourceAndLogsPreviewIsBounded() {
        assertFalse(ZeehoDiagnosticActions.canCaptureSource(false));
        assertTrue(ZeehoDiagnosticActions.canCaptureSource(true));
        String longLog = "A".repeat(12000);
        assertTrue(ZeehoDiagnosticActions.preview(longLog).length() <= 6000);
        assertTrue(ZeehoDiagnosticActions.preview(longLog).endsWith("A".repeat(100)));
    }
}
