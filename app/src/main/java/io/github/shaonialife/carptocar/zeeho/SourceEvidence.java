package io.github.shaonialife.carptocar.zeeho;

/** Monotonic, source-only evidence. No dashboard socket or Android service is required. */
public final class SourceEvidence {
    public enum Phase { STOPPED, WAITING, CONNECTED_NO_VIDEO, VIDEO_RECEIVING, PREVIEW_READY, STALE }

    public static final class Snapshot {
        public final Phase phase;
        public final long frames, lastFrameAtMillis;
        public final long startedAtMillis;
        public final int width, height;
        public final int fpsCurrent, fpsMin, fpsMax;
        public final boolean previewRendered;

        private Snapshot(Phase phase, long frames, long lastFrameAtMillis,
                         long startedAtMillis, int width, int height,
                         int fpsCurrent, int fpsMin, int fpsMax, boolean previewRendered) {
            this.phase = phase; this.frames = frames; this.lastFrameAtMillis = lastFrameAtMillis;
            this.startedAtMillis = startedAtMillis;
            this.width = width; this.height = height;
            this.fpsCurrent = fpsCurrent; this.fpsMin = fpsMin; this.fpsMax = fpsMax;
            this.previewRendered = previewRendered;
        }
    }

    private boolean running, handshaken, idrSeen;
    private long frames, validFrames, firstValidAt, lastFrameAt, renderedAt, startedAt;
    private long windowStartAt, windowFrames;
    private int width, height, fpsMin, fpsMax, lastWindowFps;

    public synchronized void start(long now) { reset(); running = true; startedAt = now; }
    public synchronized void handshake(long now) { if (running) handshaken = true; }

    public synchronized void frame(int width, int height, boolean idr, long now) {
        if (!running) return;
        if (lastFrameAt > 0 && now - lastFrameAt > 2500) {
            validFrames = 0; firstValidAt = 0; renderedAt = 0; idrSeen = false;
            windowStartAt = 0; windowFrames = 0; fpsMin = 0; fpsMax = 0; lastWindowFps = 0;
        }
        frames++;
        lastFrameAt = now;
        if (width <= 0 || height <= 0) return;
        if (this.width != width || this.height != height) {
            this.width = width; this.height = height;
            validFrames = 0; firstValidAt = 0; renderedAt = 0; idrSeen = false;
            windowStartAt = 0; windowFrames = 0; fpsMin = 0; fpsMax = 0; lastWindowFps = 0;
        }
        if (idr && !idrSeen) { idrSeen = true; firstValidAt = now; windowStartAt = now; }
        if (!idrSeen) return;
        validFrames++;
        windowFrames++;
        if (windowFrames >= 2 && now - windowStartAt >= 1000) {
            lastWindowFps = rate(windowFrames, now - windowStartAt);
            fpsMin = fpsMin == 0 ? lastWindowFps : Math.min(fpsMin, lastWindowFps);
            fpsMax = Math.max(fpsMax, lastWindowFps);
            windowStartAt = now; windowFrames = 1;
        }
    }

    public synchronized void previewRendered(long now) {
        if (running && validFrames > 0) renderedAt = now;
    }

    public synchronized void restart(long now) { if (running) { reset(); running = true; startedAt = now; } }
    public synchronized void stop(long now) { running = false; }

    public synchronized Snapshot snapshot(long now) {
        Phase phase;
        if (!running) phase = Phase.STOPPED;
        else if (lastFrameAt > 0 && now - lastFrameAt > 2500) phase = Phase.STALE;
        else if (validFrames >= 5 && now - firstValidAt >= 700) {
            phase = renderedAt >= firstValidAt ? Phase.PREVIEW_READY : Phase.VIDEO_RECEIVING;
        } else phase = handshaken ? Phase.CONNECTED_NO_VIDEO : Phase.WAITING;
        int current = windowFrames >= 2 && lastFrameAt - windowStartAt >= 500
                ? rate(windowFrames, lastFrameAt - windowStartAt) : lastWindowFps;
        int provisional = validFrames >= 2 && lastFrameAt - firstValidAt >= 700
                ? rate(validFrames, lastFrameAt - firstValidAt) : 0;
        int minimum = fpsMin == 0 ? provisional : fpsMin;
        int maximum = fpsMax == 0 ? provisional : fpsMax;
        return new Snapshot(phase, frames, lastFrameAt, startedAt, width, height,
                phase == Phase.STALE || phase == Phase.STOPPED ? 0 : (current == 0 ? provisional : current),
                minimum, maximum,
                renderedAt >= firstValidAt && renderedAt > 0);
    }

    private static int rate(long frames, long durationMillis) {
        return (int) Math.min(240, Math.round((frames - 1) * 1000.0 / Math.max(1, durationMillis)));
    }

    private void reset() {
        handshaken = false; frames = 0; validFrames = 0;
        firstValidAt = 0; lastFrameAt = 0; renderedAt = 0; startedAt = 0; idrSeen = false;
        width = 0; height = 0; windowStartAt = 0; windowFrames = 0;
        fpsMin = 0; fpsMax = 0; lastWindowFps = 0;
    }
}
