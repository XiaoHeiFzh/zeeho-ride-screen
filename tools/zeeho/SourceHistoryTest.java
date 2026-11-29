import io.github.shaonialife.carptocar.zeeho.SourceEvidence;
import io.github.shaonialife.carptocar.zeeho.SourceVerification;

public final class SourceHistoryTest {
    public static void main(String[] args) {
        SourceEvidence source = new SourceEvidence();
        source.start(1000);
        source.handshake(1100);
        check(SourceVerification.capture(source.snapshot(1200), 123_456, false, "8.2.1") == null,
                "handshake alone is not historical verification");
        for (int i = 0; i < 6; i++) source.frame(1024, 480, i == 0, 1300 + i * 200);
        check(SourceVerification.capture(source.snapshot(2300), 123_456, false, "8.2.1") == null,
                "unrendered source is not a preview verification");
        source.previewRendered(2350);
        SourceVerification saved = SourceVerification.capture(source.snapshot(2350), 123_456, true, "8.2.1");
        check(saved != null && saved.width == 1024 && saved.height == 480 && saved.fpsMin == 5 && saved.fpsMax == 5,
                "verified dimensions and measured FPS saved");
        SourceVerification reloaded = SourceVerification.parse(saved.serialize());
        check(reloaded != null && reloaded.touchConfirmed && reloaded.width == 1024 &&
                "8.2.1".equals(reloaded.carlifeVersion) && reloaded.previewRendered,
                "verification survives storage round trip");
        SourceVerification old = SourceVerification.parse("1:123456:1024:480:1");
        check(old != null && old.fpsMin == 0 && old.touchConfirmed && "未知".equals(old.carlifeVersion),
                "old history remains readable");
        source.stop(2400);
        check(source.snapshot(2400).phase == SourceEvidence.Phase.STOPPED && reloaded.verifiedAtMillis == 123_456,
                "historical success never implies a live source");
        System.out.println("SourceHistoryTest: 6 checks passed");
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
