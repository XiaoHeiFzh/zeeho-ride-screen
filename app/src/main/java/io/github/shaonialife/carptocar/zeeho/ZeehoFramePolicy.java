package io.github.shaonialife.carptocar.zeeho;

/** A direct H.264 relay is safe only when no frame resampling or resizing is needed. */
public final class ZeehoFramePolicy {
    public enum Path { WAIT_FOR_SPS, PASSTHROUGH, CONVERT }
    private ZeehoFramePolicy() {}

    public static Path choose(int sourceWidth, int sourceHeight, float sourceFps, int targetWidth, int targetHeight) {
        if (sourceWidth <= 0 || sourceHeight <= 0 || sourceFps <= 0) return Path.WAIT_FOR_SPS;
        if (sourceWidth == targetWidth && sourceHeight == targetHeight && sourceFps <= 25.5f) return Path.PASSTHROUGH;
        return Path.CONVERT;
    }

    /** A short recovery burst is not the encoder's frame rate. Prefer its requested rate. */
    public static Path chooseWithRequestedRate(int sourceWidth, int sourceHeight, float measuredFps,
                                                int requestedFps, int targetWidth, int targetHeight) {
        return choose(sourceWidth, sourceHeight, requestedFps > 0 ? requestedFps : measuredFps,
                targetWidth, targetHeight);
    }
}
