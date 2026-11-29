package io.github.shaonialife.carptocar.zeeho

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.ScrollView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import io.github.shaonialife.carptocar.R

/** Profiles and network configuration; credentials still use the existing Android Keystore store. */
class ZeehoSettingsActivity : AppCompatActivity() {
    private enum class Page(val title: String) {
        HOME("设备与设置"), CONNECTION("仪表与连接"), DEVICE("当前仪表"),
        ROUTE("连接方式"), CARLIFE("手机车联操作"), SOUND("声音输出"),
        DISPLAY("显示与预览"), AUTOMATION("自动打开"), ADVANCED("帮助与高级设置")
    }
    private lateinit var ui: ZeehoSubpageUi
    private var page = Page.HOME
    private var expandedChoice: String? = null
    private var afterPermission: (() -> Unit)? = null
    private var waitingForNfcOverlay = false
    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        val next = afterPermission; afterPermission = null
        if (result.values.all { it }) next?.invoke() else message("授权后才能查看当前仪表网络；也可先在系统 Wi-Fi 面板连接。")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ZeehoAppearance.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_zeeho_subpage)
        ui = ZeehoSubpageUi(this)
        page = savedInstanceState?.getString("settings_page")?.let { saved ->
            Page.entries.firstOrNull { it.name == saved }
        } ?: if (intent.getBooleanExtra(EXTRA_OPEN_CONNECTION, false)) Page.CONNECTION else Page.HOME
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (page == Page.HOME) finish() else returnParent()
            }
        })
        render()
        if (intent.getBooleanExtra(EXTRA_PICK_P2P_AND_CONNECT, false))
            chooseP2pPeer(startAfterSelection = true)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("settings_page", page.name)
        super.onSaveInstanceState(outState)
    }

    private fun render() {
        val scroll = findViewById<ScrollView>(R.id.zeeho_subpage_scroll)
        val previousScrollY = scroll.scrollY
        ui.content.removeAllViews()
        val profile = ZeehoStages.profile(this)
        ui.header(page.title, if (page == Page.HOME) "连接、声音与画面集中管理" else "连接设置可随时返回修改") {
            if (page == Page.HOME) finish() else returnParent()
        }
        if (page == Page.HOME) {
            val connectionOverview = ui.section("连接")
            ui.row(connectionOverview, "当前仪表", profile.name) { openPage(Page.CONNECTION) }
            ui.row(connectionOverview, "连接方式", if (profile.transport == ZeehoDashboardProfile.Transport.P2P)
                "WLAN 直连" else "普通 Wi-Fi") { openPage(Page.CONNECTION) }
            ui.row(connectionOverview, "手机车联操作", carLifeModeLabel()) { openPage(Page.CONNECTION) }
            val mediaOverview = ui.section("声音与画面")
            ui.row(mediaOverview, "声音输出", if (ZeehoStages.audioEnabled(this)) "播放车联声音" else "已关闭") {
                openPage(Page.SOUND)
            }
            ui.row(mediaOverview, "显示与预览", "画面尺寸、常亮与外观") { openPage(Page.DISPLAY) }
            val moreOverview = ui.section("自动打开与帮助")
            ui.row(moreOverview, "NFC 感应打开", if (ZeehoNfcOpenPrefs.enabled(this))
                "试用功能 · 已开启" else "试用功能 · 默认关闭") { openPage(Page.AUTOMATION) }
            ui.row(moreOverview, "连接记录与帮助", "查看本次连接、导出报告") { openPage(Page.ADVANCED) }
            scroll.post { scroll.scrollTo(0, previousScrollY) }
            return
        }
        if (page == Page.CONNECTION) {
            val overview = ui.section("连接")
            ui.row(overview, "当前仪表", profile.name) { openPage(Page.DEVICE) }
            ui.row(overview, "连接方式", if (profile.transport == ZeehoDashboardProfile.Transport.P2P)
                "WLAN 直连" else "普通 Wi-Fi") { openPage(Page.ROUTE) }
            ui.row(overview, "手机车联操作", carLifeModeLabel()) { openPage(Page.CARLIFE) }
            ui.note("切换仪表或连接方式时，当前仪表会话需要先结束。")
        }
        if (page == Page.DEVICE) {
        val connection = ui.section("已记住的仪表")
        ui.row(connection, "当前仪表", "${profile.name} · 可切换或保存自定义配置") { chooseProfile() }
        if (expandedChoice == "profile") ZeehoDashboardPresets.LABELS.forEachIndexed { index, label ->
            ui.row(connection, if (profile.kind.ordinal == index) "✓  $label" else label) { applyProfile(index) }
        }
        if (profile.transport == ZeehoDashboardProfile.Transport.P2P) {
            ui.row(connection, "直连仪表", profile.ssid ?: if (profile.p2pDeviceAddress != null)
                "已记住设备地址 · 点击重新选择" else "未选择设备 · 点击扫描附近设备") {
                chooseP2pPeer()
            }
        } else {
            ui.row(connection, "仪表 Wi-Fi", profile.ssid ?: "未记住网络，请连接后选择") {
                withWifiPermission { chooseNetwork() }
            }
            if (expandedChoice == "wifi_networks") {
                val networks = ZeehoNetworkSelector(this).visible()
                if (networks.isEmpty()) ui.row(connection, "尚未发现可用的 Wi-Fi 网络",
                    "先打开仪表热点并在系统面板连接，或在下方手动填写") { openWifiPanel() }
                else networks.forEach { visible ->
                    val candidate = visible.candidate
                    val title = candidate.ssid ?: "当前 Wi-Fi（系统隐藏名称）"
                    ui.row(connection, if (ZeehoStages.selectedNetworkHandle == candidate.id)
                        "✓  $title" else title, "本机地址 ${candidate.localIpv4} · 点此选择") {
                        selectNetwork(candidate)
                    }
                }
                ui.row(connection, "手动填写网络信息", "适用于系统未显示仪表 Wi-Fi 时") { editProfile(profile) }
            }
            ui.row(connection, "打开系统 Wi-Fi 面板", "系统需要时，请确认连接到仪表网络") { openWifiPanel() }
        }
        }
        if (page == Page.CARLIFE) {
        val connection = ui.section("车联操作方式")
        val brand = ZeehoCarLifeSourcePrefs.brand(this)
        val target = ZeehoCarLifeSourcePrefs.target(this)
        ui.row(connection, "手机机型", if (brand == ZeehoCarLifeSourcePrefs.Brand.AUTO)
            "自动识别 · ${target?.label ?: "未找到车联"}" else brand.label) {
            expandedChoice = if (expandedChoice == "carlife_brand") null else "carlife_brand"
            render()
        }
        if (expandedChoice == "carlife_brand") {
            ZeehoCarLifeSourcePrefs.Brand.entries.forEach { option ->
                ui.row(connection, if (option == brand) "✓  ${option.label}" else option.label,
                    when (option) {
                        ZeehoCarLifeSourcePrefs.Brand.AUTO -> "按本机已安装的车联应用识别"
                        ZeehoCarLifeSourcePrefs.Brand.MANUAL -> "只启动接收，自己在车联中发起无线连接"
                        ZeehoCarLifeSourcePrefs.Brand.HONOR -> "唤起荣耀车联并通过无障碍完成连接"
                        else -> "直接唤起该品牌车联；需要本机安装对应应用"
                    }) {
                    ZeehoCarLifeSourcePrefs.setBrand(this, option)
                    ZeehoCarLifeAutomation.cancel()
                    ZeehoStages.log("源端", "手机车联机型改为${option.label}")
                    expandedChoice = null
                    render()
                }
            }
        }
        if (target == ZeehoCarLifeLaunchTarget.HONOR) {
            ui.switchRow(connection, "手动操作手机车联",
                "开启后无需无障碍；每次在手机车联中手动开始无线连接，返回骑行屏后自动续接",
                ZeehoCarLifeSourcePrefs.honorManual(this)) { manual ->
                ZeehoCarLifeSourcePrefs.setHonorManual(this, manual)
                if (manual) ZeehoCarLifeAutomation.cancel()
                ZeehoStages.log("车联自动操作", if (manual) "改为手动操作手机车联" else "改为自动操作手机车联")
                render()
            }
            ui.note("荣耀 WIN 自动连接依赖已开启的无障碍服务。收到真实视频帧后才算画面就绪。")
        } else if (brand != ZeehoCarLifeSourcePrefs.Brand.MANUAL) {
            ui.note("所选机型直接唤起厂商车联，不使用骑行屏无障碍。返回骑行屏查看是否收到真实画面。")
        } else {
            ui.note("手动模式不打开其他应用；骑行屏持续等待你从手机车联中发起无线连接。")
        }
        }
        if (page == Page.ROUTE) {
        val connection = ui.section("仪表网络")
        ui.row(connection, "连接方式", if (profile.transport == ZeehoDashboardProfile.Transport.P2P)
            "WLAN 直连 · 由系统配对，无需填写热点密码" else "普通 Wi-Fi · 连接仪表热点") {
            chooseTransport()
        }
        if (expandedChoice == "transport") {
            ui.row(connection, if (profile.transport == ZeehoDashboardProfile.Transport.P2P)
                "✓  WLAN 直连（推荐）" else "WLAN 直连（推荐）", "App 搜索设备，系统配对") {
                applyTransport(profile, ZeehoDashboardProfile.Transport.P2P)
            }
            ui.row(connection, if (profile.transport == ZeehoDashboardProfile.Transport.WIFI)
                "✓  普通 Wi-Fi" else "普通 Wi-Fi", "适用于提供热点的仪表") {
                applyTransport(profile, ZeehoDashboardProfile.Transport.WIFI)
            }
        }
        ui.note("WLAN 直连由 Android 管理配对；如果系统拒绝，首页会提供系统 WLAN 直连入口。")
        }
        if (page == Page.AUTOMATION) {
        val automatic = ui.section("NFC 感应打开 · 试用")
        ui.switchRow(automatic, "感应时打开骑行屏",
            "NFC 不能识别具体卡片；其他卡也可能打开 App。",
            ZeehoNfcOpenPrefs.enabled(this)) { enabled ->
            if (enabled) enableNfcOpen() else {
                ZeehoNfcOpenPrefs.setEnabled(this, false)
                ZeehoNfcOpenPrefs.setAutoConnect(this, false)
                startService(Intent(this, ZeehoNfcOpenService::class.java)
                    .setAction(ZeehoNfcOpenService.ACTION_STOP))
                render()
            }
        }
        ui.switchRow(automatic, "刷 NFC 后自动连接仪表",
            "只在发现已记住的极核直连地址时连接；其他卡仍可能触发。默认关闭。",
            ZeehoNfcOpenPrefs.autoConnect(this)) { enabled ->
            if (!enabled) {
                ZeehoNfcOpenPrefs.setAutoConnect(this, false)
                render()
            } else {
                val saved = ZeehoStages.profile(this)
                if (!ZeehoNfcOpenPrefs.enabled(this) || saved.transport != ZeehoDashboardProfile.Transport.P2P ||
                    !ZeehoNfcAutoPolicy.hasExactIdentity(saved.ssid, saved.p2pDeviceAddress)) {
                    message("请先开启 NFC 感应，并在仪表设置中记住极核 WLAN 直连设备")
                    render()
                } else AlertDialog.Builder(this)
                    .setTitle("开启刷卡后自动连接？")
                    .setMessage("NFC 场强无法识别是哪张卡。只有已记住的极核仪表同时被发现时才会尝试连接；若刷其他卡时仪表也在附近，仍可能触发。首次请在车旁保持屏幕亮着测试。")
                    .setNegativeButton("取消") { _, _ -> render() }
                    .setPositiveButton("开启") { _, _ ->
                        ZeehoNfcOpenPrefs.setAutoConnect(this, true)
                        render()
                    }.show()
            }
        }
        }
        if (page == Page.SOUND) {
            val sound = ui.section("车联声音")
            ui.switchRow(sound, "播放车联声音", "音乐与导航播报跟随手机当前输出设备",
                ZeehoStages.audioEnabled(this)) { enabled ->
                ZeehoStages.setAudioEnabled(this, enabled)
                render()
            }
            val audio = ZeehoStages.audioStatus()
            ui.row(sound, "媒体输出", audio?.media?.route ?: "连接后显示实际设备")
            ui.row(sound, "导航播报", audio?.navigation?.route ?: "连接后显示实际设备")
            ui.row(sound, "打开系统声音设置", "切换手机扬声器或蓝牙输出") {
                startActivity(Intent(Settings.ACTION_SOUND_SETTINGS))
            }
            ui.note("语音输入路径需要在目标手机上实测；仪表扬声器未验证，暂不作为输出选项。")
        }
        if (page == Page.DISPLAY) {
        val display = ui.section("显示")
        ui.row(display, "输出尺寸", if (profile.autoSize) "自动 · 优先采用仪表请求的尺寸"
            else "${profile.width} × ${profile.height} · 自定义") { editProfile(profile) }
        ui.row(display, "日夜外观", ZeehoAppearance.selected(this).label) { chooseAppearance() }
        if (expandedChoice == "appearance") ZeehoAppearance.Mode.entries.forEach { mode ->
            ui.row(display, if (mode == ZeehoAppearance.selected(this)) "✓  ${mode.label}" else mode.label) {
                ZeehoAppearance.save(this, mode)
                expandedChoice = null
                ZeehoAppearance.apply(this)
                render()
            }
        }
        val preview = ui.section("手机预览")
        val previewPrefs = getSharedPreferences("zeeho_preview", MODE_PRIVATE)
        ui.switchRow(preview, "自动收起控制栏", "15 秒无操作后收起，不影响仪表送画",
            previewPrefs.getBoolean("auto_hide", true)) {
            previewPrefs.edit().putBoolean("auto_hide", it).apply()
        }
        ui.switchRow(preview, "预览保持常亮", "仅在全屏预览时生效", previewPrefs.getBoolean("keep_awake", false)) {
            previewPrefs.edit().putBoolean("keep_awake", it).apply()
        }
        }
        if (page == Page.ADVANCED) {
        val advanced = ui.section("更多")
        ui.row(advanced, "本次连接过程", "查看连接阶段、处理建议与诊断报告") {
            ZeehoMotion.open(this, Intent(this, ZeehoDiagnosticsActivity::class.java))
        }
        ui.row(advanced, "编辑仪表连接参数", if (profile.transport == ZeehoDashboardProfile.Transport.P2P)
            "直连设备、画面尺寸" else "IP、加密方式、密码、自定义尺寸") { editProfile(profile) }
        ui.note(if (profile.transport == ZeehoDashboardProfile.Transport.P2P)
            "直连设备保存在本机。连接时系统可能要求确认；无需输入普通 Wi-Fi 密码。"
            else "配置保存在本机。Wi-Fi 密码仅在你勾选记住时写入系统密钥保护的存储。")
        }
        scroll.post { scroll.scrollTo(0, previousScrollY) }
    }

    private fun carLifeModeLabel(): String {
        val brand = ZeehoCarLifeSourcePrefs.brand(this)
        val target = ZeehoCarLifeSourcePrefs.target(this)
        val label = if (brand == ZeehoCarLifeSourcePrefs.Brand.AUTO) "自动识别" else brand.label
        return when {
            target == ZeehoCarLifeLaunchTarget.MANUAL -> "手动连接"
            target == ZeehoCarLifeLaunchTarget.HONOR && ZeehoCarLifeSourcePrefs.honorManual(this) -> "$label · 手动操作"
            target == ZeehoCarLifeLaunchTarget.HONOR -> "$label · 无障碍连接"
            target == null -> "$label · 未找到车联"
            else -> "$label · 直接唤起"
        }
    }

    private fun openPage(next: Page) {
        page = next
        expandedChoice = if (next == Page.ROUTE) "transport" else null
        render()
        findViewById<ScrollView>(R.id.zeeho_subpage_scroll).post {
            findViewById<ScrollView>(R.id.zeeho_subpage_scroll).scrollTo(0, 0)
        }
    }

    private fun returnParent() {
        page = if (page == Page.DEVICE || page == Page.ROUTE || page == Page.CARLIFE)
            Page.CONNECTION else Page.HOME
        expandedChoice = null
        render()
        findViewById<ScrollView>(R.id.zeeho_subpage_scroll).post {
            findViewById<ScrollView>(R.id.zeeho_subpage_scroll).scrollTo(0, 0)
        }
    }

    private fun chooseTransport() {
        expandedChoice = if (expandedChoice == "transport") null else "transport"
        render()
    }

    private fun applyTransport(current: ZeehoDashboardProfile, mode: ZeehoDashboardProfile.Transport) {
        if (ZeehoStages.isOutputRunning()) { message("请先断开仪表输出，再切换连接方式"); return }
        if (mode == current.transport) { expandedChoice = null; render(); return }
        val memory = getSharedPreferences("zeeho_transport_memory", MODE_PRIVATE)
        val previousKey = if (current.transport == ZeehoDashboardProfile.Transport.P2P)
            "p2p_${current.kind.name}" else "wifi_${current.kind.name}"
        memory.edit().putString(previousKey, current.ssid).apply()
        val selectedName = memory.getString("${mode.name.lowercase()}_${current.kind.name}", null)
        val next = ZeehoDashboardProfile(current.name, selectedName,
            current.bssid, current.targetIp, current.security, current.width, current.height,
            current.autoSize, current.kind, mode, current.p2pDeviceAddress)
        saveProfile(next)
        expandedChoice = null
        render()
        if (mode == ZeehoDashboardProfile.Transport.P2P && next.p2pDeviceAddress == null)
            chooseP2pPeer()
    }

    private fun chooseP2pPeer(startAfterSelection: Boolean = false) {
        if (ZeehoStages.isOutputRunning()) { message("请先断开仪表输出，再更换直连设备"); return }
        ZeehoMotion.open(this, Intent(this, ZeehoDevicePickerActivity::class.java)
            .putExtra(ZeehoDevicePickerActivity.EXTRA_START_RIDE, startAfterSelection))
    }

    private fun saveProfile(value: ZeehoDashboardProfile) {
        if (value.kind == ZeehoDashboardProfile.Kind.CUSTOM) ZeehoStages.saveCustomProfile(this, value)
        else ZeehoStages.saveProfile(this, value)
        getSharedPreferences("zeeho_transport_memory", MODE_PRIVATE).edit()
            .putString("${value.transport.name.lowercase()}_${value.kind.name}", value.ssid).apply()
        ZeehoStages.selectedNetworkHandle = null
    }

    private fun chooseAppearance() {
        expandedChoice = if (expandedChoice == "appearance") null else "appearance"
        render()
    }

    private fun chooseProfile() {
        expandedChoice = if (expandedChoice == "profile") null else "profile"
        render()
    }

    private fun applyProfile(index: Int) {
        if (ZeehoStages.isOutputRunning()) { message("请先断开仪表输出，再切换配置"); return }
        val current = ZeehoStages.profile(this)
        if (current.kind == ZeehoDashboardProfile.Kind.CUSTOM) ZeehoStages.saveCustomProfile(this, current)
        val saved = when (index) {
            0 -> ZeehoStages.savedPreset(this, ZeehoDashboardProfile.Kind.AE5I_PRO)
            1 -> ZeehoStages.savedPreset(this, ZeehoDashboardProfile.Kind.AE4_MAX2_PLUS)
            else -> ZeehoStages.customProfile(this)
        }
        val chosen = ZeehoDashboardPresets.choose(index, current, saved)
        ZeehoStages.saveProfile(this, chosen)
        ZeehoStages.selectedNetworkHandle = null
        expandedChoice = null
        render()
        if (chosen.ssid == null) {
            if (chosen.transport == ZeehoDashboardProfile.Transport.P2P)
                chooseP2pPeer()
            else editProfile(chosen)
        }
    }

    private fun editProfile(current: ZeehoDashboardProfile) {
        if (ZeehoStages.isOutputRunning()) { message("请先断开仪表输出，再编辑配置"); return }
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(ui.dp(18), 0, ui.dp(18), 0) }
        val name = ui.field(column, "配置名称", current.name)
        val direct = current.transport == ZeehoDashboardProfile.Transport.P2P
        val ssid = ui.field(column, if (direct) "直连设备名称" else "仪表 Wi-Fi 名称 SSID", current.ssid ?: "",
            if (direct) "建议通过上方的「直连仪表」扫描选择" else "可先在系统面板连接后选择")
        val ip = if (direct) null else ui.field(column, "仪表 IP", current.targetIp)
        val security = if (direct) null else Spinner(this).apply {
            column.addView(ui.label("Wi-Fi 加密方式", 12))
            adapter = ArrayAdapter(this@ZeehoSettingsActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("开放网络", "WPA2", "WPA3"))
            setSelection(current.security.ordinal); column.addView(this)
        }
        val password = if (direct) null else ui.field(column, "新 Wi-Fi 密码（留空不更改）", "").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val remember = if (direct) null else CheckBox(this).apply { text = "加密记住新密码"; column.addView(this) }
        val auto = CheckBox(this).apply { text = "自动采用仪表请求的画面尺寸"; isChecked = current.autoSize; column.addView(this) }
        val sizeGroup = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = if (auto.isChecked) android.view.View.GONE else android.view.View.VISIBLE
            column.addView(this)
        }
        val width = ui.field(sizeGroup, "画面宽度", current.width.toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        val height = ui.field(sizeGroup, "画面高度", current.height.toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        auto.setOnCheckedChangeListener { _, checked ->
            sizeGroup.visibility = if (checked) android.view.View.GONE else android.view.View.VISIBLE
        }
        val advanced = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = android.view.View.GONE; column.addView(this) }
        val bssid = if (direct) null else ui.field(advanced, "BSSID（可留空）", current.bssid ?: "")
        val p2pAddress = if (direct) ui.field(advanced, "直连设备地址（扫描后自动填写）",
            current.p2pDeviceAddress ?: "") else null
        val erase = if (direct) null else CheckBox(this).apply { text = "删除已记住的密码"; advanced.addView(this) }
        column.addView(ui.label("高级网络参数  ›", 14).apply {
            minHeight = ui.dp(48); gravity = android.view.Gravity.CENTER_VERTICAL
            setOnClickListener { advanced.visibility = if (advanced.visibility == android.view.View.GONE) android.view.View.VISIBLE else android.view.View.GONE }
        })
        val scroll = android.widget.ScrollView(this).apply { addView(column) }
        val dialog = AlertDialog.Builder(this).setTitle("编辑连接参数").setView(scroll)
            .setPositiveButton("保存", null).setNegativeButton("取消", null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val next = ZeehoDashboardProfile(name.text.toString(), ssid.text.toString(), bssid?.text?.toString(),
                    ip?.text?.toString() ?: current.targetIp,
                    security?.let { ZeehoDashboardProfile.Security.entries[it.selectedItemPosition] } ?: current.security,
                    width.text.toString().toIntOrNull() ?: 0, height.text.toString().toIntOrNull() ?: 0,
                    auto.isChecked, current.kind, current.transport,
                    p2pAddress?.text?.toString() ?: current.p2pDeviceAddress)
                if (!next.valid()) { message("请检查名称、网络、IP 和偶数画面尺寸（最大 1920×1080）"); return@setOnClickListener }
                if (remember?.isChecked == true && !password?.text.isNullOrEmpty() && next.ssid == null) {
                    message("请先填写仪表 Wi-Fi 名称，再保存密码"); return@setOnClickListener
                }
                saveProfile(next)
                if (erase?.isChecked == true) ZeehoStages.saveCredential(this, null)
                else if (remember?.isChecked == true && !password?.text.isNullOrEmpty())
                    ZeehoStages.saveCredential(this, password!!.text.toString())
                dialog.dismiss(); render()
            }
        }
        dialog.show()
    }

    private fun chooseNetwork() {
        expandedChoice = if (expandedChoice == "wifi_networks") null else "wifi_networks"
        render()
    }

    private fun selectNetwork(candidate: ZeehoDashboardProfile.Candidate) {
        ZeehoStages.selectedNetworkHandle = candidate.id
        if (candidate.ssid != null) {
            val old = ZeehoStages.profile(this)
            val next = ZeehoDashboardProfile(old.name, candidate.ssid,
                old.bssid?.takeIf { old.ssid == candidate.ssid }, old.targetIp, old.security,
                old.width, old.height, old.autoSize, old.kind,
                ZeehoDashboardProfile.Transport.WIFI, null)
            if (next.kind == ZeehoDashboardProfile.Kind.CUSTOM) ZeehoStages.saveCustomProfile(this, next)
            else ZeehoStages.saveProfile(this, next)
        }
        expandedChoice = null
        message("已选中仪表网络，返回首页即可连接")
        render()
    }

    private fun withWifiPermission(next: () -> Unit) {
        val required = if (Build.VERSION.SDK_INT >= 33) listOf(Manifest.permission.NEARBY_WIFI_DEVICES)
            else listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        val missing = required.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isEmpty()) next() else { afterPermission = next; permission.launch(missing.toTypedArray()) }
    }
    private fun openWifiPanel() {
        runCatching { startActivity(Intent(Settings.Panel.ACTION_WIFI)) }
            .onFailure { message("无法打开系统 Wi-Fi 面板：${it.message}") }
    }
    private fun message(value: String) { Toast.makeText(this, value, Toast.LENGTH_LONG).show() }
    private fun enableNfcOpen() {
        if (Build.VERSION.SDK_INT < 36) {
            message("此功能需要 Android 16 的 NFC 场强回调")
            render()
            return
        }
        if (NfcAdapter.getDefaultAdapter(this)?.isEnabled != true) {
            message("请先打开手机 NFC")
            render()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            AlertDialog.Builder(this)
                .setTitle("允许刷卡后自动打开")
                .setMessage("目前只能检测 NFC 读卡器，不能确认刷的是极核电动车；比亚迪等其他读卡器也可能触发。Android 还要求授予“显示在其他应用上层”，并显示一条常驻通知。")
                .setNegativeButton("暂不开启") { _, _ -> render() }
                .setPositiveButton("去授权") { _, _ ->
                    waitingForNfcOverlay = true
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")))
                }
                .show()
            return
        }
        ZeehoNfcOpenPrefs.setEnabled(this, true)
        runCatching { ZeehoNfcOpenService.start(this) }
            .onFailure {
                ZeehoNfcOpenPrefs.setEnabled(this, false)
                message("NFC 监听未能启动：${it.message}")
            }
        render()
    }
    override fun onResume() { super.onResume(); ZeehoAppearance.apply(this); ZeehoStages.uiVisible = true;
        if (waitingForNfcOverlay) {
            waitingForNfcOverlay = false
            if (Settings.canDrawOverlays(this)) enableNfcOpen()
            else message("未获得后台打开权限，NFC 自动打开未开启")
        }
        ZeehoStages.logUiChange("设置页", true); render() }
    override fun onPause() { ZeehoStages.logUiChange("设置页", false); ZeehoStages.uiVisible = false; super.onPause() }

    companion object {
        const val EXTRA_PICK_P2P_AND_CONNECT = "pick_p2p_and_connect"
        const val EXTRA_OPEN_CONNECTION = "open_connection_settings"
    }
}
