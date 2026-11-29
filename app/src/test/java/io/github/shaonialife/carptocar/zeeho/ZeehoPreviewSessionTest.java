package io.github.shaonialife.carptocar.zeeho;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class ZeehoPreviewSessionTest {
    @Test public void rotateCancelsRemotePressAndResetsLocalZoom() {
        List<Boolean> touches = new ArrayList<>();
        ZeehoPreviewSession session = new ZeehoPreviewSession((x, y, down) -> {
            touches.add(down); return true;
        }, 480, 1000, 1024, 480, ZeehoPreviewTransform.Mode.FIT);
        session.router().single(PhoneGestureRouter.Action.DOWN, 240, 500);
        session.rotate(1000, 480, 1024, 480, ZeehoPreviewTransform.Mode.FILL);
        assertEquals(List.of(true, false), touches);
        assertEquals(ZeehoPreviewTransform.Mode.FILL, session.transform().mode);
        assertEquals(1f, session.transform().zoom, 0f);
        session.router().beginTwoFinger();
        session.router().transform(1.5f, 0, 0);
        session.changeMode(ZeehoPreviewTransform.Mode.FIT);
        assertEquals(1f, session.transform().zoom, 0f);
        session.close();
    }

    @Test public void closingPreviewEndsCurrentTouch() {
        List<Boolean> touches = new ArrayList<>();
        ZeehoPreviewSession session = new ZeehoPreviewSession((x, y, down) -> {
            touches.add(down); return true;
        }, 1000, 480, 1024, 480, ZeehoPreviewTransform.Mode.FIT);
        session.router().single(PhoneGestureRouter.Action.DOWN, 500, 240);
        session.close();
        assertEquals(List.of(true, false), touches);
    }

    @Test public void zoomPresetCancelsRemotePressAndClampsToTwoTimes() {
        List<Boolean> touches = new ArrayList<>();
        ZeehoPreviewSession session = new ZeehoPreviewSession((x, y, down) -> {
            touches.add(down); return true;
        }, 1000, 480, 1024, 480, ZeehoPreviewTransform.Mode.FIT);
        session.router().single(PhoneGestureRouter.Action.DOWN, 500, 240);
        session.setZoom(1.7f);
        assertEquals(List.of(true, false), touches);
        assertEquals(1.7f, session.transform().zoom, 0.001f);
        session.setZoom(4f);
        assertEquals(2f, session.transform().zoom, 0.001f);
    }
}
