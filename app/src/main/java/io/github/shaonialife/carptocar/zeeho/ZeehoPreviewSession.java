package io.github.shaonialife.carptocar.zeeho;

/** Preview-only state. Cancelling this state never stops the CarLife or dashboard sessions. */
public final class ZeehoPreviewSession {
    private final ZeehoPreviewTouchRouter router;
    private ZeehoPreviewTransform transform;

    public ZeehoPreviewSession(PhoneGestureRouter.Receiver receiver, int viewWidth, int viewHeight,
                               int videoWidth, int videoHeight, ZeehoPreviewTransform.Mode mode) {
        transform = create(viewWidth, viewHeight, videoWidth, videoHeight, mode);
        router = new ZeehoPreviewTouchRouter(receiver, transform);
    }

    private static ZeehoPreviewTransform create(int vw, int vh, int sw, int sh,
                                                 ZeehoPreviewTransform.Mode mode) {
        return ZeehoPreviewTransform.of(vw, vh, sw, sh,
                ZeehoSourceController.TOUCH_CANVAS_WIDTH, ZeehoSourceController.TOUCH_CANVAS_HEIGHT,
                mode, 1f, 0f, 0f);
    }

    public ZeehoPreviewTouchRouter router() { return router; }
    public ZeehoPreviewTransform transform() { return router.transform(); }

    public void rotate(int viewWidth, int viewHeight, int videoWidth, int videoHeight,
                       ZeehoPreviewTransform.Mode mode) {
        transform = create(viewWidth, viewHeight, videoWidth, videoHeight, mode);
        router.cancel();
        router.setTransform(transform);
    }

    public void changeMode(ZeehoPreviewTransform.Mode mode) {
        rotate(transform.viewWidth, transform.viewHeight, transform.videoWidth, transform.videoHeight, mode);
    }

    public void setZoom(float zoom) {
        ZeehoPreviewTransform current = router.transform();
        router.setTransform(current.withGesture(zoom / current.zoom, 0f, 0f));
    }

    public void close() { router.cancel(); }
}
