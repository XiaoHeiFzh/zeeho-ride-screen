package io.github.shaonialife.carptocar.zeeho;

import java.util.ArrayDeque;
import java.util.Arrays;

/** Bounded H.264 queue. After loss it discards interdependent frames until a new IDR. */
public final class ZeehoFrameGate {
    public static final class Frame {
        public final byte[] data;
        public final boolean keyFrame;
        Frame(byte[] data, boolean keyFrame) { this.data = data; this.keyFrame = keyFrame; }
    }

    private final int capacity;
    private final ArrayDeque<Frame> frames = new ArrayDeque<>();
    private byte[] csd;
    private boolean waitingForIdr = true, closed;
    private long dropped;

    public ZeehoFrameGate(int capacity) {
        if (capacity < 1 || capacity > 120) throw new IllegalArgumentException("capacity 1..120");
        this.capacity = capacity;
    }

    public synchronized void seedCsd(byte[] annexB) {
        if (annexB != null && annexB.length <= 65536) csd = annexB.clone();
    }

    public synchronized boolean offer(byte[] frame, boolean keyFrame) {
        if (closed || frame == null || frame.length <= 4 || frame.length > PxcProtocol.MAX_FRAME) return false;
        if (frames.size() >= capacity) {
            dropped += frames.size() + 1;
            frames.clear(); waitingForIdr = true;
            if (!keyFrame) return false;
        }
        if (waitingForIdr && !keyFrame) { dropped++; return false; }
        if (keyFrame) waitingForIdr = false;
        byte[] data = frame;
        if (keyFrame && csd != null && !hasNal(frame, 7)) {
            data = Arrays.copyOf(csd, csd.length + frame.length);
            System.arraycopy(frame, 0, data, csd.length, frame.length);
        }
        frames.addLast(new Frame(data, keyFrame));
        notifyAll();
        return true;
    }

    public synchronized Frame poll(long timeoutMillis) throws InterruptedException {
        long deadline = System.currentTimeMillis() + Math.max(0, timeoutMillis);
        while (frames.isEmpty() && !closed) {
            long remaining = deadline - System.currentTimeMillis();
            if (remaining <= 0) return null;
            wait(remaining);
        }
        return frames.pollFirst();
    }

    public synchronized boolean needsKeyframe() { return waitingForIdr; }
    public synchronized long droppedCount() { return dropped; }

    public synchronized void sourceRestart() {
        frames.clear(); csd = null; waitingForIdr = true; notifyAll();
    }

    public synchronized void close() {
        closed = true; frames.clear(); notifyAll();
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
