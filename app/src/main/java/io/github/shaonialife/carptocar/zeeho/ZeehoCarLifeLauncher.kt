package io.github.shaonialife.carptocar.zeeho

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

/** Opens the OEM phone-side CarLife host; the vehicle SDK does not expose a phone launch API. */
internal object ZeehoCarLifeLauncher {
    fun open(activity: Activity): Boolean = launch(activity)

    private fun launch(activity: Activity, manual: Boolean = false): Boolean {
        val target = ZeehoCarLifeSourcePrefs.target(activity)
        if (target == null) {
            ZeehoStages.log("源端", "未识别可唤起的手机车联应用；可在设置中手动选择机型")
            return false
        }
        if (target == ZeehoCarLifeLaunchTarget.MANUAL) {
            ZeehoCarLifeAutomation.cancel()
            return runCatching {
                startSource(activity)
                ZeehoStages.log("源端", "手动模式：接收通道已启动；请从手机车联中选择无线连接")
                true
            }.getOrElse {
                ZeehoStages.log("源端", "手动模式启动接收通道失败：${it.javaClass.simpleName}")
                false
            }
        }
        if (!ZeehoCarLifeSourcePrefs.available(activity)) {
            ZeehoStages.log("源端", "所选${target.label}未安装或已禁用（${target.hostPackage}）")
            return false
        }
        val direct = ZeehoCarLifeSourcePrefs.directEntry(target)
        val intent = candidates(activity, target, direct).firstOrNull { canLaunch(activity, it) }
        if (intent == null) {
            ZeehoStages.log("源端", "${target.label}没有可由第三方启动的车联入口；可能是版本差异或系统权限限制")
            return false
        }
        try {
            if (direct) {
                ZeehoCarLifeAutomation.cancel()
                ZeehoStages.log("源端", "${target.label}：直接打开厂商页面，等待 CarLife 真实视频帧")
            } else if (manual || ZeehoCarLifeSourcePrefs.honorManual(activity)) {
                ZeehoCarLifeAutomation.cancel()
                ZeehoStages.log("车联自动操作", "手动连接模式；不执行${target.label}页面自动操作")
            } else {
                if (!ZeehoCarLifeAutomation.ensureEnabled(activity) {
                        ZeehoCarLifeSourcePrefs.setHonorManual(activity, true)
                        if (!activity.isFinishing && !activity.isDestroyed && !launch(activity, manual = true))
                            AlertDialog.Builder(activity).setMessage(failureMessage(activity))
                                .setPositiveButton("知道了", null).show()
                    }) return true
                ZeehoCarLifeAutomation.arm()
                ZeehoStages.log("车联自动操作", "用户发起连接，已启动 90 秒${target.label}自动操作窗口")
            }
            startSource(activity)
            activity.startActivity(intent)
            ZeehoStages.log("源端", "已打开${target.label}（${intent.component ?: target.hostPackage}）${if (direct) "（直接唤起）" else if (manual || ZeehoCarLifeSourcePrefs.honorManual(activity)) "（手动连接）" else "（无障碍连接）"}；等待真实视频帧")
            return true
        } catch (_: ActivityNotFoundException) {
            ZeehoStages.log("源端", "打开系统车联失败：页面不存在")
        } catch (_: SecurityException) {
            ZeehoStages.log("源端", "打开系统车联失败：系统限制第三方启动")
        }
        ZeehoCarLifeAutomation.cancel()
        return false
    }

    private fun startSource(activity: Activity) {
        if (!ZeehoStages.isSourceRunning())
            ContextCompat.startForegroundService(activity,
                Intent(activity, ZeehoBridgeService::class.java)
                    .setAction(ZeehoBridgeService.ACTION_START_SOURCE))
    }

    private fun candidates(activity: Activity, target: ZeehoCarLifeLaunchTarget,
                           direct: Boolean): List<Intent> {
        val explicit = when (target) {
            ZeehoCarLifeLaunchTarget.HONOR -> listOf(
                Intent().setClassName("com.hihonor.auto", "com.hihonor.auto.settings.ManagerActivity"),
                Intent().setClassName("com.hihonor.auto", "com.hihonor.auto.SupportCarListActivity"))
            ZeehoCarLifeLaunchTarget.ONEPLUS -> listOf(
                Intent().setClassName("com.oplus.ocar", "com.oplus.ocar.CarlifeActivity"),
                Intent().setClassName("com.oplus.ocar", "com.oplus.ocar.settings.connect.ConnectTypeRouteActivity")
                    .putExtra("protocol_type", 3).putExtra("connect_type", 1),
                Intent().setClassName("com.oplus.ocar", "com.oplus.ocar.settings.connect.WirelessConnectGuideActivity")
                    .putExtra("type", 3).putExtra("connect_type", 1))
            ZeehoCarLifeLaunchTarget.XIAOMI -> listOf(
                Intent().setClassName("com.miui.carlink", "com.miui.carlink.castfwk.usb.CarlifeAdbActivity"),
                Intent().setClassName("com.carwith.launcher", "com.carwith.launcher.settings.phone.UCarScreenSettingsActivity"))
            ZeehoCarLifeLaunchTarget.VIVO -> listOf(
                Intent("vivo.carlauncher.intent.action.CARLIFE_WLAN").setClassName("com.vivo.carlauncher",
                    "com.vivo.connectguide.activity.connect.CarLifeWlanConnectActivity"))
            ZeehoCarLifeLaunchTarget.MANUAL -> emptyList()
        }
        val home = runCatching { activity.packageManager.getLaunchIntentForPackage(target.hostPackage) }.getOrNull()
        return if (direct) explicit + listOfNotNull(home)
            else listOfNotNull(home) + explicit
    }

    private fun canLaunch(activity: Activity, intent: Intent): Boolean {
        val info = runCatching { intent.resolveActivityInfo(activity.packageManager, 0) }.getOrNull()
            ?: return false
        return info.enabled && info.exported &&
            (info.permission == null || activity.checkSelfPermission(info.permission) == PackageManager.PERMISSION_GRANTED)
    }

    fun failureMessage(activity: Activity): String =
        if (!ZeehoCarLifeSourcePrefs.available(activity))
            "所选手机车联应用未安装或未启用。请在设置中选择与手机一致的机型。"
        else "无法打开手机车联。请从手机桌面打开一次，或检查系统应用限制。"
}
