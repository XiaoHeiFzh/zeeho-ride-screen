package io.github.shaonialife.carptocar.zeeho;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class ZeehoPreviewTransformTest {
    @Test public void portraitFitShowsWholeVideoAndRejectsBlackBars() {
        ZeehoPreviewTransform transform = ZeehoPreviewTransform.of(480, 1000, 1024, 480,
                1024, 480, ZeehoPreviewTransform.Mode.FIT, 1f, 0, 0);
        assertNull(transform.map(240, 100));
        PhoneTouchMapper.Point center = transform.map(240, 500);
        assertEquals(512, center.x);
        assertEquals(240, center.y);
        assertEquals(480f, transform.displayWidth, 0.01f);
    }

    @Test public void portraitFillCropsSidesButMapsVisibleTouches() {
        ZeehoPreviewTransform transform = ZeehoPreviewTransform.of(480, 1000, 1024, 480,
                1024, 480, ZeehoPreviewTransform.Mode.FILL, 1f, 0, 0);
        assertTrue(transform.displayWidth > 2000);
        assertTrue(transform.map(0, 500).x > 300);
        assertTrue(transform.map(480, 500).x < 700);
        assertNull(transform.map(-1, 500));
    }

    @Test public void landscapeFitPreservesVideoAspectRatio() {
        ZeehoPreviewTransform transform = ZeehoPreviewTransform.of(1000, 480, 1024, 480,
                1024, 480, ZeehoPreviewTransform.Mode.FIT, 1f, 0, 0);
        assertEquals(1000f, transform.displayWidth, 0.01f);
        assertEquals(468.75f, transform.displayHeight, 0.01f);
        assertNull(transform.map(500, 0));
    }

    @Test public void zoomAndPanAreClampedAndMappedBackToVideo() {
        ZeehoPreviewTransform transform = ZeehoPreviewTransform.of(1000, 480, 1000, 480,
                1000, 480, ZeehoPreviewTransform.Mode.FIT, 1.35f, 1000, 0);
        assertEquals(175f, transform.panX, 0.01f);
        assertEquals(0, transform.map(0, 240).x);
        assertEquals(740, transform.map(1000, 240).x, 1);
        assertEquals(2f, ZeehoPreviewTransform.of(1000, 480, 1000, 480,
                1000, 480, ZeehoPreviewTransform.Mode.FIT, 9f, 0, 0).zoom, 0f);
    }

    @Test public void enteringTwoFingerModeEndsRemoteTouchAndStopsForwarding() {
        List<String> sent = new ArrayList<>();
        ZeehoPreviewTouchRouter router = new ZeehoPreviewTouchRouter(
                (x, y, down) -> { sent.add(x + ":" + y + ":" + down); return true; },
                ZeehoPreviewTransform.of(1000, 480, 1000, 480, 1000, 480,
                        ZeehoPreviewTransform.Mode.FIT, 1f, 0, 0));
        router.single(PhoneGestureRouter.Action.DOWN, 300, 200);
        router.beginTwoFinger();
        router.single(PhoneGestureRouter.Action.MOVE, 400, 200);
        router.transform(1.35f, 25, 0);
        assertEquals(2, sent.size());
        assertTrue(sent.get(0).endsWith("true"));
        assertTrue(sent.get(1).endsWith("false"));
        assertEquals(1.35f, router.transform().zoom, 0.001f);
        router.endTwoFinger();
        router.single(PhoneGestureRouter.Action.DOWN, 400, 200);
        assertEquals(3, sent.size());
        router.cancel();
        assertEquals(4, sent.size());
    }

    @Test public void pinchKeepsTheContentUnderTheTwoFingerFocus() {
        ZeehoPreviewTransform before = ZeehoPreviewTransform.of(1000, 480, 1000, 480,
                1000, 480, ZeehoPreviewTransform.Mode.FIT, 1f, 0, 0);
        PhoneTouchMapper.Point original = before.map(700, 240);
        ZeehoPreviewTransform after = before.withGesture(1.5f, 0, 0, 700, 240);
        PhoneTouchMapper.Point mapped = after.map(700, 240);
        assertEquals(original.x, mapped.x, 1);
        assertEquals(original.y, mapped.y, 1);
    }

    @Test public void simultaneousPinchAndPanKeepsOldPointUnderNewFocus() {
        ZeehoPreviewTransform before = ZeehoPreviewTransform.of(1000, 480, 1000, 480,
                1000, 480, ZeehoPreviewTransform.Mode.FIT, 1f, 0, 0);
        PhoneTouchMapper.Point original = before.map(500, 240);
        ZeehoPreviewTransform after = before.withGesture(1.5f, 20, 10, 500, 240);
        PhoneTouchMapper.Point mapped = after.map(520, 250);
        assertEquals(original.x, mapped.x, 1);
        assertEquals(original.y, mapped.y, 1);
    }
}
