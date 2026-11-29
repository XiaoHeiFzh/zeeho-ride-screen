import io.github.shaonialife.carptocar.zeeho.SourceEvidence;

public final class SourceEvidenceTest {
    public static void main(String[] args) {
        SourceEvidence source = new SourceEvidence();
        source.start(1000);
        check(source.snapshot(1000).phase == SourceEvidence.Phase.WAITING, "source starts without dashboard");
        source.handshake(1100);
        check(source.snapshot(1100).phase == SourceEvidence.Phase.CONNECTED_NO_VIDEO, "handshake is not video");
        source.frame(0, 0, false, 1200);
        check(source.snapshot(1200).phase == SourceEvidence.Phase.CONNECTED_NO_VIDEO, "frame without SPS is not verified");
        for (int i = 0; i < 6; i++) source.frame(1024, 480, false, 1300 + i * 200);
        check(source.snapshot(2300).phase == SourceEvidence.Phase.CONNECTED_NO_VIDEO, "P frames without IDR are not verified");
        for (int i = 0; i < 6; i++) source.frame(1024, 480, i == 0, 2400 + i * 200);
        check(source.snapshot(3400).phase == SourceEvidence.Phase.VIDEO_RECEIVING, "continuous valid source frames");
        check(source.snapshot(3400).startedAtMillis == 1000 && source.snapshot(3400).lastFrameAtMillis == 3400,
                "monotonic start and latest frame retained");
        check(source.snapshot(3400).fpsMin == 5 && source.snapshot(3400).fpsMax == 5,
                "measured frame rate range reflects real intervals");
        source.previewRendered(3450);
        check(source.snapshot(3450).phase == SourceEvidence.Phase.PREVIEW_READY, "decoder rendering is separate evidence");
        check(source.snapshot(6000).phase == SourceEvidence.Phase.STALE, "stale source is not live");
        check(source.snapshot(6000).fpsCurrent == 0, "stale frames do not show a live FPS");
        source.frame(1024, 480, false, 6100);
        check(source.snapshot(6100).phase == SourceEvidence.Phase.CONNECTED_NO_VIDEO,
                "a P frame after a stall cannot revive old IDR evidence");
        source.restart(6200);
        check(source.snapshot(6200).phase == SourceEvidence.Phase.WAITING, "restart clears current evidence");
        source.stop(6300);
        check(source.snapshot(6300).phase == SourceEvidence.Phase.STOPPED, "stop is independent of dashboard");
        System.out.println("SourceEvidenceTest: 13 checks passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
