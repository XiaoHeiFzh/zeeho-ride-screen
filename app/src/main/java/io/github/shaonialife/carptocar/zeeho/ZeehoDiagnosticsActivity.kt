package io.github.shaonialife.carptocar.zeeho

import android.Manifest
import android.graphics.Typeface
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.widget.TextView
import android.widget.Toast
import android.widget.ScrollView
import android.widget.LinearLayout
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import io.github.shaonialife.carptocar.R
import io.github.shaonialife.carptocar.carlife.CarLifeProtocol
import java.text.DateFormat
import java.util.Date

/** On-demand tests and bounded, redacted session history. No filesystem work runs in the frame path. */
class ZeehoDiagnosticsActivity : AppCompatActivity() {
    private lateinit var ui: ZeehoSubpageUi
    private lateinit var sourceFacts: TextView
    private lateinit var outputFacts: TextView
    private lateinit var sourceAction: TextView
    private lateinit var journeyAction: TextView
    private lateinit var outputAction: TextView
    private lateinit var overview: TextView
    private lateinit var sourceStep: TextView
    private lateinit var networkStep: TextView
    private lateinit var videoStep: TextView
    private lateinit var visualStep: TextView
    private lateinit var timeline: TextView
    private lateinit var advice: TextView
    private lateinit var remoteStatus: TextView
    private lateinit var nativeKeyStatus: TextView
    private val remote by lazy {
        ZeehoRemoteController {
            remoteStatus.text = it
            if (::nativeKeyStatus.isInitialized) nativeKeyStatus.text = it
        }
    }
    private lateinit var savedSessionsPanel: android.widget.LinearLayout
    private lateinit var stageChoicePanel: android.widget.LinearLayout
    private lateinit var logSection: View
    private lateinit var logPreview: TextView
    private var loadedLog: String? = null
    private var loadedStage: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private var afterPermission: (() -> Unit)? = null
    private val exportStore by lazy { ZeehoPendingExport(java.io.File(cacheDir, "zeeho-pending-export")) }
    private var pendingExportId: String? = null
    private val captureGate = ZeehoCaptureGate()
    private val captureFinish = Runnable {
        if (!captureGate.complete()) return@Runnable
        val sample = ZeehoStages.finishSourceCapture()
        if (sample == null) message("未取得可解码关键帧，或样本超过 8 MB；请查看日志")
        else {
            pendingExportId = exportStore.prepare(sample.data)
            exportRaw.launch("zeeho-source-${System.currentTimeMillis()}.h264")
        }
    }
    private val presentedOutput = ZeehoPresentedOutput()
    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val next = afterPermission; afterPermission = null
        if (result.values.all { it }) next?.invoke() else message("需要网络权限才能连接仪表")
    }
    private val exportLog = registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        val bytes = exportStore.consume(pendingExportId); pendingExportId = null
        if (uri != null && bytes != null) runCatching {
            contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                ?: error("无法打开目标文件")
        }.onFailure { message("保存日志失败：${it.message}") }
    }
    private val exportRaw = registerForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val bytes = exportStore.consume(pendingExportId); pendingExportId = null
        if (uri != null && bytes != null) runCatching {
            contentResolver.openOutputStream(uri)?.use { it.write(bytes) } ?: error("无法打开目标文件")
        }.onFailure { message("保存码流失败：${it.message}") }
    }
    private val refresh = object : Runnable {
        override fun run() {
            val source = ZeehoStages.sourceSnapshot()
            val output = ZeehoStages.outputSnapshot()
            presentedOutput.present(output)
            if (hasWindowFocus() && ZeehoStages.carLifeLaunchGate.consumeIfReady(output.phase,
                    source.phase == SourceEvidence.Phase.VIDEO_RECEIVING ||
                        source.phase == SourceEvidence.Phase.PREVIEW_READY))
                handler.post { if (!isFinishing && hasWindowFocus()) openCarLife() }
            val sourceLive = ZeehoStages.isSourceRunning() && source.phase in setOf(
                SourceEvidence.Phase.VIDEO_RECEIVING, SourceEvidence.Phase.PREVIEW_READY)
            val networkReady = ZeehoStages.isOutputRunning() && output.phase in setOf(
                ZeehoOutputController.Phase.PXC_HANDSHAKE,
                ZeehoOutputController.Phase.WAIT_VIDEO, ZeehoOutputController.Phase.SENDING)
            val sending = output.phase == ZeehoOutputController.Phase.SENDING && output.framesSent > 0
            val confirmed = sending && !output.diagnostic && output.sessionId.isNotBlank() &&
                output.sessionId == ZeehoStages.confirmedOutputSessionId()
            overview.text = when {
                source.phase == SourceEvidence.Phase.STALE && ZeehoStages.isOutputRunning() ->
                    "车联画面停帧 · 仪表连接正在保持或恢复"
                confirmed -> "本次真实画面已由你目视确认"
                sending -> "视频帧已发送 · 请查看仪表确认画面"
                ZeehoStages.isOutputRunning() -> "正在连接仪表 · ${output.detail}"
                sourceLive -> "手机已收到视频 · 仪表尚未连接"
                else -> "等待车联画面与仪表连接"
            }
            advice.text = if (output.phase == ZeehoOutputController.Phase.ERROR)
                ZeehoDiagnosticAdvice.forFailure(output.detail)
                else if (source.phase == SourceEvidence.Phase.STALE)
                    "车联画面暂时停帧。保持当前连接，返回 CarLife+ 等待恢复；请勿反复配对仪表。"
                else "连接过程中会自动显示下一步；原始异常和脱敏日志收在下方。"
            sourceStep.text = if (sourceLive) "✓ 车联取流 · 已收到 ${source.frames} 帧，内容待预览确认"
                else "○ 车联取流 · ${if (ZeehoStages.isSourceRunning()) "等待画面" else "尚未开始"}"
            networkStep.text = if (networkReady) "✓ 仪表网络 · 已进入协议会话"
                else "○ 仪表网络 · ${if (ZeehoStages.isOutputRunning()) output.detail else "尚未连接"}"
            videoStep.text = if (sending) "✓ 发送画面 · 已发送 ${output.framesSent} 帧"
                else "○ 发送画面 · 等待首帧"
            visualStep.text = if (confirmed) "✓ 目视确认 · 本次真实画面已记录"
                else "○ 目视确认 · ${if (output.diagnostic) "测试图不能证明真实画面" else "请在仪表查看真实画面"}"
            val events = ZeehoTimeline.recent(ZeehoStages.recentLog(), 12)
            timeline.text = if (events.isEmpty()) "连接后将在这里显示每一步"
                else events.joinToString("\n") {
                    "${java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault()).format(Date(it.atMillis))}   ${it.label}"
                }
            val size = if (source.width > 0 && source.height > 0) "${source.width} × ${source.height}" else "等待真实尺寸"
            sourceAction.text = when {
                ZeehoStages.isSourceRunning() && ZeehoStages.isOutputRunning() && !output.diagnostic ->
                    "停止车联取流与仪表输出"
                ZeehoStages.isSourceRunning() -> "停止车联取流"
                else -> "开始单独取流"
            }
            journeyAction.text = when {
                ZeehoStages.isOutputRunning() -> "结束本次连接"
                ZeehoStages.isSourceRunning() -> "继续连接仪表"
                else -> "开始完整连接"
            }
            outputAction.text = if (ZeehoStages.isOutputRunning()) "断开仪表输出" else "连接仪表输出"
            val frameAge = if (source.lastFrameAtMillis > 0)
                "${((android.os.SystemClock.elapsedRealtime() - source.lastFrameAtMillis).coerceAtLeast(0)) / 1_000} 秒前"
                else "尚未收到"
            outputFacts.text = "${output.phase} · ${output.detail}\n" +
                "仪表请求 ${output.targetSize} · 已发送 ${output.framesSent} 帧\n" +
                "视频路径 ${output.path} · 发热等级 ${output.thermal} · 会话 ${output.sessionId.take(8)}"
            sourceFacts.text = "$size · ${source.fpsCurrent} FPS · 收到 ${source.frames} 帧\n" +
                "最近视频帧：$frameAge · 源状态 ${source.phase}\n" +
                "手机预览：${if (source.previewRendered) "已解码，内容待目视确认" else "未验证"} · " +
                "触摸报文 ${ZeehoStages.touchPackets()} 次"
            handler.postDelayed(this, 1_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ZeehoAppearance.apply(this)
        super.onCreate(savedInstanceState)
        pendingExportId = savedInstanceState?.getString("pending_export_id")
        exportStore.prune()
        setContentView(R.layout.activity_zeeho_subpage)
        ui = ZeehoSubpageUi(this)
        ui.header("本次连接过程", "先看当前状态和下一步；技术工具收在页面下方")
        val summary = ui.section("本次连接")
        overview = ui.label("正在读取状态", 16, bold = true).also(summary::addView)
        advice = ui.label("正在判断下一步", 13).apply {
            setPadding(0, ui.dp(9), 0, 0)
        }.also(summary::addView)
        journeyAction = ui.row(summary, "开始完整连接", "连接仪表网络 → 等车联画面 → 输出到仪表") {
            if (ZeehoStages.isOutputRunning()) ZeehoSessionExit.confirm(this)
            else startRide()
        }
        val stages = ui.section("分阶段状态")
        sourceStep = ui.label("○ 车联取流", 12).also(stages::addView)
        networkStep = ui.label("○ 仪表网络", 12).also(stages::addView)
        videoStep = ui.label("○ 发送画面", 12).also(stages::addView)
        visualStep = ui.label("○ 目视确认", 12).also(stages::addView)
        listOf(sourceStep, networkStep, videoStep, visualStep).forEach { it.minHeight = ui.dp(37) }
        val progress = ui.section("本次过程")
        timeline = ui.label("连接后将在这里显示每一步", 12).apply {
            setLineSpacing(ui.dp(8).toFloat(), 1f)
        }.also(progress::addView)
        val logs = ui.section("连接记录")
        ui.row(logs, "导出本次连接报告", "车联、直连、仪表和后台事件合在一份记录") { exportLatestComplete() }
        ui.row(logs, "查看最近一次会话", "按事件和阶段查看") { showLatestSession() }
        ui.row(logs, "查看历史连接", "最近 20 次、最多 7 天") { showSavedSessions() }
        savedSessionsPanel = ui.section("选择会话").apply { visibility = View.GONE }
        stageChoicePanel = ui.section("选择查看内容").apply { visibility = View.GONE }
        val raw = ui.section("原始记录")
        logSection = raw
        logPreview = ui.label("", 11).apply {
            typeface = Typeface.MONOSPACE
            background = ContextCompat.getDrawable(this@ZeehoDiagnosticsActivity, R.drawable.zeeho_log_panel)
            setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10))
            setTextIsSelectable(true)
        }.also(raw::addView)
        ui.row(raw, "导出完整日志", "保存已脱敏的本次所选阶段") {
            val content = loadedLog ?: return@row
            pendingExportId = exportStore.prepare(content.toByteArray(Charsets.UTF_8))
            exportLog.launch("zeeho-${loadedStage ?: "all"}-${System.currentTimeMillis()}.txt")
        }
        raw.visibility = View.GONE
        val advancedPanels = mutableListOf<View>()
        val advanced = ui.section("高级诊断")
        ui.row(advanced, "显示或收起开发工具", "单独取流、协议按键、诊断图与原始样本") {
            val next = if (advancedPanels.firstOrNull()?.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            advancedPanels.forEach { it.visibility = next }
        }
        val source = ui.section("车联取流")
        advancedPanels.add(source.apply { visibility = View.GONE })
        sourceFacts = ui.label("等待状态", 13).also(source::addView)
        sourceAction = ui.row(source, "开始单独取流", "不用连接仪表，可先验证手机端") {
            service(if (ZeehoStages.isSourceRunning()) ZeehoBridgeService.ACTION_STOP_SOURCE
                else ZeehoBridgeService.ACTION_START_SOURCE)
        }
        ui.row(source, "唤起手机车联", "荣耀/一加入口测试；以真实视频帧确认连接") {
            openCarLife()
        }
        ui.row(source, "打开全屏交互预览") {
            ZeehoMotion.open(this, Intent(this, ZeehoPreviewActivity::class.java))
        }
        ui.row(source, "确认触摸响应", "请在预览中操作后，目视确认画面变化") {
            ZeehoStages.confirmTouch()
            message(if (ZeehoStages.touchConfirmed()) "已记录本次触摸响应" else "尚无触摸报文，请先打开预览操作")
        }
        ui.row(source, "录制 5 秒原始 H.264 样本", "仅手动导出，可能包含导航和个人信息") { captureSource() }

        val remotePanel = ui.section("车联遥控")
        advancedPanels.add(remotePanel.apply { visibility = View.GONE })
        remoteStatus = ui.label("滑动会移动当前车联画面；点按会触摸画面中心。请以预览中的实际变化为准。", 12)
            .also(remotePanel::addView)
        ui.row(remotePanel, "下滑画面") { remote.touch(ZeehoRemoteActions.Action.PREVIOUS) }
        ui.row(remotePanel, "点按画面中心") { remote.touch(ZeehoRemoteActions.Action.CONFIRM) }
        ui.row(remotePanel, "上滑画面") { remote.touch(ZeehoRemoteActions.Action.NEXT) }
        ui.label("按住说话 · 使用手机麦克风", 15, bold = true).apply {
            minHeight = ui.dp(56)
            gravity = android.view.Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> remote.voice(true)
                    MotionEvent.ACTION_UP -> { remote.voice(false); view.performClick() }
                    MotionEvent.ACTION_CANCEL -> remote.voice(false)
                }
                true
            }
        }.also(remotePanel::addView)

        val nativeKeys = ui.section("CarLife 原生按键测试")
        advancedPanels.add(nativeKeys.apply { visibility = View.GONE })
        nativeKeyStatus = ui.label("连接车联画面后点按；“已写入”只代表消息发出，请看预览确认效果。", 12)
            .also(nativeKeys::addView)
        addNativeKeyButtons(nativeKeys)

        val dashboard = ui.section("仪表输出")
        advancedPanels.add(dashboard.apply { visibility = View.GONE })
        outputFacts = ui.label("等待状态", 13).also(dashboard::addView)
        outputAction = ui.row(dashboard, "连接仪表输出", "取流可独立运行；仪表连接后自动接上画面") {
            if (ZeehoStages.isOutputRunning()) service(ZeehoBridgeService.ACTION_STOP_OUTPUT)
            else startOutput()
        }
        ui.row(dashboard, "打开系统 WLAN 直连", "自动配对失败时在系统页点已记住的仪表；此页会自动继续") {
            ZeehoP2pSettings.open(this)
        }
        ui.row(dashboard, "仅发送仪表诊断图", "用于检查网络和仪表解码；不证明车联画面正常") {
            if (!ZeehoDiagnosticActions.canSendTestImage(ZeehoStages.isOutputRunning()))
                message("先断开当前仪表输出，再发送诊断图")
            else withWifiPermission { service(ZeehoBridgeService.ACTION_TEST_OUTPUT) }
        }
        ui.row(dashboard, "我已在仪表看见真实画面") {
            val snapshot = ZeehoStages.outputSnapshot()
            val id = presentedOutput.confirmableId(snapshot)
            val ok = id != null && ZeehoStages.confirmOutputPicture(this, id)
            message(if (ok) "已记录本次目视确认" else "请先发送真实车联画面，并在仪表上确认")
        }

        ui.note("收到帧和发送帧只说明链路活动。画面是否可见，以手机预览及仪表目视为准。")
    }

    private fun captureSource() {
        if (!ZeehoDiagnosticActions.canCaptureSource(ZeehoStages.isSourceRunning())) {
            message("请先开始车联取流，再录制样本"); return
        }
        if (!captureGate.begin()) { message("正在录制，请稍候"); return }
        if (!ZeehoStages.startSourceCapture()) {
            captureGate.cancel(); message("取流尚未准备好，无法录制样本"); return
        }
        message("正在录制 5 秒，请保持车联连接")
        handler.postDelayed(captureFinish, 5_000)
    }

    private fun startRide() {
        when (ZeehoStartDecision.forProfile(ZeehoStages.profile(this), ZeehoStages.selectedNetworkHandle != null)) {
            ZeehoStartDecision.ADD_INSTRUMENT -> ZeehoMotion.open(this,
                Intent(this, ZeehoDevicePickerActivity::class.java)
                    .putExtra(ZeehoDevicePickerActivity.EXTRA_START_RIDE, true))
            ZeehoStartDecision.CONFIGURE_WIFI -> ZeehoMotion.open(this,
                Intent(this, ZeehoSettingsActivity::class.java))
            ZeehoStartDecision.CONNECT -> withWifiPermission { service(ZeehoBridgeService.ACTION_START_RIDE) }
        }
    }

    private fun openCarLife() {
        if (!ZeehoCarLifeLauncher.open(this)) message(ZeehoCarLifeLauncher.failureMessage(this))
    }

    private fun startOutput() {
        when (ZeehoStartDecision.forProfile(ZeehoStages.profile(this), ZeehoStages.selectedNetworkHandle != null)) {
            ZeehoStartDecision.ADD_INSTRUMENT -> ZeehoMotion.open(this,
                Intent(this, ZeehoDevicePickerActivity::class.java)
                    .putExtra(ZeehoDevicePickerActivity.EXTRA_START_RIDE, true))
            ZeehoStartDecision.CONFIGURE_WIFI -> ZeehoMotion.open(this,
                Intent(this, ZeehoSettingsActivity::class.java))
            ZeehoStartDecision.CONNECT -> withWifiPermission { service(ZeehoBridgeService.ACTION_START_OUTPUT) }
        }
    }

    private fun exportLatestComplete() = exportSessions(1, "zeeho-all")

    private fun exportRecentComplete() = exportSessions(3, "zeeho-recent")

    private fun exportSessions(count: Int, filePrefix: String) {
        Thread {
            val text = runCatching {
                ZeehoStages.savedLogSessions(this).take(count).asReversed()
                    .joinToString("\n\n") { session ->
                        "===== ${DateFormat.getDateTimeInstance().format(Date(session.startedAtMillis))} " +
                            "${session.id} =====\n" + ZeehoStages.readSavedLog(this, session.id)
                    }
            }.getOrNull()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (text.isNullOrBlank()) message("本次还没有可导出的连接记录")
                else {
                    pendingExportId = exportStore.prepare(text.toByteArray(Charsets.UTF_8))
                    exportLog.launch("$filePrefix-${System.currentTimeMillis()}.txt")
                }
            }
        }.start()
    }

    private fun showSavedSessions() {
        Thread {
            val sessions = runCatching { ZeehoStages.savedLogSessions(this) }.getOrDefault(emptyList())
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                savedSessionsPanel.removeAllViews()
                if (sessions.isEmpty()) {
                    savedSessionsPanel.addView(ui.label("尚无保存的连接记录", 13))
                } else sessions.forEach { session ->
                    ui.row(savedSessionsPanel,
                        DateFormat.getDateTimeInstance().format(Date(session.startedAtMillis)),
                        "${session.bytes / 1024} KB · 已脱敏") { chooseStage(session.id) }
                }
                savedSessionsPanel.visibility = View.VISIBLE
                scrollTo(savedSessionsPanel)
            }
        }.start()
    }

    private fun showLatestSession() {
        Thread {
            val id = runCatching { ZeehoStages.savedLogSessions(this).firstOrNull()?.id }.getOrNull()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                if (id == null) message("尚无连接记录") else chooseStage(id)
            }
        }.start()
    }

    private fun chooseStage(sessionId: String?) {
        if (sessionId == null) return
        stageChoicePanel.removeAllViews()
        listOf("车联取流" to "源端", "仪表输出" to "仪表端", "遥控操作" to "遥控",
            "全部" to null).forEach { (label, stage) ->
            ui.row(stageChoicePanel, label) {
                stageChoicePanel.visibility = View.GONE
                Thread {
                    val content = runCatching { ZeehoStages.readSavedLog(this, sessionId, stage) }.getOrDefault("")
                    runOnUiThread { if (!isFinishing && !isDestroyed) showLog(content, stage) }
                }.start()
            }
        }
        stageChoicePanel.visibility = View.VISIBLE
        scrollTo(stageChoicePanel)
    }

    private fun showLog(content: String, stage: String?) {
        loadedLog = content
        loadedStage = stage
        logPreview.text = "${stage ?: "全部"} · 最近记录\n" + ZeehoDiagnosticActions.preview(content)
        logSection.visibility = View.VISIBLE
        scrollTo(logSection)
    }

    private fun scrollTo(view: View) {
        view.post { (ui.content.parent as? ScrollView)?.smoothScrollTo(0, view.top) }
    }

    private fun addNativeKeyButtons(panel: LinearLayout) {
        val key = CarLifeProtocol.HardKey
        val rows = listOf(
            listOf("主页" to key.HOME, "返回" to key.BACK, "导航" to key.NAVI),
            listOf("媒体" to key.MEDIA, "上一项" to key.SELECTOR_PREVIOUS, "下一项" to key.SELECTOR_NEXT),
            listOf("← 左" to key.MOVE_LEFT, "↑ 上" to key.MOVE_UP, "→ 右" to key.MOVE_RIGHT),
            listOf("↓ 下" to key.MOVE_DOWN, "确认" to key.OK),
            listOf("音量 −" to key.VOLUME_SUB, "音量 +" to key.VOLUME_ADD),
            listOf("语音开始" to key.VR_START, "语音结束" to key.VR_STOP),
        )
        rows.forEach { entries ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            entries.forEach { (label, code) ->
                val button = ui.label(label, 14, bold = true).apply {
                    gravity = android.view.Gravity.CENTER
                    minHeight = ui.dp(52)
                    background = ContextCompat.getDrawable(this@ZeehoDiagnosticsActivity, R.drawable.zeeho_secondary_button)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener { remote.nativeKey(label, code) }
                }
                row.addView(button, LinearLayout.LayoutParams(0, ui.dp(52), 1f).apply {
                    leftMargin = ui.dp(3)
                    rightMargin = ui.dp(3)
                })
            }
            panel.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = ui.dp(8) })
        }
    }

    private fun withWifiPermission(next: () -> Unit) {
        val required = if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.NEARBY_WIFI_DEVICES)
            else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing = required.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) next() else { afterPermission = next; permission.launch(missing.toTypedArray()) }
    }
    private fun service(action: String) {
        val intent = Intent(this, ZeehoBridgeService::class.java).setAction(action)
        ZeehoStages.selectedNetworkHandle?.let { intent.putExtra(ZeehoBridgeService.EXTRA_NETWORK_HANDLE, it) }
        ContextCompat.startForegroundService(this, intent)
    }
    private fun message(value: String) { Toast.makeText(this, value, Toast.LENGTH_LONG).show() }
    override fun onResume() { super.onResume(); ZeehoAppearance.apply(this); ZeehoStages.uiVisible = true;
        ZeehoStages.logUiChange("开发控制台", true); handler.post(refresh) }
    override fun onPause() {
        remote.voice(false)
        handler.removeCallbacks(refresh)
        handler.removeCallbacks(captureFinish)
        if (captureGate.complete()) ZeehoStages.finishSourceCapture()
        ZeehoStages.logUiChange("开发控制台", false)
        ZeehoStages.uiVisible = false
        super.onPause()
    }
    override fun onDestroy() {
        remote.close()
        super.onDestroy()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("pending_export_id", pendingExportId)
        super.onSaveInstanceState(outState)
    }
}
