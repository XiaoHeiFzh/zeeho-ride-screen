package io.github.shaonialife.carptocar.zeeho

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import io.github.shaonialife.carptocar.R
import io.github.shaonialife.carptocar.carlife.CarLifeHijack
import io.github.shaonialife.carptocar.carlife.CarLifeProtocol

/** Daily status home; transport remains owned by ZeehoStages and its foreground service. */
class ZeehoHomeActivity : AppCompatActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var stage: TextView
    private lateinit var title: TextView
    private lateinit var detail: TextView
    private lateinit var primary: TextView
    private lateinit var end: TextView
    private lateinit var profileName: TextView
    private lateinit var profileDetail: TextView
    private lateinit var sourceStatus: TextView
    private lateinit var outputStatus: TextView
    private lateinit var voiceKey: TextView
    private lateinit var navigationKey: TextView
    private lateinit var mediaKey: TextView
    private lateinit var keyStatus: TextView
    private lateinit var remote: ZeehoRemoteController
    private var keyFeedbackUntil = 0L
    private var current: ZeehoHomeState.UiState? = null
    private var afterPermission: (() -> Unit)? = null

    private val wifiPermission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        val next = afterPermission
        afterPermission = null
        if (grants.values.all { it }) next?.invoke()
        else AlertDialog.Builder(this)
            .setMessage("需要附近设备权限来查找或连接仪表。请到系统应用权限中允许后重试。")
            .setPositiveButton("知道了", null).show()
    }

    private val refresh = object : Runnable {
        override fun run() {
            val source = ZeehoStages.sourceSnapshot()
            val output = ZeehoStages.outputSnapshot()
            val ui = ZeehoHomeState.resolve(source, output, ZeehoStages.isSourceRunning(),
                ZeehoStages.isOutputRunning(), ZeehoStages.confirmedOutputSessionId(), ZeehoStages.sourceError)
            current = ui
            if (hasWindowFocus() && ZeehoStages.carLifeLaunchGate.consumeIfReady(output.phase, ui.sourceLive))
                handler.post { if (!isFinishing && hasWindowFocus()) openCarLife() }
            val sendingRealPicture = output.phase == ZeehoOutputController.Phase.SENDING &&
                output.framesSent > 0 && !output.diagnostic
            stage.text = when (ui.stage) {
                ZeehoHomeState.Stage.IDLE -> "● 就绪"
                ZeehoHomeState.Stage.WAITING -> "● 等待车联"
                ZeehoHomeState.Stage.SOURCE_READY -> "● 车联画面已就绪"
                ZeehoHomeState.Stage.CONNECTING -> "● 连接中"
                ZeehoHomeState.Stage.SENDING, ZeehoHomeState.Stage.CONFIRMED -> "● 运行中"
                ZeehoHomeState.Stage.ERROR -> "● 需要处理"
            }
            title.text = if (sendingRealPicture) "正在向仪表送画面" else ui.title
            detail.text = if (sendingRealPicture) "手机已收到真实画面，并持续发送到仪表" else ui.detail
            sourceStatus.text = when {
                ui.sourceLive -> "已收到画面"
                source.phase == SourceEvidence.Phase.STALE -> "画面暂时中断"
                ZeehoStages.isSourceRunning() -> "等待画面"
                else -> "未开始"
            }
            outputStatus.text = when (output.phase) {
                ZeehoOutputController.Phase.ERROR -> "需要处理"
                ZeehoOutputController.Phase.WAIT_WIFI -> "搜索与配对中"
                ZeehoOutputController.Phase.PXC_HANDSHAKE -> "正在握手"
                ZeehoOutputController.Phase.WAIT_VIDEO, ZeehoOutputController.Phase.WAIT_SOURCE -> "已连接 · 等待画面"
                ZeehoOutputController.Phase.RECONNECTING -> "恢复中"
                ZeehoOutputController.Phase.SENDING -> if (output.framesSent > 0) "正在送画" else "等待首帧"
                else -> if (ZeehoStages.isOutputRunning()) "连接中" else "未开始"
            }
            val keysReady = ZeehoStages.isSourceRunning() && CarLifeHijack.isActive
            listOf(voiceKey, navigationKey, mediaKey).forEach { key ->
                key.isEnabled = keysReady
                key.alpha = if (keysReady) 1f else 0.45f
            }
            if (SystemClock.elapsedRealtime() > keyFeedbackUntil) {
                keyStatus.visibility = if (keysReady) View.GONE else View.VISIBLE
                if (!keysReady) keyStatus.text = "车联连接后可使用语音、导航和媒体"
            }
            val profile = ZeehoStages.profile(this@ZeehoHomeActivity)
            val needsP2pSelection = profile.transport == ZeehoDashboardProfile.Transport.P2P &&
                profile.ssid == null && profile.p2pDeviceAddress == null
            val needsTransportSelection = profile.transport == ZeehoDashboardProfile.Transport.WIFI &&
                profile.ssid == null && ZeehoStages.selectedNetworkHandle == null
            primary.text = if (sendingRealPicture) "打开手机交互" else if ((ui.primaryAction == ZeehoHomeState.PrimaryAction.CONNECT_OUTPUT ||
                    ui.primaryAction == ZeehoHomeState.PrimaryAction.START_RIDE) && needsP2pSelection)
                "选择仪表并连接" else if (ui.primaryAction == ZeehoHomeState.PrimaryAction.CONNECT_OUTPUT && needsTransportSelection)
                "配置仪表 Wi-Fi" else if (ui.primaryAction == ZeehoHomeState.PrimaryAction.START_RIDE && needsTransportSelection)
                "配置仪表 Wi-Fi" else ui.primaryLabel
            val secondaryAction = ui.primaryAction == ZeehoHomeState.PrimaryAction.STOP_OUTPUT && !sendingRealPicture
            if (primary.tag != secondaryAction) {
                primary.tag = secondaryAction
                primary.background = ContextCompat.getDrawable(this@ZeehoHomeActivity,
                    if (secondaryAction) R.drawable.zeeho_secondary_button else R.drawable.zeeho_primary_button)
                primary.setTextColor(ContextCompat.getColor(this@ZeehoHomeActivity,
                    if (secondaryAction) R.color.zeeho_text else R.color.zeeho_accent_text))
            }
            end.visibility = if (ZeehoStages.isSourceRunning() || ZeehoStages.isOutputRunning())
                View.VISIBLE else View.GONE
            profileName.text = profile.name
            profileDetail.text = "${if (profile.transport == ZeehoDashboardProfile.Transport.P2P)
                (if (profile.ssid == null && profile.p2pDeviceAddress == null) "直连仪表未选择" else "WLAN 直连 · ${profile.ssid ?: "已记住设备"}")
                else (if (profile.ssid != null) "已记住仪表网络" else if (ZeehoStages.selectedNetworkHandle != null)
                    "本次已选仪表网络" else "仪表网络未设置")}"
            findViewById<TextView>(R.id.zeeho_home_preview_text).text =
                if (ui.sourceLive) "查看画面并操作车联" else "画面连接后可在手机操作"
            handler.postDelayed(this, 1_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ZeehoAppearance.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_zeeho_home)
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        window.statusBarColor = ContextCompat.getColor(this, R.color.zeeho_bg)
        window.navigationBarColor = ContextCompat.getColor(this, R.color.zeeho_bg)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (night) 0 else
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR

        stage = findViewById(R.id.zeeho_home_stage)
        title = findViewById(R.id.zeeho_home_title)
        detail = findViewById(R.id.zeeho_home_detail)
        primary = findViewById(R.id.zeeho_home_primary)
        end = findViewById(R.id.zeeho_home_end)
        profileName = findViewById(R.id.zeeho_home_profile_name)
        profileDetail = findViewById(R.id.zeeho_home_profile_detail)
        sourceStatus = findViewById(R.id.zeeho_home_source_status)
        outputStatus = findViewById(R.id.zeeho_home_output_status)
        voiceKey = findViewById(R.id.zeeho_home_voice)
        navigationKey = findViewById(R.id.zeeho_home_navigation)
        mediaKey = findViewById(R.id.zeeho_home_media)
        keyStatus = findViewById(R.id.zeeho_home_key_status)
        remote = ZeehoRemoteController { feedback ->
            keyStatus.text = feedback
            keyStatus.visibility = View.VISIBLE
            keyFeedbackUntil = SystemClock.elapsedRealtime() + 4_000
        }
        voiceKey.setOnClickListener { remote.triggerVoice() }
        navigationKey.setOnClickListener {
            remote.nativeKey("导航", CarLifeProtocol.HardKey.NAVI)
        }
        mediaKey.setOnClickListener {
            remote.nativeKey("媒体", CarLifeProtocol.HardKey.MEDIA)
        }

        primary.setOnClickListener {
            val output = ZeehoStages.outputSnapshot()
            if (output.phase == ZeehoOutputController.Phase.SENDING && output.framesSent > 0 && !output.diagnostic) {
                openPreview()
                return@setOnClickListener
            }
            when (current?.primaryAction) {
                ZeehoHomeState.PrimaryAction.OPEN_DIAGNOSTICS -> openDiagnostics()
                ZeehoHomeState.PrimaryAction.START_RIDE -> {
                    val profile = ZeehoStages.profile(this)
                    when (ZeehoStartDecision.forProfile(profile, ZeehoStages.selectedNetworkHandle != null)) {
                        ZeehoStartDecision.ADD_INSTRUMENT -> pickP2pAndConnect()
                        ZeehoStartDecision.CONFIGURE_WIFI -> openSettings()
                        ZeehoStartDecision.CONNECT -> withWifiPermission { service(ZeehoBridgeService.ACTION_START_RIDE) }
                    }
                }
                ZeehoHomeState.PrimaryAction.START_SOURCE -> openCarLife()
                ZeehoHomeState.PrimaryAction.OPEN_CARLIFE -> openCarLife()
                ZeehoHomeState.PrimaryAction.OPEN_P2P_SETTINGS -> ZeehoP2pSettings.open(this)
                ZeehoHomeState.PrimaryAction.CONNECT_OUTPUT -> {
                    val profile = ZeehoStages.profile(this)
                    when (ZeehoStartDecision.forProfile(profile, ZeehoStages.selectedNetworkHandle != null)) {
                        ZeehoStartDecision.ADD_INSTRUMENT -> pickP2pAndConnect()
                        ZeehoStartDecision.CONFIGURE_WIFI -> openSettings()
                        ZeehoStartDecision.CONNECT -> withWifiPermission { service(ZeehoBridgeService.ACTION_START_OUTPUT) }
                    }
                }
                ZeehoHomeState.PrimaryAction.STOP_OUTPUT -> service(ZeehoBridgeService.ACTION_STOP_OUTPUT)
                null -> Unit
            }
        }
        end.setOnClickListener { ZeehoSessionExit.confirm(this) }
        findViewById<View>(R.id.zeeho_home_settings).setOnClickListener { openSettings() }
        findViewById<View>(R.id.zeeho_home_profile).setOnClickListener {
            ZeehoMotion.open(this, Intent(this, ZeehoSettingsActivity::class.java)
                .putExtra(ZeehoSettingsActivity.EXTRA_OPEN_CONNECTION, true))
        }
        findViewById<View>(R.id.zeeho_home_process_card).setOnClickListener { openDiagnostics() }
        findViewById<View>(R.id.zeeho_home_preview_card).setOnClickListener { openPreview() }
    }

    override fun onResume() {
        super.onResume()
        ZeehoAppearance.apply(this)
        handler.post { if (!isFinishing) ZeehoCarLifeAutomation.resumeAfterSettings(this) }
        ZeehoStages.uiVisible = true
        ZeehoStages.logUiChange("首页", true)
        handler.removeCallbacks(refresh)
        handler.post(refresh)
        handleNfcAutoConnect()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleNfcAutoConnect()
    }

    private fun handleNfcAutoConnect() {
        if (!intent.getBooleanExtra(EXTRA_NFC_AUTO_CONNECT, false)) return
        intent.removeExtra(EXTRA_NFC_AUTO_CONNECT)
        val profile = ZeehoStages.profile(this)
        val exactIdentity = profile.transport == ZeehoDashboardProfile.Transport.P2P &&
            ZeehoNfcAutoPolicy.hasExactIdentity(profile.ssid, profile.p2pDeviceAddress)
        if (!ZeehoNfcAutoPolicy.mayStart(ZeehoNfcOpenPrefs.autoConnect(this), exactIdentity,
                ZeehoStages.isOutputRunning(), ZeehoStages.isSourceRunning())) {
            ZeehoStages.log("NFC", "自动连接候选已取消：设置、仪表身份或当前会话状态改变")
            return
        }
        ZeehoStages.log("NFC", "自动连接候选通过：开始搜索已保存的仪表地址；找到精确地址后才发起配对")
        withWifiPermission { service(ZeehoBridgeService.ACTION_START_RIDE_AUTO) }
    }

    override fun onPause() {
        handler.removeCallbacks(refresh)
        ZeehoStages.logUiChange("首页", false)
        ZeehoStages.uiVisible = false
        super.onPause()
    }

    override fun onDestroy() {
        remote.close()
        super.onDestroy()
    }

    private fun openSettings() { ZeehoMotion.open(this, Intent(this, ZeehoSettingsActivity::class.java)) }
    private fun pickP2pAndConnect() {
        ZeehoMotion.open(this, Intent(this, ZeehoDevicePickerActivity::class.java)
            .putExtra(ZeehoDevicePickerActivity.EXTRA_START_RIDE, true))
    }
    private fun openDiagnostics() { ZeehoMotion.open(this, Intent(this, ZeehoDiagnosticsActivity::class.java)) }
    private fun openPreview() { ZeehoMotion.open(this, Intent(this, ZeehoPreviewActivity::class.java)) }

    private fun service(action: String) {
        val intent = Intent(this, ZeehoBridgeService::class.java).setAction(action)
        if (action == ZeehoBridgeService.ACTION_START_OUTPUT || action == ZeehoBridgeService.ACTION_START_RIDE ||
            action == ZeehoBridgeService.ACTION_START_RIDE_AUTO)
            ZeehoStages.selectedNetworkHandle?.let {
            intent.putExtra(ZeehoBridgeService.EXTRA_NETWORK_HANDLE, it)
        }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun openCarLife() {
        if (!ZeehoCarLifeLauncher.open(this))
            AlertDialog.Builder(this).setMessage(ZeehoCarLifeLauncher.failureMessage(this))
            .setPositiveButton("知道了", null).show()
    }

    private fun withWifiPermission(next: () -> Unit) {
        val required = if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.NEARBY_WIFI_DEVICES)
            else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing = required.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) next() else { afterPermission = next; wifiPermission.launch(missing.toTypedArray()) }
    }

    companion object { const val EXTRA_NFC_AUTO_CONNECT = "nfc_auto_connect" }
}
