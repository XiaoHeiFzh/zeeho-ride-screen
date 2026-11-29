package io.github.shaonialife.carptocar.zeeho;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** A past local preview verification. It deliberately carries no live connection state. */
public final class SourceVerification {
    public final long verifiedAtMillis;
    public final int width, height, fpsMin, fpsMax;
    public final String carlifeVersion;
    public final boolean previewRendered, touchConfirmed;

    public SourceVerification(long verifiedAtMillis, int width, int height, int fpsMin, int fpsMax,
                              String carlifeVersion, boolean previewRendered, boolean touchConfirmed) {
        this.verifiedAtMillis = verifiedAtMillis;
        this.width = width; this.height = height;
        this.fpsMin = fpsMin; this.fpsMax = fpsMax;
        this.carlifeVersion = cleanVersion(carlifeVersion);
        this.previewRendered = previewRendered;
        this.touchConfirmed = touchConfirmed;
    }

    public static SourceVerification capture(SourceEvidence.Snapshot live, long wallTimeMillis,
                                             boolean touchConfirmed, String carlifeVersion) {
        if (live.phase != SourceEvidence.Phase.PREVIEW_READY ||
                live.width <= 0 || live.height <= 0 || wallTimeMillis <= 0) return null;
        return new SourceVerification(wallTimeMillis, live.width, live.height,
                live.fpsMin, live.fpsMax, carlifeVersion, true, touchConfirmed);
    }

    public String serialize() {
        String encodedVersion = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(carlifeVersion.getBytes(StandardCharsets.UTF_8));
        return "2:" + verifiedAtMillis + ":" + width + ":" + height + ":" + fpsMin + ":" + fpsMax +
                ":" + (previewRendered ? "1" : "0") + ":" + (touchConfirmed ? "1" : "0") + ":" + encodedVersion;
    }

    public static SourceVerification parse(String value) {
        if (value == null) return null;
        String[] fields = value.split(":", -1);
        try {
            if (fields.length == 5 && "1".equals(fields[0])) {
                long at = Long.parseLong(fields[1]);
                int width = Integer.parseInt(fields[2]), height = Integer.parseInt(fields[3]);
                if (!valid(at, width, height, 0, 0) || !flag(fields[4])) return null;
                return new SourceVerification(at, width, height, 0, 0, "未知", true, "1".equals(fields[4]));
            }
            if (fields.length != 9 || !"2".equals(fields[0])) return null;
            long at = Long.parseLong(fields[1]);
            int width = Integer.parseInt(fields[2]), height = Integer.parseInt(fields[3]);
            int fpsMin = Integer.parseInt(fields[4]), fpsMax = Integer.parseInt(fields[5]);
            if (!valid(at, width, height, fpsMin, fpsMax) || !flag(fields[6]) || !flag(fields[7]) ||
                    fields[8].length() > 160) return null;
            String version = new String(Base64.getUrlDecoder().decode(fields[8]), StandardCharsets.UTF_8);
            return new SourceVerification(at, width, height, fpsMin, fpsMax, version,
                    "1".equals(fields[6]), "1".equals(fields[7]));
        } catch (IllegalArgumentException ignored) { return null; }
    }

    private static boolean valid(long at, int width, int height, int fpsMin, int fpsMax) {
        return at > 0 && width >= 320 && width <= 4096 && height >= 180 && height <= 2304 &&
                fpsMin >= 0 && fpsMax >= fpsMin && fpsMax <= 240;
    }

    private static boolean flag(String value) { return "0".equals(value) || "1".equals(value); }

    private static String cleanVersion(String value) {
        if (value == null || value.isBlank()) return "未知";
        String clean = value.trim().replaceAll("[\\p{Cntrl}:]", "_");
        return clean.length() > 80 ? clean.substring(0, 80) : clean;
    }
}
