package io.github.shaonialife.carptocar.zeeho

import android.content.Context

internal object ZeehoNfcOpenPrefs {
    private const val NAME = "zeeho_nfc_open"
    private const val KEY = "enabled"
    private const val AUTO_KEY = "auto_connect"

    fun enabled(context: Context): Boolean = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        .getBoolean(KEY, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY, enabled).apply()
    }

    fun autoConnect(context: Context): Boolean = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)
        .getBoolean(AUTO_KEY, false)

    fun setAutoConnect(context: Context, enabled: Boolean) {
        context.getSharedPreferences(NAME, Context.MODE_PRIVATE).edit().putBoolean(AUTO_KEY, enabled).apply()
    }
}
