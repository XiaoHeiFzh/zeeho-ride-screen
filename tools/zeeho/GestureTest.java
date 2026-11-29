import io.github.shaonialife.carptocar.zeeho.PhoneGestureRouter;
import io.github.shaonialife.carptocar.zeeho.PhoneTouchMapper;
import java.util.ArrayList;
import java.util.List;

public final class GestureTest {
    public static void main(String[] args) {
        PhoneTouchMapper mapper = new PhoneTouchMapper(300, 200, 1024, 480);
        List<String> events = new ArrayList<>();
        PhoneGestureRouter gestures = new PhoneGestureRouter((x, y, down) -> events.add(x + "," + y + "," + down));
        gestures.event(PhoneGestureRouter.Action.DOWN, 150, 5, mapper);
        check(events.isEmpty(), "black-bar down ignored");
        gestures.event(PhoneGestureRouter.Action.DOWN, 150, 100, mapper);
        gestures.event(PhoneGestureRouter.Action.MOVE, 180, 100, mapper);
        gestures.event(PhoneGestureRouter.Action.MOVE, 180, 5, mapper);
        gestures.event(PhoneGestureRouter.Action.UP, 180, 5, mapper);
        check(events.size() == 3 && events.get(0).equals("512,240,true") &&
                events.get(1).endsWith(",true") && events.get(2).equals(events.get(1).replace("true", "false")),
                "drag leaving content finishes at last valid point");
        gestures.event(PhoneGestureRouter.Action.DOWN, 80, 100, mapper);
        gestures.cancel();
        check(events.size() == 5 && events.get(4).endsWith(",false"), "pause/cancel sends UP");
        PhoneTouchMapper mismatched = new PhoneTouchMapper(300, 200, 1280, 720, 1024, 480);
        PhoneTouchMapper.Point center = mismatched.map(150, 100);
        check(center.x == 512 && center.y == 240, "encoded-video center maps to CarLife touch canvas");
        check(mismatched.map(150, 5) == null && mismatched.map(300, 100).x == 1023,
                "video letterbox ignored and right edge stays in touch canvas");
        check(PhoneTouchMapper.previewHeight(300, 1280, 720) == 169,
                "phone preview follows actual SPS aspect ratio instead of fixed dashboard ratio");
        System.out.println("GestureTest: 6 checks passed");
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
