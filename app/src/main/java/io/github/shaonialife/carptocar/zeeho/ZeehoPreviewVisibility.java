package io.github.shaonialife.carptocar.zeeho;

/** A Surface callback is not evidence that its activity is in the foreground. */
public final class ZeehoPreviewVisibility {
    private boolean resumed;
    public void resume() { resumed = true; }
    public void pause() { resumed = false; }
    public boolean mayBind(boolean surfaceAvailable) { return resumed && surfaceAvailable; }
}
