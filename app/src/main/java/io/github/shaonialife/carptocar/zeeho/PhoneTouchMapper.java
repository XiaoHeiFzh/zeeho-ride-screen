package io.github.shaonialife.carptocar.zeeho;

/** Maps touch within a letterboxed encoded preview to CarLife+ input-container coordinates. */
public final class PhoneTouchMapper implements PhoneGestureRouter.Mapper {
    /** Size the phone SurfaceView to the actual SPS so MediaCodec does not stretch the image. */
    public static int previewHeight(int viewWidth, int videoWidth, int videoHeight) {
        if (viewWidth <= 0 || videoWidth <= 0 || videoHeight <= 0) {
            throw new IllegalArgumentException("positive dimensions required");
        }
        return Math.max(1, (int) Math.round((double) viewWidth * videoHeight / videoWidth));
    }

    public static final class Point {
        public final int x, y;
        Point(int x, int y) { this.x = x; this.y = y; }
    }

    private final double left, top, width, height;
    private final int canvasWidth, canvasHeight;

    public PhoneTouchMapper(int viewWidth, int viewHeight, int canvasWidth, int canvasHeight) {
        this(viewWidth, viewHeight, canvasWidth, canvasHeight, canvasWidth, canvasHeight);
    }

    /** Video dimensions determine the visible rectangle; the input canvas may differ from the SPS. */
    public PhoneTouchMapper(int viewWidth, int viewHeight, int videoWidth, int videoHeight,
                            int inputWidth, int inputHeight) {
        if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0 ||
                inputWidth <= 0 || inputHeight <= 0) {
            throw new IllegalArgumentException("positive dimensions required");
        }
        this.canvasWidth = inputWidth; this.canvasHeight = inputHeight;
        double scale = Math.min((double) viewWidth / videoWidth, (double) viewHeight / videoHeight);
        width = videoWidth * scale; height = videoHeight * scale;
        left = (viewWidth - width) / 2; top = (viewHeight - height) / 2;
    }

    /** Returns null for black bars; callers must finish an active gesture with its last valid point. */
    public Point map(float x, float y) {
        if (x < left || y < top || x > left + width || y > top + height) return null;
        int mappedX = Math.min(canvasWidth - 1, Math.max(0, (int) ((x - left) * canvasWidth / width)));
        int mappedY = Math.min(canvasHeight - 1, Math.max(0, (int) ((y - top) * canvasHeight / height)));
        return new Point(mappedX, mappedY);
    }
}
