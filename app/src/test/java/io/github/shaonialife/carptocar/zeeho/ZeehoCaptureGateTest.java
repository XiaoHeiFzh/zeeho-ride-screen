package io.github.shaonialife.carptocar.zeeho;

import org.junit.Test;
import static org.junit.Assert.*;

public class ZeehoCaptureGateTest {
    @Test public void leavingScreenPreventsDelayedPickerLaunch() {
        ZeehoCaptureGate gate = new ZeehoCaptureGate();
        assertTrue(gate.begin());
        gate.cancel();
        assertFalse(gate.complete());
        assertTrue(gate.begin());
        assertTrue(gate.complete());
        assertFalse(gate.complete());
    }
}
