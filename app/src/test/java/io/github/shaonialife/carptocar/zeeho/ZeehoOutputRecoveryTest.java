package io.github.shaonialife.carptocar.zeeho;

import org.junit.Test;
import java.io.EOFException;
import java.io.IOException;
import java.net.BindException;
import java.net.SocketException;
import java.net.SocketTimeoutException;

import static org.junit.Assert.*;

public class ZeehoOutputRecoveryTest {
    @Test public void temporarySourceGapKeepsSessionAlive() {
        assertTrue(ZeehoOutputRecovery.waitForSource(SourceEvidence.Phase.STALE));
        assertTrue(ZeehoOutputRecovery.waitForSource(SourceEvidence.Phase.CONNECTED_NO_VIDEO));
        assertFalse(ZeehoOutputRecovery.waitForSource(SourceEvidence.Phase.STOPPED));
    }

    @Test public void networkFailureRetriesWithBoundedDelay() {
        assertEquals(1_000L, ZeehoOutputRecovery.delayMillis(1, new SocketTimeoutException()));
        assertEquals(15_000L, ZeehoOutputRecovery.delayMillis(5, new SocketException("reset")));
        assertEquals(0L, ZeehoOutputRecovery.delayMillis(9, new SocketException("reset")));
        assertEquals(1_000L, ZeehoOutputRecovery.delayMillis(1, new EOFException("packet truncated")));
        assertEquals(1_000L, ZeehoOutputRecovery.delayMillis(1,
            new IOException("PXC channel 1234: packet truncated", new EOFException("packet truncated"))));
        assertEquals(1_000L, ZeehoOutputRecovery.delayMillis(1, new IOException("PXC session closed")));
        assertEquals(0L, ZeehoOutputRecovery.delayMillis(1, new IOException("invalid video pull request")));
        assertEquals(2_000L, ZeehoOutputRecovery.delayMillis(2,
            new IllegalStateException("WLAN 直连配对请求失败（系统代码 2）")));
    }

    @Test public void transientPortConflictRetriesButOtherBindFailuresDoNot() {
        BindException occupied = new BindException("PXC 本机端口 10922 绑定失败");
        occupied.initCause(new BindException("bind failed: EADDRINUSE (Address already in use)"));
        assertEquals(1_000L, ZeehoOutputRecovery.delayMillis(1, occupied));
        assertEquals(2_000L, ZeehoOutputRecovery.delayMillis(2, occupied));
        assertEquals(4_000L, ZeehoOutputRecovery.delayMillis(3, occupied));
        assertEquals(0L, ZeehoOutputRecovery.delayMillis(4, occupied));
        assertEquals(0L, ZeehoOutputRecovery.delayMillis(1,
            new BindException("bind failed: EADDRNOTAVAIL (Cannot assign requested address)")));
        assertEquals(0L, ZeehoOutputRecovery.delayMillis(1, new BindException("bind failed")));
    }

    @Test public void oneFrameDoesNotResetRepeatedFailureBudget() {
        assertEquals(8, ZeehoOutputRecovery.nextFailureCount(7, true, 1_000));
        assertEquals(1, ZeehoOutputRecovery.nextFailureCount(7, true, 30_000));
        assertEquals(8, ZeehoOutputRecovery.nextFailureCount(7, false, 30_000));
    }

    @Test public void portConflictExplainsNextAction() {
        String message = ZeehoOutputRecovery.userMessage(new BindException("Address already in use"));
        assertTrue(message.contains("端口"));
        assertTrue(message.contains("重试"));
        assertFalse(message.contains("其他"));
        assertFalse(message.contains("Address already in use"));
    }

    @Test public void missingLocalAddressIsNotReportedAsPortConflict() {
        BindException failure = new BindException("PXC 本机端口 10922 绑定失败");
        failure.initCause(new BindException("bind failed: EADDRNOTAVAIL (Cannot assign requested address)"));
        String message = ZeehoOutputRecovery.userMessage(failure);
        assertTrue(message.contains("直连地址"));
        assertFalse(message.contains("占用"));
    }

    @Test public void unknownBindFailureDoesNotGuessPortOwner() {
        BindException failure = new BindException("PXC 本机端口 10922 绑定失败");
        failure.initCause(new BindException("bind failed"));
        String message = ZeehoOutputRecovery.userMessage(failure);
        assertTrue(message.contains("绑定失败"));
        assertFalse(message.contains("占用"));
    }

    @Test public void busyAndPermissionFailuresHaveSpecificChineseGuidance() {
        assertTrue(ZeehoOutputRecovery.userMessage(
            new IllegalStateException("WLAN 直连配对请求失败（系统代码 2）")).contains("正在处理"));
        assertTrue(ZeehoOutputRecovery.userMessage(new SecurityException("permission denied"))
            .contains("附近设备"));
    }
}
