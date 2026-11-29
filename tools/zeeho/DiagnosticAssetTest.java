import io.github.shaonialife.carptocar.zeeho.PxcProtocol;
import io.github.shaonialife.carptocar.zeeho.ZeehoFrameGate;
import java.nio.file.Files;
import java.nio.file.Paths;

/** Checks the exact branded frame shipped in the APK, without Android MediaCodec. */
public final class DiagnosticAssetTest {
    public static void main(String[] args) throws Exception {
        byte[] frame = Files.readAllBytes(Paths.get("app/src/main/assets/zeeho/diagnostic.h264"));
        check(frame.length > 100 && frame.length < PxcProtocol.MAX_FRAME, "bounded encoded frame");
        check(hasNal(frame, 7) && hasNal(frame, 8) && hasNal(frame, 5), "SPS, PPS and IDR present");
        ZeehoFrameGate gate = new ZeehoFrameGate(2);
        check(gate.offer(frame, true), "diagnostic frame accepted as independent IDR");
        check(java.util.Arrays.equals(gate.poll(10).data, frame), "diagnostic frame unchanged by gate");
        System.out.println("DiagnosticAssetTest: 4 checks passed");
    }
    private static boolean hasNal(byte[] data, int type) {
        for (int i = 0; i + 4 < data.length; i++) {
            if (data[i] == 0 && data[i+1] == 0 &&
                    ((data[i+2] == 1 && (data[i+3] & 31) == type) ||
                     (data[i+2] == 0 && data[i+3] == 1 && (data[i+4] & 31) == type))) return true;
        }
        return false;
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
