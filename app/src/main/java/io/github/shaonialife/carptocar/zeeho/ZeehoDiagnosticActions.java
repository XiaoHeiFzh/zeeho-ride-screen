package io.github.shaonialife.carptocar.zeeho;

/** Safety gates and bounded text presentation for the tucked-away diagnostics screen. */
public final class ZeehoDiagnosticActions {
    private ZeehoDiagnosticActions() {}
    public static boolean canSendTestImage(boolean outputRunning) { return !outputRunning; }
    public static boolean canCaptureSource(boolean sourceRunning) { return sourceRunning; }
    public static String preview(String log) {
        if (log == null || log.isEmpty()) return "暂无记录";
        return log.length() <= 6000 ? log : "…仅显示最近记录，导出包含完整日志\n\n" + log.substring(log.length() - 5900);
    }
}
