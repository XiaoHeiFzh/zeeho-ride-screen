package io.github.shaonialife.carptocar.zeeho

/** The OEM phone app is a separate entry point from the CarLife protocol channel. */
internal enum class ZeehoCarLifeLaunchTarget(val hostPackage: String, val label: String) {
    HONOR("com.hihonor.auto", "荣耀车联增强版"),
    ONEPLUS("com.oplus.ocar", "一加／OPPO／真我 Car+"),
    XIAOMI("com.miui.carlink", "小米／红米 CarWith"),
    VIVO("com.vivo.carlauncher", "vivo／iQOO Jovi InCar"),
    MANUAL("", "手动连接");

    val requiresAccessibility: Boolean get() = this == HONOR

    companion object {
        fun detect(installed: Set<String>): ZeehoCarLifeLaunchTarget? = when {
            "com.hihonor.auto" in installed && "com.baidu.carlife.honor" in installed -> HONOR
            "com.oplus.ocar" in installed -> ONEPLUS
            "com.miui.carlink" in installed -> XIAOMI
            "com.vivo.carlauncher" in installed -> VIVO
            else -> null
        }
    }
}
