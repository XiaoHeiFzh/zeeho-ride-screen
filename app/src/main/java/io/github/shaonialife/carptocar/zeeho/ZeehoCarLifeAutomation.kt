package io.github.shaonialife.carptocar.zeeho

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.accessibilityservice.AccessibilityServiceInfo
import io.github.shaonialife.carptocar.BuildConfig

internal object ZeehoCarLifeAutomation {
    val flow = ZeehoCarLifeAutoFlow(SystemClock::elapsedRealtime)
    private var pendingAfterSettings = false
    private val handler = Handler(Looper.getMainLooper())
    private var attempt = 0
    val attemptId: Int get() = attempt

    fun arm() {
        flow.arm()
        val id = ++attempt
        handler.postDelayed({
            if (id == attempt && flow.step != ZeehoCarLifeAutoFlow.Step.DONE) {
                val step = flow.step
                flow.cancel()
                ZeehoStages.log("车联自动操作", "90 秒内未能完成荣耀车联页面步骤；停在 $step。请检查蓝牙、车联版本及页面状态")
            }
        }, 90_000)
    }

    fun cancel() {
        ++attempt
        flow.cancel()
    }

    fun enabled(context: Context): Boolean {
        val component = ComponentName(context, ZeehoCarLifeAutomationService::class.java)
        val manager = context.getSystemService(AccessibilityManager::class.java)
        val managerIds = runCatching {
            manager?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                ?.mapNotNull { info ->
                    info.id ?: info.resolveInfo?.serviceInfo?.let {
                        ComponentName(it.packageName, it.name).flattenToString()
                    }
                }.orEmpty()
        }.getOrElse {
            ZeehoStages.log("车联自动操作", "查询系统无障碍列表失败：${it.javaClass.simpleName}")
            emptyList()
        }
        val installedIds = runCatching {
            manager?.installedAccessibilityServiceList?.mapNotNull { it.id }.orEmpty()
        }.getOrElse {
            ZeehoStages.log("车联自动操作", "查询已安装无障碍服务失败：${it.javaClass.simpleName}")
            emptyList()
        }
        val secureSetting = runCatching {
            Settings.Secure.getString(context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrElse {
            ZeehoStages.log("车联自动操作", "查询系统无障碍开关记录失败：${it.javaClass.simpleName}")
            null
        }
        val secureIds = secureSetting.orEmpty().split(':').filter { it.isNotBlank() }
        val fromManager = managerIds.any {
            ZeehoAccessibilityState.matches(component.packageName, component.className, it)
        }
        val fromSettings = secureIds.any {
            ZeehoAccessibilityState.matches(component.packageName, component.className, it)
        }
        val globalSwitch = runCatching {
            Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED)
        }.getOrDefault(-1)
        val result = ZeehoAccessibilityState.enabled(component.packageName, component.className,
            managerIds, secureSetting)
        val ownManager = managerIds.filter {
            it.substringBefore('/') == component.packageName
        }
        val ownSecure = secureIds.filter {
            it.substringBefore('/') == component.packageName
        }
        val ownInstalled = installedIds.filter {
            it.substringBefore('/') == component.packageName
        }
        ZeehoStages.log("车联自动操作", "无障碍检测：App=${BuildConfig.VERSION_NAME}；结果=$result；手机=${Build.MANUFACTURER}/${Build.MODEL}；" +
            "Android=${Build.VERSION.SDK_INT}；目标=${component.flattenToString()}；" +
            "系统总开关=$globalSwitch；系统管理器启用=${manager?.isEnabled}；服务已连接=${ZeehoCarLifeAutomationService.connected}")
        ZeehoStages.log("车联自动操作", "无障碍证据：系统服务列表=$fromManager（本应用=$ownManager，合计=${managerIds.size}）；" +
            "系统开关记录=$fromSettings（本应用=$ownSecure，合计=${secureIds.size}）；" +
            "已安装服务本应用=$ownInstalled")
        return result
    }

    /** The system requires this switch to be enabled by the person using the phone. */
    fun ensureEnabled(activity: Activity, onManualConnect: () -> Unit): Boolean {
        ZeehoStages.beginAccessibilityLogSession(activity)
        if (enabled(activity)) return true
        ZeehoStages.log("车联自动操作", "辅助操作服务未启用；提供手动连接与系统开启两种选择")
        AlertDialog.Builder(activity)
            .setTitle("连接手机车联")
            .setMessage("可以开启无障碍，让骑行屏在本次连接的 90 秒内操作手机车联；也可以保持关闭，今后自己在车联中完成无线连接，再返回骑行屏。可随时在骑行屏设置中切回自动操作。")
            .setNegativeButton("稍后") { _, _ ->
                ZeehoStages.log("车联自动操作", "用户暂缓开启无障碍")
            }
            .setNeutralButton("今后手动连接") { _, _ ->
                ZeehoStages.log("车联自动操作", "用户选择今后手动连接")
                onManualConnect()
            }
            .setPositiveButton("去开启") { _, _ ->
                ZeehoStages.log("车联自动操作", "用户打开系统无障碍设置")
                pendingAfterSettings = true
                activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }.show()
        return false
    }

    fun resumeAfterSettings(activity: Activity) {
        if (!pendingAfterSettings) return
        pendingAfterSettings = false
        if (enabled(activity)) ZeehoCarLifeLauncher.open(activity)
    }
}
