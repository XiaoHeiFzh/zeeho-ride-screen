package io.github.shaonialife.carptocar.zeeho;

/** Pure monotonic-time decision for unattended source capture. */
public final class ZeehoPowerPolicy {
    private ZeehoPowerPolicy() {}
    public static boolean shouldStopSource(long nowMillis, long backgroundSinceMillis, boolean outputRunning) {
        return !outputRunning && backgroundSinceMillis > 0 && nowMillis - backgroundSinceMillis >= 300_000;
    }
    public static boolean sourceWaitExpired(long nowMillis, long waitStartedAtMillis) {
        return waitStartedAtMillis > 0 && nowMillis - waitStartedAtMillis >= 120_000;
    }
}
