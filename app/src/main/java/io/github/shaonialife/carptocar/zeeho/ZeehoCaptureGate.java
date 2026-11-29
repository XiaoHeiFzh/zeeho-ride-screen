package io.github.shaonialife.carptocar.zeeho;

/** The delayed H.264 export callback may only act during its originating screen lifetime. */
public final class ZeehoCaptureGate {
    private boolean pending;
    public boolean begin() { if (pending) return false; pending = true; return true; }
    public void cancel() { pending = false; }
    public boolean complete() { if (!pending) return false; pending = false; return true; }
}
