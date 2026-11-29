package io.github.shaonialife.carptocar.zeeho;

import java.util.Objects;

/** Visible H.264 dimensions negotiated with a dashboard in the PXC family. */
public final class ZeehoVideoSize {
    public final int width, height;

    public ZeehoVideoSize(int width, int height) {
        if (!valid(width, height)) throw new IllegalArgumentException("unsupported video size");
        this.width = width;
        this.height = height;
    }

    public static boolean valid(int width, int height) {
        return width >= 320 && width <= 1920 && height >= 240 && height <= 1080 &&
                (width & 1) == 0 && (height & 1) == 0;
    }

    /** Some 1024x480 instruments advertise an 8-line padded input buffer. */
    public static ZeehoVideoSize negotiate(ZeehoDashboardProfile profile, int requestedWidth, int requestedHeight) {
        int visibleHeight = requestedWidth == 1024 && requestedHeight == 488 ? 480 : requestedHeight;
        if (!valid(requestedWidth, visibleHeight)) return null;
        if (!profile.autoSize && (profile.width != requestedWidth || profile.height != visibleHeight)) return null;
        return new ZeehoVideoSize(requestedWidth, visibleHeight);
    }

    public static final class Fit {
        public final float x, y;
        private Fit(float x, float y) { this.x = x; this.y = y; }
    }

    /** Scale a decoded frame into an encoder surface without stretching it. */
    public static Fit fit(int sourceWidth, int sourceHeight, int targetWidth, int targetHeight) {
        if (sourceWidth <= 0 || sourceHeight <= 0 || !valid(targetWidth, targetHeight))
            throw new IllegalArgumentException("unsupported geometry");
        float ratio = (sourceWidth / (float) sourceHeight) / (targetWidth / (float) targetHeight);
        return ratio > 1f ? new Fit(1f, 1f / ratio) : new Fit(ratio, 1f);
    }

    @Override public boolean equals(Object value) {
        if (!(value instanceof ZeehoVideoSize)) return false;
        ZeehoVideoSize other = (ZeehoVideoSize) value;
        return width == other.width && height == other.height;
    }

    @Override public int hashCode() { return Objects.hash(width, height); }

    @Override public String toString() { return width + "x" + height; }
}
