package io.github.shaonialife.carptocar.zeeho;

/** Quick labels and defaults, not a claim that this app has verified either instrument. */
public final class ZeehoDashboardPresets {
    public static final String[] LABELS = {"AE5i Pro（待实测）", "AE4 MAX2+ · 6.2 寸（待实测）", "自定义仪表"};
    private ZeehoDashboardPresets() {}

    public static ZeehoDashboardProfile choose(int index, ZeehoDashboardProfile current,
                                               ZeehoDashboardProfile custom) {
        ZeehoDashboardProfile.Transport preferred = current == null
                ? ZeehoDashboardProfile.Transport.WIFI : current.transport;
        if (index == 2) return custom != null ? custom : new ZeehoDashboardProfile(
                "自定义仪表", null, null, "192.168.0.1", ZeehoDashboardProfile.Security.OPEN,
                1024, 480, true, ZeehoDashboardProfile.Kind.CUSTOM, preferred, null);
        if (index < 0 || index > 1) throw new IllegalArgumentException("unknown preset");
        String name = index == 0 ? "AE5i Pro" : "AE4 MAX2+ · 6.2 寸";
        ZeehoDashboardProfile.Kind kind = index == 0 ? ZeehoDashboardProfile.Kind.AE5I_PRO
                : ZeehoDashboardProfile.Kind.AE4_MAX2_PLUS;
        if (current != null && kind == current.kind) return current;
        if (custom != null && kind == custom.kind) return custom;
        return new ZeehoDashboardProfile(name, null, null, "192.168.0.1",
                ZeehoDashboardProfile.Security.OPEN, 1024, 480, true, kind, preferred, null);
    }
}
