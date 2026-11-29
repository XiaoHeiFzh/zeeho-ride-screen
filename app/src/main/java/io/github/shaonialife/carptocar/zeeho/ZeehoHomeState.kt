package io.github.shaonialife.carptocar.zeeho

/** Presentation state derived from the two independent transport stages. */
object ZeehoHomeState {
    enum class Stage { IDLE, WAITING, SOURCE_READY, CONNECTING, SENDING, CONFIRMED, ERROR }
    enum class PrimaryAction { START_RIDE, START_SOURCE, OPEN_CARLIFE, OPEN_P2P_SETTINGS, CONNECT_OUTPUT, STOP_OUTPUT, OPEN_DIAGNOSTICS }
    enum class StepTone { PENDING, ACTIVE, COMPLETE }
    data class Step(val label: String, val tone: StepTone) {
        val text: String get() = "${when (tone) {
            StepTone.PENDING -> "○"; StepTone.ACTIVE -> "●"; StepTone.COMPLETE -> "✓"
        }} $label"
    }

    data class UiState(
        val stage: Stage,
        val title: String,
        val detail: String,
        val primaryLabel: String,
        val primaryAction: PrimaryAction,
        val showVisualConfirmation: Boolean = false,
        val sourceLive: Boolean = false,
        val diagnostic: Boolean = false,
    ) {
        val sourceStep: Step get() = Step("车联画面", when {
            sourceLive -> StepTone.COMPLETE
            stage == Stage.WAITING || (stage == Stage.CONNECTING && primaryAction == PrimaryAction.OPEN_CARLIFE) -> StepTone.ACTIVE
            else -> StepTone.PENDING
        })
        val outputStep: Step get() = Step(if (stage == Stage.SENDING || stage == Stage.CONFIRMED)
            "仪表送帧" else "仪表连接", when (stage) {
            Stage.SENDING, Stage.CONFIRMED -> StepTone.COMPLETE
            Stage.CONNECTING -> StepTone.ACTIVE
            else -> StepTone.PENDING
        })
        val visualStep: Step get() = Step(when {
            diagnostic -> "测试图"
            stage == Stage.CONFIRMED -> "已确认"
            stage == Stage.SENDING -> "待确认"
            else -> "确认出画"
        }, if (stage == Stage.CONFIRMED) StepTone.COMPLETE else StepTone.PENDING)
        val progressLabel: String get() = listOf(sourceStep, outputStep, visualStep).joinToString(" · ") { it.text }
    }

    fun resolve(source: SourceEvidence.Snapshot, output: ZeehoOutputController.Snapshot,
                sourceRunning: Boolean, outputRunning: Boolean,
                confirmedSessionId: String?, sourceError: String? = null): UiState {
        if (output.phase == ZeehoOutputController.Phase.ERROR) {
            val portConflict = output.detail.contains("端口") && output.detail.contains("占用")
            return UiState(Stage.ERROR, "仪表连接需要处理", output.detail,
                if (portConflict) "查看处理方法" else "重试连接仪表",
                if (portConflict) PrimaryAction.OPEN_DIAGNOSTICS else PrimaryAction.CONNECT_OUTPUT,
                sourceLive = live(source))
        }
        if (outputRunning) return when (output.phase) {
            ZeehoOutputController.Phase.WAIT_SOURCE -> UiState(
                Stage.WAITING, "等待车联画面", "骑行屏将自动发起 CarLife+ 无线连接", "连接 CarLife+",
                PrimaryAction.OPEN_CARLIFE,
            )
            ZeehoOutputController.Phase.WAIT_WIFI -> if (output.detail.contains("系统 WLAN 直连")) UiState(
                Stage.CONNECTING, "请在系统中连接仪表", output.detail, "打开 WLAN 直连",
                PrimaryAction.OPEN_P2P_SETTINGS, sourceLive = live(source),
            ) else UiState(
                Stage.CONNECTING, "正在连接仪表 Wi-Fi", output.detail, "断开仪表",
                PrimaryAction.STOP_OUTPUT, sourceLive = live(source),
            )
            ZeehoOutputController.Phase.PXC_HANDSHAKE -> UiState(
                Stage.CONNECTING, "正在连接仪表", output.detail, "断开仪表",
                PrimaryAction.STOP_OUTPUT, sourceLive = live(source),
            )
            ZeehoOutputController.Phase.WAIT_VIDEO -> if (source.phase == SourceEvidence.Phase.STALE) UiState(
                Stage.CONNECTING, "仪表已连接，车联画面中断", "请在 CarLife+ 中重新选择无线连接；仪表直连仍保持",
                "打开 CarLife+", PrimaryAction.OPEN_CARLIFE,
            ) else UiState(
                Stage.CONNECTING, "仪表已连接，等待画面", output.detail, "断开仪表",
                PrimaryAction.STOP_OUTPUT, sourceLive = live(source),
            )
            ZeehoOutputController.Phase.RECONNECTING -> UiState(
                Stage.CONNECTING, "正在恢复仪表连接", output.detail, "断开仪表",
                PrimaryAction.STOP_OUTPUT, sourceLive = live(source),
            )
            ZeehoOutputController.Phase.SENDING -> {
                val confirmed = !output.diagnostic && output.framesSent > 0 &&
                    output.sessionId.isNotBlank() && output.sessionId == confirmedSessionId
                UiState(
                    if (confirmed) Stage.CONFIRMED else Stage.SENDING,
                    if (output.framesSent == 0L) "等待第一帧送达仪表" else if (output.diagnostic) "测试图已送往仪表" else if (confirmed) "本次仪表已确认出画" else "画面已送往仪表",
                    if (output.framesSent == 0L) "仪表连接已建立，正在等待视频帧" else if (output.diagnostic) "请在仪表上查看测试图" else if (confirmed) "你已在仪表上目视确认本次画面" else "请直接查看仪表是否显示真实画面",
                    "断开仪表", PrimaryAction.STOP_OUTPUT,
                    showVisualConfirmation = !output.diagnostic && !confirmed && output.framesSent > 0,
                    sourceLive = live(source),
                    diagnostic = output.diagnostic,
                )
            }
            else -> idleSource(source, sourceRunning)
        }
        if (!sourceRunning && !sourceError.isNullOrBlank()) return UiState(
            Stage.ERROR, "车联取流启动失败", sourceError, "重新开始骑行屏", PrimaryAction.START_RIDE)
        return idleSource(source, sourceRunning)
    }

    private fun idleSource(source: SourceEvidence.Snapshot, sourceRunning: Boolean): UiState {
        if (!sourceRunning) return UiState(Stage.IDLE, "准备连接", "连接后自动接收 CarLife+ 画面并输出到仪表",
            "开始骑行屏", PrimaryAction.START_RIDE)
        if (live(source)) return UiState(Stage.SOURCE_READY, "车联视频已接收",
            "手机已经收到连续视频；画面内容请在预览中检查", "连接仪表",
            PrimaryAction.CONNECT_OUTPUT, sourceLive = true)
        return UiState(Stage.WAITING,
            if (source.phase == SourceEvidence.Phase.STALE) "车联画面已中断" else "等待 CarLife+ 连接",
            if (source.phase == SourceEvidence.Phase.STALE) "请在 CarLife+ 中重新选择无线连接" else "请在 CarLife+ 中选择无线连接",
            "打开 CarLife+", PrimaryAction.OPEN_CARLIFE)
    }

    private fun live(source: SourceEvidence.Snapshot) = source.phase == SourceEvidence.Phase.VIDEO_RECEIVING ||
        source.phase == SourceEvidence.Phase.PREVIEW_READY
}
