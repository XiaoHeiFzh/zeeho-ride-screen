package io.github.shaonialife.carptocar.zeeho

/** Short truthful labels for the foreground service while the UI is elsewhere. */
internal object ZeehoNotificationState {
    fun label(phase: ZeehoOutputController.Phase, diagnostic: Boolean, sourceRunning: Boolean): String =
        when (phase) {
            ZeehoOutputController.Phase.WAIT_WIFI -> "正在连接仪表网络"
            ZeehoOutputController.Phase.WAIT_SOURCE -> "等待 CarLife+ 画面"
            ZeehoOutputController.Phase.PXC_HANDSHAKE -> "正在建立仪表会话"
            ZeehoOutputController.Phase.WAIT_VIDEO -> "仪表已连接，等待视频"
            ZeehoOutputController.Phase.SENDING -> if (diagnostic) "仪表测试图输出中" else "车联画面输出到仪表中"
            ZeehoOutputController.Phase.RECONNECTING -> "正在恢复仪表连接"
            ZeehoOutputController.Phase.ERROR -> "仪表连接需要处理"
            ZeehoOutputController.Phase.STOPPED -> if (sourceRunning) "CarLife+ 画面接收中" else "准备连接"
        }
}
