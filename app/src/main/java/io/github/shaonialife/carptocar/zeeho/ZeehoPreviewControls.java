package io.github.shaonialife.carptocar.zeeho;

/** Pure state for preview control visibility and inactivity timing. */
public final class ZeehoPreviewControls {
    public static final boolean DEFAULT_AUTO_HIDE = true;
    public static final long AUTO_HIDE_DELAY_MILLIS = 15_000;

    private final boolean autoHide;
    private boolean visible = true;
    private int holds;
    private long hideAtMillis = -1;

    public ZeehoPreviewControls(boolean autoHide) { this.autoHide = autoHide; }

    public void show(long nowMillis) {
        visible = true;
        holds = 0;
        arm(nowMillis);
    }

    public void hide() {
        visible = false;
        holds = 0;
        hideAtMillis = -1;
    }

    public void interact(long nowMillis) {
        if (visible && holds == 0) arm(nowMillis);
    }

    public void holdStart() {
        if (visible) {
            holds++;
            hideAtMillis = -1;
        }
    }

    public void holdEnd(long nowMillis) {
        if (holds > 0) holds--;
        if (visible && holds == 0) arm(nowMillis);
    }

    public boolean hideIfDue(long nowMillis) {
        if (visible && hideAtMillis >= 0 && holds == 0 && nowMillis >= hideAtMillis) {
            hide();
            return true;
        }
        return false;
    }

    public boolean isVisible() { return visible; }

    /** -1 means the controls should not be hidden by a timer. */
    public long remainingMillis(long nowMillis) {
        return visible && hideAtMillis >= 0 && holds == 0
                ? Math.max(0, hideAtMillis - nowMillis) : -1;
    }

    private void arm(long nowMillis) {
        hideAtMillis = autoHide ? nowMillis + AUTO_HIDE_DELAY_MILLIS : -1;
    }
}
