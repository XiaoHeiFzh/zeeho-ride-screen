import io.github.shaonialife.carptocar.zeeho.ZeehoP2pPairingPolicy;

public final class P2pPairingPolicyTest {
    public static void main(String[] args) {
        check(ZeehoP2pPairingPolicy.shouldOfferSystemAssist(0),
                "Android internal ERROR should offer a bounded system fallback");
        check(!ZeehoP2pPairingPolicy.shouldOfferSystemAssist(1),
                "unsupported hardware is not repaired by opening settings");
        check(!ZeehoP2pPairingPolicy.shouldOfferSystemAssist(2),
                "busy should use its existing retry policy");
        check(ZeehoP2pPairingPolicy.SYSTEM_ASSIST_MILLIS <= 60_000,
                "foreground worker must not wait indefinitely");
        System.out.println("P2pPairingPolicyTest: 4 checks passed");
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
