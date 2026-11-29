import io.github.shaonialife.carptocar.zeeho.ZeehoFrameGate;
import java.util.Arrays;

public final class FrameGateTest {
    public static void main(String[] args) throws Exception {
        ZeehoFrameGate gate = new ZeehoFrameGate(2);
        byte[] csd = {0,0,0,1,0x67,1,0,0,0,1,0x68,2};
        byte[] idr = {0,0,0,1,0x65,3};
        byte[] p = {0,0,0,1,0x41,4};
        gate.seedCsd(csd);
        check(!gate.offer(p, false), "P before IDR rejected");
        check(gate.offer(idr, true), "IDR accepted");
        ZeehoFrameGate.Frame first = gate.poll(100);
        check(first != null && first.keyFrame && first.data.length == csd.length + idr.length,
                "CSD prepended to first IDR");
        check(gate.offer(p, false) && gate.poll(100) != null, "P after IDR accepted");
        gate.offer(p, false); gate.offer(p, false);
        check(!gate.offer(p, false), "overflow rejects and enters resync");
        check(!gate.offer(p, false), "P rejected during resync");
        check(gate.offer(idr, true) && gate.poll(100).keyFrame, "new IDR restores stream");
        gate.sourceRestart();
        check(!gate.offer(p, false), "restart reopens IDR gate");
        gate.close();
        check(gate.poll(100) == null, "closed gate has no frames");
        System.out.println("FrameGateTest: 9 checks passed");
    }
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
