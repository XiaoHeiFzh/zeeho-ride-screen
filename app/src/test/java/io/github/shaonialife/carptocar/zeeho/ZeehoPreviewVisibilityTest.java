package io.github.shaonialife.carptocar.zeeho;

import org.junit.Test;
import static org.junit.Assert.*;

public class ZeehoPreviewVisibilityTest {
    @Test public void pausedSurfaceCallbacksCannotBindDecoder() {
        ZeehoPreviewVisibility visibility = new ZeehoPreviewVisibility();
        visibility.resume();
        assertTrue(visibility.mayBind(true));
        visibility.pause();
        assertFalse(visibility.mayBind(true));
        visibility.resume();
        assertTrue(visibility.mayBind(true));
        assertFalse(visibility.mayBind(false));
    }
}
