package io.github.shaonialife.carptocar.zeeho

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.net.wifi.p2p.WifiP2pDevice
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import io.github.shaonialife.carptocar.R

/** First pairing is a focused page; Android still owns the system pairing prompt. */
class ZeehoDevicePickerActivity : AppCompatActivity() {
    private lateinit var status: TextView
    private lateinit var devices: LinearLayout
    private lateinit var scan: TextView
    private var discovery: AutoCloseable? = null
    private var scanGeneration = 0
    private var permissionDeniedOnce = false
    private val permission = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        if (grants.values.all { it }) search() else {
            permissionDeniedOnce = true
            status.text = "需要附近设备权限才能搜索仪表。请允许后重新搜索。"
            scan.text = if (permissionName().let { !shouldShowRequestPermissionRationale(it) })
                "打开应用权限设置" else "授权并搜索"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ZeehoAppearance.apply(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_zeeho_device_picker)
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        window.statusBarColor = ContextCompat.getColor(this, R.color.zeeho_bg)
        window.navigationBarColor = ContextCompat.getColor(this, R.color.zeeho_bg)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = if (night) 0 else
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        status = findViewById(R.id.zeeho_picker_status)
        devices = findViewById(R.id.zeeho_picker_devices)
        scan = findViewById(R.id.zeeho_picker_scan)
        findViewById<View>(R.id.zeeho_picker_back).setOnClickListener { ZeehoMotion.close(this) }
        scan.setOnClickListener { requestPermissionAndSearch() }
        requestPermissionAndSearch()
    }

    override fun onDestroy() {
        scanGeneration++
        discovery?.close()
        discovery = null
        super.onDestroy()
    }

    private fun requestPermissionAndSearch() {
        val required = permissionName()
        if (ContextCompat.checkSelfPermission(this, required) == PackageManager.PERMISSION_GRANTED) search()
        else if (permissionDeniedOnce && !shouldShowRequestPermissionRationale(required))
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.parse("package:$packageName")))
        else permission.launch(arrayOf(required))
    }

    private fun permissionName() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.NEARBY_WIFI_DEVICES
        else Manifest.permission.ACCESS_FINE_LOCATION

    private fun search() {
        discovery?.close()
        val generation = ++scanGeneration
        devices.removeAllViews()
        status.text = "正在搜索…请保持仪表投屏页面打开"
        scan.text = "重新搜索"
        discovery = ZeehoP2pLink.discover(this) { found, failure ->
            if (generation != scanGeneration || isFinishing || isDestroyed) return@discover
            if (failure != null) status.text = failure
            else if (found.isEmpty()) status.text = if (Build.VERSION.SDK_INT < 33)
                "没有发现仪表。请检查仪表投屏、手机 WLAN 和定位开关，再重新搜索。"
                else "没有发现仪表。请检查仪表投屏和手机 WLAN，再重新搜索。"
            else {
                status.text = "找到 ${found.size} 台设备。请选择你的仪表："
                found.forEach(::addPeer)
            }
        }
    }

    private fun addPeer(peer: WifiP2pDevice) {
        val name = peer.deviceName.ifBlank { "未命名直连设备" }
        val suffix = peer.deviceAddress.takeLast(8).uppercase()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = dp(68)
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            val ripple = TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true))
                foreground = ContextCompat.getDrawable(this@ZeehoDevicePickerActivity, ripple.resourceId)
            contentDescription = "选择 $name，设备尾号 $suffix"
            setOnClickListener { select(peer) }
        }
        row.addView(TextView(this).apply {
            text = name
            textSize = 16f
            setTextColor(ContextCompat.getColor(this@ZeehoDevicePickerActivity, R.color.zeeho_text))
        })
        row.addView(TextView(this).apply {
            text = "设备尾号 $suffix  ·  点此选择"
            textSize = 12f
            setTextColor(ContextCompat.getColor(this@ZeehoDevicePickerActivity, R.color.zeeho_muted))
        })
        devices.addView(row, LinearLayout.LayoutParams(-1, -2))
        devices.addView(View(this).apply {
            setBackgroundColor(ContextCompat.getColor(this@ZeehoDevicePickerActivity, R.color.zeeho_border))
        }, LinearLayout.LayoutParams(-1, dp(1)))
    }

    private fun select(peer: WifiP2pDevice) {
        val old = ZeehoStages.profile(this)
        val next = ZeehoDashboardProfile(old.name, peer.deviceName, old.bssid, old.targetIp,
            old.security, old.width, old.height, old.autoSize, old.kind,
            ZeehoDashboardProfile.Transport.P2P, peer.deviceAddress)
        if (!next.valid()) {
            status.text = "该设备名称或地址无效，请重新搜索后选择"
            return
        }
        if (old.kind == ZeehoDashboardProfile.Kind.CUSTOM) ZeehoStages.saveCustomProfile(this, next)
        else ZeehoStages.saveProfile(this, next)
        ZeehoStages.selectedNetworkHandle = null
        if (intent.getBooleanExtra(EXTRA_START_RIDE, false))
            ContextCompat.startForegroundService(this,
                Intent(this, ZeehoBridgeService::class.java).setAction(ZeehoBridgeService.ACTION_START_RIDE))
        ZeehoMotion.close(this)
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density + 0.5f).toInt()

    companion object { const val EXTRA_START_RIDE = "start_ride_after_selection" }
}
