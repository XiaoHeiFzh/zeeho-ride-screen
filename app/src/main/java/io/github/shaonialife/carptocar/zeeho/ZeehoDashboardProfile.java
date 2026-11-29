package io.github.shaonialife.carptocar.zeeho;

import java.util.ArrayList;
import java.util.List;

/** Remembered dashboard identity and pure Wi-Fi selection rules. Never contains a password. */
public final class ZeehoDashboardProfile {
    public enum Security { OPEN, WPA2, WPA3 }
    public enum Transport { WIFI, P2P }
    public enum Kind { AE5I_PRO, AE4_MAX2_PLUS, CUSTOM }

    public static final class Candidate {
        public final long id;
        public final String ssid, bssid, localIpv4;
        public Candidate(long id, String ssid, String bssid, String localIpv4) {
            this.id = id; this.ssid = clean(ssid); this.bssid = clean(bssid); this.localIpv4 = localIpv4;
        }
    }

    public final String name, ssid, bssid, targetIp;
    public final Security security;
    public final Transport transport;
    public final String p2pDeviceAddress;
    public final Kind kind;
    public final int width, height;
    public final boolean autoSize;

    public ZeehoDashboardProfile(String name, String ssid, String bssid, String targetIp, Security security) {
        this(name, ssid, bssid, targetIp, security, 1024, 480, true);
    }

    public ZeehoDashboardProfile(String name, String ssid, String bssid, String targetIp,
                                 Security security, int width, int height, boolean autoSize) {
        this(name, ssid, bssid, targetIp, security, width, height, autoSize, legacyKind(name));
    }

    public ZeehoDashboardProfile(String name, String ssid, String bssid, String targetIp,
                                 Security security, int width, int height, boolean autoSize, Kind kind) {
        this(name, ssid, bssid, targetIp, security, width, height, autoSize, kind, Transport.WIFI, null);
    }

    public ZeehoDashboardProfile(String name, String ssid, String bssid, String targetIp,
                                 Security security, int width, int height, boolean autoSize, Kind kind,
                                 Transport transport, String p2pDeviceAddress) {
        this.name = name == null ? "AE5i Pro" : name.trim();
        this.ssid = clean(ssid); this.bssid = clean(bssid);
        this.targetIp = targetIp == null ? "" : targetIp.trim();
        this.security = security == null ? Security.OPEN : security;
        this.transport = transport == null ? Transport.WIFI : transport;
        this.p2pDeviceAddress = clean(p2pDeviceAddress);
        this.width = width; this.height = height; this.autoSize = autoSize;
        this.kind = kind == null ? Kind.CUSTOM : kind;
    }

    public static Kind legacyKind(String name) {
        if ("AE5i Pro".equals(name) || name == null) return Kind.AE5I_PRO;
        if ("AE4 MAX2+ · 6.2 寸".equals(name)) return Kind.AE4_MAX2_PLUS;
        return Kind.CUSTOM;
    }

    public boolean valid() {
        return !name.isEmpty() && name.length() <= 48 && validIpv4(targetIp) &&
                ZeehoVideoSize.valid(width, height) &&
                (ssid == null || ssid.length() <= 32) &&
                (bssid == null || validMac(bssid)) &&
                (p2pDeviceAddress == null || validMac(p2pDeviceAddress));
    }

    public boolean canRequestNetwork(boolean hasCredential) {
        return transport == Transport.WIFI && ssid != null &&
                (security == Security.OPEN || hasCredential);
    }

    /** Credential storage follows the actual Wi-Fi network, independent of the model label. */
    public String credentialKey() {
        return transport != Transport.WIFI || ssid == null ? null :
                "dashboard_wifi/" + ssid + "/" + (bssid == null ? "" : bssid.toLowerCase(java.util.Locale.ROOT));
    }

    /** Ambiguous or redacted networks require an explicit user selection. */
    public Candidate select(List<Candidate> candidates, Long explicitId) {
        if (explicitId != null) {
            for (Candidate candidate : candidates) if (candidate.id == explicitId && validIpv4(candidate.localIpv4)) return candidate;
            return null;
        }
        if (ssid == null) return null;
        List<Candidate> matches = new ArrayList<>();
        for (Candidate candidate : candidates) {
            if (!validIpv4(candidate.localIpv4) || !ssid.equals(candidate.ssid)) continue;
            if (bssid != null && !bssid.equalsIgnoreCase(candidate.bssid)) continue;
            matches.add(candidate);
        }
        return matches.size() == 1 ? matches.get(0) : null;
    }

    public static boolean validIpv4(String address) {
        if (address == null) return false;
        String[] parts = address.split("\\.", -1);
        if (parts.length != 4) return false;
        int first = -1;
        for (int i = 0; i < 4; i++) {
            if (parts[i].isEmpty() || parts[i].length() > 3) return false;
            for (int j = 0; j < parts[i].length(); j++) if (!Character.isDigit(parts[i].charAt(j))) return false;
            int value = Integer.parseInt(parts[i]);
            if (value < 0 || value > 255) return false;
            if (i == 0) first = value;
        }
        return first > 0 && first < 224 && first != 127;
    }

    private static String clean(String value) {
        if (value == null) return null;
        String cleaned = value.trim();
        return cleaned.isEmpty() || "<unknown ssid>".equalsIgnoreCase(cleaned) ||
                "02:00:00:00:00:00".equals(cleaned) ? null : cleaned;
    }

    private static boolean validMac(String value) {
        return value.matches("(?i)[0-9a-f]{2}(:[0-9a-f]{2}){5}");
    }
}
