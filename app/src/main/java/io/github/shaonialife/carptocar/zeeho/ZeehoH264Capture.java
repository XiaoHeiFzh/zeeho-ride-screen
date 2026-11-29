package io.github.shaonialife.carptocar.zeeho;

import java.io.ByteArrayOutputStream;

/** User-triggered, bounded Annex-B sample for distinguishing source content from preview rendering. */
public final class ZeehoH264Capture {
    public static final class Result {
        public final byte[] data;
        public final int frames;

        private Result(byte[] data, int frames) { this.data = data; this.frames = frames; }
    }

    private final int maxBytes;
    private ByteArrayOutputStream stream;
    private byte[] csd;
    private int frames;

    public ZeehoH264Capture(int maxBytes) {
        if (maxBytes < 1) throw new IllegalArgumentException("maxBytes must be positive");
        this.maxBytes = maxBytes;
    }

    public synchronized void begin(byte[] codecConfig) {
        stream = new ByteArrayOutputStream();
        csd = codecConfig == null ? null : codecConfig.clone();
        frames = 0;
    }

    public synchronized void seedCsd(byte[] codecConfig) {
        if (stream != null && frames == 0 && codecConfig != null) csd = codecConfig.clone();
    }

    public synchronized boolean offer(byte[] frame, boolean keyFrame) {
        if (stream == null || frame == null || frame.length < 5) return false;
        if (frames == 0 && !keyFrame) return false;
        byte[] prefix = frames == 0 && !hasNal(frame, 7) ? csd : null;
        if (frames == 0 && prefix == null && !hasNal(frame, 7)) return false;
        int total = frame.length + (prefix == null ? 0 : prefix.length);
        if (total > maxBytes - stream.size()) {
            stream = null;
            csd = null;
            frames = 0;
            return false;
        }
        if (prefix != null) stream.write(prefix, 0, prefix.length);
        stream.write(frame, 0, frame.length);
        frames++;
        return true;
    }

    public synchronized Result finish() {
        Result result = stream != null && frames > 0 ? new Result(stream.toByteArray(), frames) : null;
        stream = null;
        csd = null;
        frames = 0;
        return result;
    }

    private static boolean hasNal(byte[] data, int type) {
        for (int i = 0; i + 4 < data.length; i++) {
            if (data[i] == 0 && data[i + 1] == 0 &&
                    ((data[i + 2] == 1 && (data[i + 3] & 31) == type) ||
                     (data[i + 2] == 0 && data[i + 3] == 1 && (data[i + 4] & 31) == type))) return true;
        }
        return false;
    }
}
