package io.github.shaonialife.carptocar.zeeho

import android.content.Context

/** Detect the installed OEM phone-side CarLife host. */
internal object ZeehoCarLifeSourcePrefs {
    private const val PREFS = "zeeho_carlife_source"
    private const val KEY_HONOR_MANUAL = "honor_manual"
    private const val KEY_BRAND = "selected_brand"

    enum class Brand(val label: String, val target: ZeehoCarLifeLaunchTarget?) {
        AUTO("自动识别", null),
        ONEPLUS("一加／OPPO／真我", ZeehoCarLifeLaunchTarget.ONEPLUS),
        XIAOMI("小米／红米", ZeehoCarLifeLaunchTarget.XIAOMI),
        VIVO("vivo／iQOO", ZeehoCarLifeLaunchTarget.VIVO),
        HONOR("荣耀", ZeehoCarLifeLaunchTarget.HONOR),
        MANUAL("手动连接", ZeehoCarLifeLaunchTarget.MANUAL),
    }

    fun brand(context: Context): Brand = runCatching {
        Brand.valueOf(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_BRAND, Brand.AUTO.name) ?: Brand.AUTO.name)
    }.getOrDefault(Brand.AUTO)

    fun setBrand(context: Context, brand: Brand) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_BRAND, brand.name).apply()
    }

    fun target(context: Context): ZeehoCarLifeLaunchTarget? =
        brand(context).target ?: ZeehoCarLifeLaunchTarget.detect(setOf(
            "com.hihonor.auto", "com.baidu.carlife.honor", "com.oplus.ocar",
            "com.miui.carlink", "com.vivo.carlauncher")
            .filterTo(mutableSetOf()) { installed(context, it) })

    fun available(context: Context): Boolean = target(context)?.let {
        it == ZeehoCarLifeLaunchTarget.MANUAL || installed(context, it.hostPackage)
    } == true

    fun directEntry(target: ZeehoCarLifeLaunchTarget): Boolean =
        target != ZeehoCarLifeLaunchTarget.MANUAL && !target.requiresAccessibility

    fun honorManual(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_HONOR_MANUAL, false)

    fun setHonorManual(context: Context, manual: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_HONOR_MANUAL, manual).apply()
    }

    private fun installed(context: Context, packageName: String): Boolean =
        runCatching { context.packageManager.getApplicationInfo(packageName, 0).enabled }
            .getOrDefault(false)
}
