package io.github.shaonialife.carptocar.zeeho;

/** Keeps local two-finger navigation separate from one-finger CarLife touches. */
public final class ZeehoPreviewTouchRouter {
    private final PhoneGestureRouter remote;
    private ZeehoPreviewTransform transform;
    private boolean twoFinger;

    public ZeehoPreviewTouchRouter(PhoneGestureRouter.Receiver receiver, ZeehoPreviewTransform transform) {
        remote = new PhoneGestureRouter(receiver);
        this.transform = transform;
    }

    public ZeehoPreviewTransform transform() { return transform; }

    public void setTransform(ZeehoPreviewTransform value) {
        remote.cancel();
        transform = value;
    }

    public void single(PhoneGestureRouter.Action action, float x, float y) {
        if (!twoFinger) remote.event(action, x, y, transform);
    }

    public void beginTwoFinger() { remote.cancel(); twoFinger = true; }

    public ZeehoPreviewTransform transform(float scaleFactor, float deltaX, float deltaY) {
        if (twoFinger) transform = transform.withGesture(scaleFactor, deltaX, deltaY);
        return transform;
    }

    public ZeehoPreviewTransform transform(float scaleFactor, float deltaX, float deltaY,
                                           float focusX, float focusY) {
        if (twoFinger) transform = transform.withGesture(scaleFactor, deltaX, deltaY, focusX, focusY);
        return transform;
    }

    public void endTwoFinger() { twoFinger = false; }

    public void cancel() { remote.cancel(); twoFinger = false; }
}
