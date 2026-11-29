package io.github.shaonialife.carptocar.zeeho;

import org.junit.Test;
import static org.junit.Assert.*;

public class ZeehoResumeGapTest {
    @Test public void ordinaryMonitorTicksDoNotTriggerRecovery() {
        ZeehoResumeGap detector = new ZeehoResumeGap();
        assertEquals(0, detector.tick(1_000, true));
        assertEquals(0, detector.tick(16_000, true));
        assertEquals(0, detector.tick(31_000, true));
    }

    @Test public void longPauseIsReportedOnceAndInactiveTimeIsIgnored() {
        ZeehoResumeGap detector = new ZeehoResumeGap();
        detector.tick(1_000, true);
        assertEquals(53_000, detector.tick(54_000, true));
        assertEquals(0, detector.tick(55_000, true));
        assertEquals(0, detector.tick(120_000, false));
        assertEquals(0, detector.tick(135_000, true));
    }

    @Test public void staleVideoAfterPauseNeedsOneFreshKeyframe() {
        ZeehoResumeGap detector = new ZeehoResumeGap();
        detector.tick(1_000, true);
        long pause = detector.tick(54_000, true);
        assertTrue(ZeehoResumeGap.shouldRequestKeyframe(pause, true, SourceEvidence.Phase.STALE));
        assertFalse(ZeehoResumeGap.shouldRequestKeyframe(pause, true, SourceEvidence.Phase.VIDEO_RECEIVING));
        assertFalse(ZeehoResumeGap.shouldRequestKeyframe(pause, false, SourceEvidence.Phase.STALE));
        assertFalse(ZeehoResumeGap.shouldRequestKeyframe(detector.tick(55_000, true),
                true, SourceEvidence.Phase.STALE));
    }
}
