package io.github.shaonialife.carptocar.zeeho

import android.content.Context

/** Stores only the result of a past local preview check, never a live state. */
class ZeehoSourceHistoryStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("zeeho_source_history", Context.MODE_PRIVATE)

    fun load(): SourceVerification? = SourceVerification.parse(prefs.getString("record", null))

    fun save(value: SourceVerification) {
        prefs.edit().putString("record", value.serialize()).apply()
    }
}
