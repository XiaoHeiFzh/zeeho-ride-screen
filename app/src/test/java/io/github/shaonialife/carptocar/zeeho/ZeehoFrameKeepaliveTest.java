package io.github.shaonialife.carptocar.zeeho;

import org.junit.Test;
import static org.junit.Assert.*;

public class ZeehoFrameKeepaliveTest {
    @Test public void repeatsOnlyARecentKeyframeAfterRealFramesStop() {
        ZeehoFrameKeepalive hold = new ZeehoFrameKeepalive();
        byte[] idr = {0, 0, 0, 1, 0x67, 1, 0, 0, 0, 1, 0x65, 2};
        hold.sent(idr, true, 1_000);
        assertNull(hold.frameDue(1_500));
        assertArrayEquals(idr, hold.frameDue(2_100));
        hold.held(2_100);
        assertNull(hold.frameDue(2_500));
        hold.sent(new byte[] {0, 0, 0, 1, 0x41, 3}, false, 2_600);
        assertNull(hold.frameDue(3_000));
        hold.reset();
        assertNull(hold.frameDue(4_000));
    }

    @Test public void doesNotRepeatAnIdrWithoutDecoderConfiguration() {
        ZeehoFrameKeepalive hold = new ZeehoFrameKeepalive();
        hold.sent(new byte[] {0, 0, 0, 1, 0x65, 2}, true, 1_000);
        assertNull(hold.frameDue(3_000));
    }

    @Test public void aShortSourceStallKeepsTheLastDecodableFrame() {
        ZeehoFrameKeepalive hold = new ZeehoFrameKeepalive();
        byte[] idr = {0, 0, 0, 1, 0x67, 1, 0, 0, 0, 1, 0x65, 2};
        hold.sent(idr, true, 1_000);
        hold.sourceRestart("视频帧停滞后恢复");
        assertArrayEquals(idr, hold.frameDue(2_100));
        hold.sourceRestart("CarLife 会话重建（引擎重连）");
        assertNull(hold.frameDue(4_000));
    }
}
