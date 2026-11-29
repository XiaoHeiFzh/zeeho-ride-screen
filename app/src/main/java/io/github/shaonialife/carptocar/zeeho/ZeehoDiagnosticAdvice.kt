package io.github.shaonialife.carptocar.zeeho

internal object ZeehoDiagnosticAdvice {
    fun forFailure(detail: String): String = when {
        detail.contains("端口") && detail.contains("占用") ->
            "1. 结束本次连接，等待旧会话退出。\n2. 关闭手机上其他车联或桥接应用。\n3. 返回首页重新连接；若仍失败，导出本次日志。"
        detail.contains("权限") -> "在系统应用设置中允许附近设备权限，然后返回骑行屏重新连接。"
        detail.contains("另一台 WLAN 直连") -> "手机当前连接着其他直连设备。断开该设备，再返回骑行屏重试。"
        detail.contains("系统 WLAN 直连") || detail.contains("系统代码 0") ->
            "App 已尝试主动配对。请点“打开系统 WLAN 直连”，选择已记住的仪表；连接成功后 App 会自动继续。"
        detail.contains("地址") || detail.contains("群组所有者") ->
            "关闭仪表投屏页面，重新打开后等待手机完成直连，再重试。"
        detail.contains("CarLife+") -> "打开手机上的 CarLife+，选择无线连接；收到连续画面后会继续连接仪表。"
        else -> "检查仪表投屏页面与手机车联画面；若问题重复，导出本次连接日志。"
    }
}
