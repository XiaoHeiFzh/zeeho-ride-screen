package io.github.shaonialife.carptocar.zeeho;

/** Honor may reject a third-party connect request while its system settings can still pair. */
public final class ZeehoP2pPairingPolicy {
    public static final long DISCOVERY_MILLIS = 60_000;
    // A remembered instrument may take longer to advertise after power-on.
    public static final long KNOWN_PEER_DISCOVERY_MILLIS = 60_000;
    public static final long SYSTEM_ASSIST_MILLIS = 60_000;

    private ZeehoP2pPairingPolicy() {}

    public static long discoveryMillis(boolean hasSavedAddress) {
        return hasSavedAddress ? KNOWN_PEER_DISCOVERY_MILLIS : DISCOVERY_MILLIS;
    }

    public static boolean shouldOfferSystemAssist(int reason) {
        // WifiP2pManager.ERROR (0) is a generic platform failure, not a credential error.
        return reason == 0;
    }
}
