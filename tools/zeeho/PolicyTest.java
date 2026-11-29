import io.github.shaonialife.carptocar.zeeho.ZeehoFramePolicy;
import io.github.shaonialife.carptocar.zeeho.PhoneTouchMapper;

public final class PolicyTest {
    public static void main(String[] args) {
        check(ZeehoFramePolicy.choose(1024, 480, 20, 1024, 480) == ZeehoFramePolicy.Path.PASSTHROUGH,
                "matching low-rate stream should avoid extra codec");
        check(ZeehoFramePolicy.choose(1280, 720, 20, 1024, 480) == ZeehoFramePolicy.Path.CONVERT,
                "different source size needs conversion");
        check(ZeehoFramePolicy.choose(1024, 480, 60, 1024, 480) == ZeehoFramePolicy.Path.CONVERT,
                "cannot drop interdependent P frames to cap fps");
        check(ZeehoFramePolicy.chooseWithRequestedRate(1024, 480, 42.8f, 20, 1024, 480)
                == ZeehoFramePolicy.Path.PASSTHROUGH,
                "background recovery burst should honor the negotiated 20 fps rate");
        check(ZeehoFramePolicy.chooseWithRequestedRate(1024, 480, 60, 60, 1024, 480)
                == ZeehoFramePolicy.Path.CONVERT,
                "a genuinely high requested rate still needs conversion");
        check(ZeehoFramePolicy.choose(0, 0, 20, 1024, 480) == ZeehoFramePolicy.Path.WAIT_FOR_SPS,
                "requested size is not actual size");

        PhoneTouchMapper mapper = new PhoneTouchMapper(300, 200, 1024, 480);
        PhoneTouchMapper.Point center = mapper.map(150, 100);
        check(center != null && center.x == 512 && center.y == 240, "center maps to canvas center");
        check(mapper.map(150, 5) == null, "letterbox is not touchable");
        PhoneTouchMapper.Point left = mapper.map(0, 100);
        check(left != null && left.x == 0, "left edge");
        PhoneTouchMapper.Point right = mapper.map(300, 100);
        check(right != null && right.x == 1023, "right edge is clamped");
        System.out.println("PolicyTest: 10 checks passed");
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
