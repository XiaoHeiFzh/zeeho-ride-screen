package io.github.shaonialife.carptocar.zeeho

import android.accessibilityservice.AccessibilityService
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Scoped to OEM car apps and activated only by a tap in this app. No screen coordinates. */
class ZeehoCarLifeAutomationService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var returnCheck: Runnable? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        connected = true
        ZeehoStages.log("车联自动操作", "无障碍服务已连接，等待本次车联操作窗口")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val flow = ZeehoCarLifeAutomation.flow
        if (!flow.active()) return
        val eventPackage = event?.packageName?.toString()
        if (eventPackage != HONOR_PACKAGE) return
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != eventPackage) return
        val step = flow.step
        val id: String
        val text: String
        when (step) {
            ZeehoCarLifeAutoFlow.Step.OPEN_WLAN -> {
                id = "android:id/title"; text = "无线 WLAN 连接"
            }
            ZeehoCarLifeAutoFlow.Step.NEXT -> {
                id = "$HONOR_PACKAGE:id/step_button"; text = "下一步"
            }
            ZeehoCarLifeAutoFlow.Step.CONFIRM -> {
                id = "$HONOR_PACKAGE:id/message_detail_checkbox"
                text = "在车载系统打开“百度 CarLife+”应用"
            }
            ZeehoCarLifeAutoFlow.Step.START -> {
                id = "$HONOR_PACKAGE:id/step_button"; text = "开始连接"
            }
            ZeehoCarLifeAutoFlow.Step.DONE -> return
        }
        val target = root.findAccessibilityNodeInfosByViewId(id)
            .firstOrNull { it.text?.toString() == text } ?: return
        if (step == ZeehoCarLifeAutoFlow.Step.CONFIRM && target.isChecked) {
            flow.advanced(step)
            onAccessibilityEvent(event)
            return
        }
        if (!target.isEnabled) {
            if (step == ZeehoCarLifeAutoFlow.Step.NEXT)
                ZeehoStages.log("车联自动操作", "荣耀车联“下一步”未启用；检查车辆蓝牙连接状态")
            return
        }
        var clickable: AccessibilityNodeInfo? = target
        while (clickable != null && !clickable.isClickable) clickable = clickable.parent
        if (clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) {
            flow.advanced(step)
            ZeehoStages.log("车联自动操作", "已点击荣耀车联：$text；当前步骤 ${flow.step}")
            if (step == ZeehoCarLifeAutoFlow.Step.START) waitForVideoThenReturn()
        } else ZeehoStages.log("车联自动操作", "荣耀车联“$text”不可点击；停止本次自动操作")
    }

    private fun waitForVideoThenReturn() {
        returnCheck?.let(handler::removeCallbacks)
        val started = SystemClock.elapsedRealtime()
        val attemptId = ZeehoCarLifeAutomation.attemptId
        val gate = ZeehoCarLifeReturnGate()
        val task = object : Runnable {
            override fun run() {
                if (attemptId != ZeehoCarLifeAutomation.attemptId) return
                val now = SystemClock.elapsedRealtime()
                if (now - started > 30_000) {
                    ZeehoStages.log("车联自动操作", "未在 30 秒内确认稳定视频；保留荣耀车联页面供诊断")
                    return
                }
                val root = rootInActiveWindow
                if (root == null) { handler.postDelayed(this, 500); return }
                val foregroundPackage = root.packageName?.toString()
                if (foregroundPackage == "com.baidu.carlife.honor") {
                    handler.postDelayed(this, 500)
                    return
                }
                if (foregroundPackage != HONOR_PACKAGE) return
                val onEntry = root.findAccessibilityNodeInfosByText("连接支持 CarLife 的车机")
                    .any { it.text?.toString() == "连接支持 CarLife 的车机" }
                val source = ZeehoStages.sourceSnapshot()
                val live = source.phase == SourceEvidence.Phase.VIDEO_RECEIVING ||
                    source.phase == SourceEvidence.Phase.PREVIEW_READY
                if (gate.ready(now, onEntry, live, source.fpsCurrent, source.frames, source.lastFrameAtMillis)) {
                    val returned = performGlobalAction(GLOBAL_ACTION_BACK)
                    ZeehoStages.log("车联自动操作", "CarLife 视频已稳定，返回骑行屏：$returned；收到 ${source.frames} 帧，${source.fpsCurrent} FPS")
                } else handler.postDelayed(this, 500)
            }
        }
        returnCheck = task
        handler.postDelayed(task, 500)
    }

    override fun onInterrupt() {
        ZeehoStages.log("车联自动操作", "无障碍服务被系统中断")
    }

    override fun onDestroy() {
        connected = false
        ZeehoStages.log("车联自动操作", "无障碍服务已断开")
        returnCheck?.let(handler::removeCallbacks)
        super.onDestroy()
    }

    companion object {
        private const val HONOR_PACKAGE = "com.hihonor.auto"
        @Volatile var connected = false
            private set
    }
}
