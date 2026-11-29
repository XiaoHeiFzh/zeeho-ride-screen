package io.github.shaonialife.carptocar.zeeho;

import java.io.EOFException;
import java.io.IOException;
import java.net.BindException;
import java.net.ConnectException;
import java.net.SocketException;
import java.net.SocketTimeoutException;

/** Recovery decisions shared by the output worker and presentation layer. */
public final class ZeehoOutputRecovery {
    private static final long[] DELAYS = { 1_000, 2_000, 4_000, 8_000, 15_000, 30_000, 30_000, 30_000 };

    private ZeehoOutputRecovery() {}

    public static boolean waitForSource(SourceEvidence.Phase phase) {
        return phase != SourceEvidence.Phase.STOPPED;
    }

    /** Zero means the error needs a user action, or the retry budget is exhausted. */
    public static long delayMillis(int attempt, Exception error) {
        if (attempt < 1 || attempt > DELAYS.length) return 0;
        if (error instanceof BindException) {
            if (!hasCauseText(error, "EADDRINUSE", "Address already in use")) return 0;
            long[] bindDelays = { 1_000, 2_000, 4_000 };
            return attempt <= bindDelays.length ? bindDelays[attempt - 1] : 0;
        }
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException || cause instanceof ConnectException
                    || cause instanceof SocketException || cause instanceof EOFException)
                return DELAYS[attempt - 1];
        }
        String message = error.getMessage();
        if (error instanceof IOException && "PXC session closed".equals(message)) return DELAYS[attempt - 1];
        if (message != null && (message.contains("系统代码 2") || message.contains("仪表连接已断开")
                || message.contains("直连未建立"))) return DELAYS[attempt - 1];
        return 0;
    }

    /** A single successful frame is not evidence that the link became stable. */
    public static int nextFailureCount(int previous, boolean sentFrame, long connectedMillis) {
        return sentFrame && connectedMillis >= 30_000 ? 1 : previous + 1;
    }

    public static String userMessage(Exception error) {
        if (error instanceof BindException) {
            for (Throwable cause = error; cause != null; cause = cause.getCause()) {
                String raw = cause.getMessage();
                if (raw != null && (raw.contains("EADDRNOTAVAIL") || raw.contains("Cannot assign requested address")))
                    return "仪表直连地址在建立通讯时已失效。请查看本次连接记录中的本机地址状态，再重新连接";
                if (raw != null && (raw.contains("EADDRINUSE") || raw.contains("Address already in use")))
                    return "仪表通信端口连续绑定失败。请稍后重试；具体端口和释放记录见本次连接记录";
            }
            return "仪表通信端口绑定失败。请查看本次连接记录中的原始错误和本机直连地址状态";
        }
        if (error instanceof SecurityException)
            return "需要附近设备权限才能连接仪表。请在系统应用权限中允许后重试";
        String message = error.getMessage();
        if (message != null && message.contains("系统代码 2"))
            return "手机正在处理其他 WLAN 直连请求。请稍后重试，或断开其他直连设备";
        if (message != null && message.contains("直连群组地址未就绪"))
            return "仪表直连已出现，但手机尚未取得地址。请关闭并重新打开仪表投屏后重试";
        if (error instanceof SocketTimeoutException)
            return "仪表响应超时。请确认仪表投屏页面仍打开，然后重试";
        return message == null || message.isEmpty() ? "仪表输出失败，请查看诊断记录" : message;
    }

    private static boolean hasCauseText(Throwable error, String first, String second) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            String message = cause.getMessage();
            if (message != null && (message.contains(first) || message.contains(second))) return true;
        }
        return false;
    }
}
