package io.github.shaonialife.carptocar.zeeho;

/** Keeps a PXC pull session fed with a decodable still frame during short CarLife video gaps. */
public final class ZeehoFrameKeepalive {
    private static final long INTERVAL_MS = 1_000;
    private byte[] keyframe;
    private long lastSentAt;

    public synchronized void sent(byte[] frame, boolean isKeyframe, long now) {
        lastSentAt = now;
        // A repeated IDR must carry its decoder configuration; an IDR without SPS may be
        // undecodable after the display resets its codec during a source interruption.
        if (isKeyframe && hasNal(frame, 7) && hasNal(frame, 5)) keyframe = frame.clone();
    }

    public synchronized byte[] frameDue(long now) {
        return keyframe != null && now - lastSentAt >= INTERVAL_MS ? keyframe.clone() : null;
    }

    public synchronized void held(long now) { lastSentAt = now; }

    public synchronized boolean hasFrame() { return keyframe != null; }

    /** A brief video gap does not invalidate the last decoded still frame. */
    public synchronized void sourceRestart(String reason) {
        if (!"视频帧停滞后恢复".equals(reason)) reset();
    }

    public synchronized void reset() { keyframe = null; lastSentAt = 0; }

    private static boolean hasNal(byte[] data, int type) {
        for (int i = 0; i + 4 < data.length; i++) {
            if (data[i] == 0 && data[i + 1] == 0 &&
                    ((data[i + 2] == 1 && (data[i + 3] & 31) == type) ||
                     (data[i + 2] == 0 && data[i + 3] == 1 && (data[i + 4] & 31) == type))) return true;
        }
        return false;
    }
}
