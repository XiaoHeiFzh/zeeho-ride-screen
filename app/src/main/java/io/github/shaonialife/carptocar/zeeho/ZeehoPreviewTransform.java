package io.github.shaonialife.carptocar.zeeho;

/** Geometry shared by fullscreen rendering and CarLife touch mapping. */
public final class ZeehoPreviewTransform implements PhoneGestureRouter.Mapper {
    public enum Mode { FIT, FILL }

    public final int viewWidth, viewHeight, videoWidth, videoHeight, inputWidth, inputHeight;
    public final Mode mode;
    public final float zoom, panX, panY, displayWidth, displayHeight, left, top;

    private ZeehoPreviewTransform(int viewWidth, int viewHeight, int videoWidth, int videoHeight,
                                  int inputWidth, int inputHeight, Mode mode,
                                  float zoom, float panX, float panY) {
        if (viewWidth <= 0 || viewHeight <= 0 || videoWidth <= 0 || videoHeight <= 0 ||
                inputWidth <= 0 || inputHeight <= 0 || mode == null || !Float.isFinite(zoom) ||
                !Float.isFinite(panX) || !Float.isFinite(panY)) {
            throw new IllegalArgumentException("invalid preview geometry");
        }
        this.viewWidth = viewWidth; this.viewHeight = viewHeight;
        this.videoWidth = videoWidth; this.videoHeight = videoHeight;
        this.inputWidth = inputWidth; this.inputHeight = inputHeight; this.mode = mode;
        this.zoom = Math.max(1f, Math.min(2f, zoom));
        float sx = viewWidth / (float) videoWidth, sy = viewHeight / (float) videoHeight;
        float scale = (mode == Mode.FIT ? Math.min(sx, sy) : Math.max(sx, sy)) * this.zoom;
        displayWidth = videoWidth * scale; displayHeight = videoHeight * scale;
        float maxX = Math.max(0f, (displayWidth - viewWidth) / 2f);
        float maxY = Math.max(0f, (displayHeight - viewHeight) / 2f);
        this.panX = Math.max(-maxX, Math.min(maxX, panX));
        this.panY = Math.max(-maxY, Math.min(maxY, panY));
        left = (viewWidth - displayWidth) / 2f + this.panX;
        top = (viewHeight - displayHeight) / 2f + this.panY;
    }

    public static ZeehoPreviewTransform of(int viewWidth, int viewHeight, int videoWidth, int videoHeight,
                                            int inputWidth, int inputHeight, Mode mode,
                                            float zoom, float panX, float panY) {
        return new ZeehoPreviewTransform(viewWidth, viewHeight, videoWidth, videoHeight,
                inputWidth, inputHeight, mode, zoom, panX, panY);
    }

    public ZeehoPreviewTransform withGesture(float scaleFactor, float deltaX, float deltaY) {
        return withGesture(scaleFactor, deltaX, deltaY, viewWidth / 2f, viewHeight / 2f);
    }

    public ZeehoPreviewTransform withGesture(float scaleFactor, float deltaX, float deltaY,
                                             float focusX, float focusY) {
        if (!Float.isFinite(scaleFactor) || scaleFactor <= 0) return this;
        float nextZoom = Math.max(1f, Math.min(2f, zoom * scaleFactor));
        float ratio = nextZoom / zoom;
        float nextWidth = displayWidth * ratio, nextHeight = displayHeight * ratio;
        float centeredLeft = (viewWidth - nextWidth) / 2f;
        float centeredTop = (viewHeight - nextHeight) / 2f;
        float requestedPanX = focusX + deltaX - (focusX - left) * ratio - centeredLeft;
        float requestedPanY = focusY + deltaY - (focusY - top) * ratio - centeredTop;
        return of(viewWidth, viewHeight, videoWidth, videoHeight, inputWidth, inputHeight,
                mode, nextZoom, requestedPanX, requestedPanY);
    }

    @Override public PhoneTouchMapper.Point map(float x, float y) {
        if (!Float.isFinite(x) || !Float.isFinite(y) || x < 0 || y < 0 ||
                x > viewWidth || y > viewHeight || x < left || y < top ||
                x > left + displayWidth || y > top + displayHeight) return null;
        int mappedX = Math.max(0, Math.min(inputWidth - 1,
                (int) ((x - left) * inputWidth / displayWidth)));
        int mappedY = Math.max(0, Math.min(inputHeight - 1,
                (int) ((y - top) * inputHeight / displayHeight)));
        return new PhoneTouchMapper.Point(mappedX, mappedY);
    }
}
