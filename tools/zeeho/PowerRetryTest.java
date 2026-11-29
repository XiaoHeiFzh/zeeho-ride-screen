import io.github.shaonialife.carptocar.zeeho.ZeehoPowerPolicy;
import io.github.shaonialife.carptocar.zeeho.ZeehoRetryPolicy;
import java.io.IOException;
import java.net.ConnectException;
import java.net.SocketTimeoutException;

public final class PowerRetryTest {
    public static void main(String[] args) {
        check(!ZeehoPowerPolicy.shouldStopSource(301_000, 0, false), "unstarted idle clock");
        check(!ZeehoPowerPolicy.shouldStopSource(301_000, 1_001, false), "before five minutes");
        check(ZeehoPowerPolicy.shouldStopSource(301_001, 1_001, false), "five minute boundary");
        check(!ZeehoPowerPolicy.shouldStopSource(600_000, 1_001, true), "active output keeps source");
        check(ZeehoRetryPolicy.shouldRetryHandshake(1, new ConnectException("refused")), "one transient retry");
        check(ZeehoRetryPolicy.shouldRetryHandshake(1, new SocketTimeoutException("late")), "timeout retry");
        check(!ZeehoRetryPolicy.shouldRetryHandshake(2, new ConnectException("refused")), "bounded retry");
        check(!ZeehoRetryPolicy.shouldRetryHandshake(1, new IOException("dashboard rejected announcement")), "reject stays rejected");
        check(!ZeehoPowerPolicy.sourceWaitExpired(120_000, 1), "source prompt before two minutes");
        check(ZeehoPowerPolicy.sourceWaitExpired(120_001, 1), "two-minute source prompt");
        System.out.println("PowerRetryTest: 10 checks passed");
    }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
