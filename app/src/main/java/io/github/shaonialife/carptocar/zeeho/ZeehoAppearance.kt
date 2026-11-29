package io.github.shaonialife.carptocar.zeeho

import android.content.Context
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate

/** Appearance is local to bridge screens; the unrelated CarPlay UI keeps its own theme. */
internal object ZeehoAppearance {
    enum class Mode(val label: String, val nightMode: Int) {
        SYSTEM("跟随手机", AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM),
        LIGHT("白色", AppCompatDelegate.MODE_NIGHT_NO),
        DARK("黑色", AppCompatDelegate.MODE_NIGHT_YES),
    }

    private const val PREFS = "zeeho_appearance"
    private const val KEY_MODE = "mode"

    fun selected(context: Context): Mode {
        val name = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_MODE, null)
        return Mode.entries.firstOrNull { it.name == name } ?: Mode.SYSTEM
    }

    fun save(context: Context, mode: Mode) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_MODE, mode.name).apply()
    }

    fun apply(activity: AppCompatActivity) {
        val wanted = selected(activity).nightMode
        if (activity.delegate.localNightMode != wanted) activity.delegate.localNightMode = wanted
    }
}
