import io.github.shaonialife.carptocar.zeeho.ZeehoDashboardProfile;
import java.util.Arrays;

public final class DashboardProfileTest {
    public static void main(String[] args) {
        ZeehoDashboardProfile profile = new ZeehoDashboardProfile("AE5i Pro", "ZEEHO_TEST", null,
                "192.168.0.1", ZeehoDashboardProfile.Security.WPA2);
        check(profile.valid(), "usable profile");
        check(!new ZeehoDashboardProfile("AE5", "", null, "999.1.1.1", ZeehoDashboardProfile.Security.OPEN).valid(),
                "bad target IP rejected");
        ZeehoDashboardProfile.Candidate home = new ZeehoDashboardProfile.Candidate(1, "HOME", null, "192.168.1.9");
        ZeehoDashboardProfile.Candidate target = new ZeehoDashboardProfile.Candidate(2, "ZEEHO_TEST", null, "192.168.0.2");
        check(profile.select(Arrays.asList(home, target), null).id == 2, "exact known SSID wins");
        check(profile.select(Arrays.asList(home), null) == null, "home Wi-Fi never selected by default");
        check(profile.select(Arrays.asList(new ZeehoDashboardProfile.Candidate(3, null, null, "192.168.0.2")), null) == null,
                "unknown SSID cannot be guessed from IP");
        check(profile.select(Arrays.asList(home, target), 1L).id == 1, "explicit user choice is honored");
        check(!profile.canRequestNetwork(false) && profile.canRequestNetwork(true),
                "secure network requires an app-accessible credential");
        check(new ZeehoDashboardProfile("AE5", "ZEEHO_OPEN", null, "192.168.0.1",
                ZeehoDashboardProfile.Security.OPEN).canRequestNetwork(false), "open network needs no credential");
        check(!new ZeehoDashboardProfile("AE5", "ZEEHO_OPEN", "invalid", "192.168.0.1",
                ZeehoDashboardProfile.Security.OPEN).valid(), "invalid BSSID rejected");
        System.out.println("DashboardProfileTest: 9 checks passed");
    }
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
