package io.github.shaonialife.carptocar.zeeho;

/** Detects a long gap between foreground-service monitor ticks. */
public final class ZeehoResumeGap {
    private static final long LONG_GAP_MILLIS = 30_000;
    private long lastTickMillis;

    public long tick(long nowMillis, boolean sessionActive) {
        if (!sessionActive) {
            lastTickMillis = 0;
            return 0;
        }
        long gap = lastTickMillis > 0 && nowMillis >= lastTickMillis
                ? nowMillis - lastTickMillis : 0;
        lastTickMillis = nowMillis;
        return gap >= LONG_GAP_MILLIS ? gap : 0;
    }

    public static boolean shouldRequestKeyframe(long missedMillis, boolean sourceRunning,
                                                SourceEvidence.Phase phase) {
        return missedMillis > 0 && sourceRunning && phase == SourceEvidence.Phase.STALE;
    }
}
