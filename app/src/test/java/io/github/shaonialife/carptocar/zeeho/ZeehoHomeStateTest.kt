package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeehoHomeStateTest {
    private fun source(live: Boolean): SourceEvidence.Snapshot {
        val evidence = SourceEvidence()
        if (live) {
            evidence.start(1_000)
            evidence.handshake(1_000)
            repeat(8) { evidence.frame(1024, 480, it == 0, 1_000L + it * 150) }
            return evidence.snapshot(2_100)
        }
        return evidence.snapshot(1_000)
    }

    private fun output(phase: ZeehoOutputController.Phase,
                       sessionId: String = "session-a", diagnostic: Boolean = false,
                       frames: Long = 0) = ZeehoOutputController.Snapshot(
        phase, "network detail", frames, ZeehoFramePolicy.Path.PASSTHROUGH,
        diagnostic, 0, ZeehoVideoSize(1024, 480), sessionId,
    )

    @Test fun `idle offers one action that starts the whole ride`() {
        val state = ZeehoHomeState.resolve(source(false), output(ZeehoOutputController.Phase.STOPPED),
            sourceRunning = false, outputRunning = false, confirmedSessionId = null)
        assertEquals(ZeehoHomeState.PrimaryAction.START_RIDE, state.primaryAction)
        assertEquals("开始骑行屏", state.primaryLabel)
    }

    @Test fun `live source offers dashboard connection without claiming visible preview`() {
        val state = ZeehoHomeState.resolve(source(true), output(ZeehoOutputController.Phase.STOPPED),
            sourceRunning = true, outputRunning = false, confirmedSessionId = null)
        assertEquals(ZeehoHomeState.PrimaryAction.CONNECT_OUTPUT, state.primaryAction)
        assertEquals("车联视频已接收", state.title)
        assertFalse(state.showVisualConfirmation)
    }

    @Test fun `sending frames needs current session visual confirmation`() {
        val state = ZeehoHomeState.resolve(source(true), output(ZeehoOutputController.Phase.SENDING, frames = 4),
            sourceRunning = true, outputRunning = true, confirmedSessionId = "previous-session")
        assertEquals("画面已送往仪表", state.title)
        assertTrue(state.showVisualConfirmation)
        assertEquals(ZeehoHomeState.PrimaryAction.STOP_OUTPUT, state.primaryAction)
    }

    @Test fun `diagnostic frames never offer real picture confirmation`() {
        val state = ZeehoHomeState.resolve(source(false),
            output(ZeehoOutputController.Phase.SENDING, diagnostic = true, frames = 2),
            sourceRunning = false, outputRunning = true, confirmedSessionId = null)
        assertFalse(state.showVisualConfirmation)
        assertEquals("测试图已送往仪表", state.title)
        assertTrue(state.progressLabel.contains("测试图"))
    }

    @Test fun `sending phase without a written frame does not claim delivery`() {
        val state = ZeehoHomeState.resolve(source(true), output(ZeehoOutputController.Phase.SENDING, frames = 0),
            sourceRunning = true, outputRunning = true, confirmedSessionId = null)
        assertEquals("等待第一帧送达仪表", state.title)
        assertFalse(state.showVisualConfirmation)
    }

    @Test fun `only matching output session remains confirmed`() {
        val confirmation = ZeehoOutputConfirmation()
        assertTrue(confirmation.confirm(output(ZeehoOutputController.Phase.SENDING, frames = 3)))
        assertTrue(confirmation.isConfirmed("session-a"))
        assertFalse(confirmation.isConfirmed("session-b"))
        assertFalse(confirmation.confirm(output(ZeehoOutputController.Phase.SENDING,
            sessionId = "diagnostic", diagnostic = true, frames = 3)))
        assertFalse(confirmation.confirm(output(ZeehoOutputController.Phase.WAIT_VIDEO,
            sessionId = "waiting")))
    }

    @Test fun `waiting and failure show actionable recovery`() {
        val waitingEvidence = SourceEvidence().apply { start(1_000) }.snapshot(1_000)
        val waiting = ZeehoHomeState.resolve(waitingEvidence, output(ZeehoOutputController.Phase.STOPPED),
            sourceRunning = true, outputRunning = false, confirmedSessionId = null)
        assertEquals(ZeehoHomeState.PrimaryAction.OPEN_CARLIFE, waiting.primaryAction)
        val failed = ZeehoHomeState.resolve(source(true), output(ZeehoOutputController.Phase.ERROR),
            sourceRunning = true, outputRunning = false, confirmedSessionId = null)
        assertEquals(ZeehoHomeState.PrimaryAction.CONNECT_OUTPUT, failed.primaryAction)
        assertTrue(failed.detail.contains("network detail"))
    }

    @Test fun `source startup error remains visible with retry action`() {
        val state = ZeehoHomeState.resolve(source(false), output(ZeehoOutputController.Phase.STOPPED),
            sourceRunning = false, outputRunning = false, confirmedSessionId = null,
            sourceError = "无法启动本机车联")
        assertEquals(ZeehoHomeState.Stage.ERROR, state.stage)
        assertEquals(ZeehoHomeState.PrimaryAction.START_RIDE, state.primaryAction)
        assertTrue(state.detail.contains("无法启动本机车联"))
    }

    @Test fun `recovering connection is shown as active and cancellable`() {
        val state = ZeehoHomeState.resolve(source(false), output(ZeehoOutputController.Phase.RECONNECTING),
            sourceRunning = true, outputRunning = true, confirmedSessionId = null)
        assertEquals(ZeehoHomeState.Stage.CONNECTING, state.stage)
        assertEquals(ZeehoHomeState.PrimaryAction.STOP_OUTPUT, state.primaryAction)
    }

    @Test fun `port conflict leads to diagnosis instead of rapid blind retries`() {
        val failed = output(ZeehoOutputController.Phase.ERROR).copy(
            detail = "仪表通信端口仍被占用。请关闭其他车联或桥接应用")
        val state = ZeehoHomeState.resolve(source(true), failed,
            sourceRunning = true, outputRunning = false, confirmedSessionId = null)
        assertEquals(ZeehoHomeState.PrimaryAction.OPEN_DIAGNOSTICS, state.primaryAction)
        assertEquals("查看处理方法", state.primaryLabel)
    }

    @Test fun `progress line distinguishes sent frames from confirmed picture`() {
        val sent = ZeehoHomeState.resolve(source(true),
            output(ZeehoOutputController.Phase.SENDING, frames = 4),
            sourceRunning = true, outputRunning = true, confirmedSessionId = null)
        assertTrue(sent.progressLabel.contains("待确认"))
        val confirmed = ZeehoHomeState.resolve(source(true),
            output(ZeehoOutputController.Phase.SENDING, frames = 4),
            sourceRunning = true, outputRunning = true, confirmedSessionId = "session-a")
        assertTrue(confirmed.progressLabel.contains("已确认"))
        assertEquals(ZeehoHomeState.StepTone.COMPLETE, sent.sourceStep.tone)
        assertEquals(ZeehoHomeState.StepTone.COMPLETE, sent.outputStep.tone)
        assertEquals(ZeehoHomeState.StepTone.PENDING, sent.visualStep.tone)
        assertEquals(ZeehoHomeState.StepTone.COMPLETE, confirmed.visualStep.tone)
    }

    @Test fun `waiting for carlife leaves instrument progress pending`() {
        val state = ZeehoHomeState.resolve(source(false),
            output(ZeehoOutputController.Phase.WAIT_SOURCE),
            sourceRunning = true, outputRunning = true, confirmedSessionId = null)
        assertEquals(ZeehoHomeState.StepTone.ACTIVE, state.sourceStep.tone)
        assertEquals(ZeehoHomeState.StepTone.PENDING, state.outputStep.tone)
    }

    @Test fun `stale carlife after manual direct connection offers source recovery`() {
        val evidence = SourceEvidence().apply {
            start(1_000)
            handshake(1_000)
            repeat(8) { frame(1024, 480, it == 0, 1_000L + it * 150) }
        }.snapshot(6_000)
        assertEquals(SourceEvidence.Phase.STALE, evidence.phase)
        val state = ZeehoHomeState.resolve(evidence,
            output(ZeehoOutputController.Phase.WAIT_VIDEO),
            sourceRunning = true, outputRunning = true, confirmedSessionId = null)
        assertEquals(ZeehoHomeState.PrimaryAction.OPEN_CARLIFE, state.primaryAction)
        assertEquals("打开 CarLife+", state.primaryLabel)
        assertEquals(ZeehoHomeState.StepTone.ACTIVE, state.sourceStep.tone)
        assertEquals(ZeehoHomeState.StepTone.ACTIVE, state.outputStep.tone)
    }

    @Test fun `system p2p fallback offers settings without duplicate end label`() {
        val waiting = output(ZeehoOutputController.Phase.WAIT_WIFI).copy(
            detail = "手机未受理自动配对；请在系统 WLAN 直连中连接 ZEEHO，App 会自动继续")
        val state = ZeehoHomeState.resolve(source(false), waiting,
            sourceRunning = false, outputRunning = true, confirmedSessionId = null)
        assertEquals(ZeehoHomeState.PrimaryAction.OPEN_P2P_SETTINGS, state.primaryAction)
        assertEquals("打开 WLAN 直连", state.primaryLabel)
        assertEquals(ZeehoHomeState.StepTone.PENDING, state.sourceStep.tone)
        assertEquals(ZeehoHomeState.StepTone.ACTIVE, state.outputStep.tone)
        val retrying = ZeehoHomeState.resolve(source(true), output(ZeehoOutputController.Phase.RECONNECTING),
            sourceRunning = true, outputRunning = true, confirmedSessionId = null)
        assertEquals("断开仪表", retrying.primaryLabel)
    }

    @Test fun `confirmation from previous handshake does not mark reconnected session`() {
        val previous = output(ZeehoOutputController.Phase.SENDING, sessionId = "before-reconnect", frames = 8)
        val confirmation = ZeehoOutputConfirmation()
        assertTrue(confirmation.confirm(previous))
        val newSession = output(ZeehoOutputController.Phase.SENDING, sessionId = "after-reconnect", frames = 1)
        val state = ZeehoHomeState.resolve(source(true), newSession, sourceRunning = true,
            outputRunning = true, confirmedSessionId = confirmation.confirmedSessionId)
        assertEquals(ZeehoHomeState.Stage.SENDING, state.stage)
        assertTrue(state.showVisualConfirmation)
    }
}
