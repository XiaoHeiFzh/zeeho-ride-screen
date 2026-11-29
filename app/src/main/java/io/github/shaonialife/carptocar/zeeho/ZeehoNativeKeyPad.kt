package io.github.shaonialife.carptocar.zeeho

import android.content.Context
import android.content.res.Configuration
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import io.github.shaonialife.carptocar.R
import io.github.shaonialife.carptocar.carlife.CarLifeProtocol

/** Everyday controls; raw protocol key experiments remain in the diagnostics screen. */
internal object ZeehoNativeKeyPad {
    private data class Entry(val label: String, val code: Int)

    fun addTo(
        context: Context,
        container: LinearLayout,
        onKey: (String, Int) -> Unit,
    ) {
        val key = CarLifeProtocol.HardKey
        val entries = listOf(
            Entry("返回", key.BACK), Entry("导航", key.NAVI), Entry("媒体", key.MEDIA),
            Entry("上一曲", key.SEEK_SUB), Entry("下一曲", key.SEEK_ADD),
        )
        val columns = if (context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) 2 else 4
        entries.chunked(columns).forEach { rowEntries ->
            val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            rowEntries.forEach { entry ->
                val button = TextView(context).apply {
                    text = entry.label
                    textSize = 12f
                    gravity = Gravity.CENTER
                    setTextColor(ContextCompat.getColor(context, R.color.zeeho_preview_text))
                    background = ContextCompat.getDrawable(context, R.drawable.zeeho_preview_key_button)
                    isClickable = true
                    isFocusable = true
                    contentDescription = entry.label
                    setOnClickListener { onKey(entry.label, entry.code) }
                }
                row.addView(button, LinearLayout.LayoutParams(0, context.dp(48), 1f).apply {
                    leftMargin = context.dp(3)
                    rightMargin = context.dp(3)
                })
            }
            container.addView(row, LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = context.dp(6)
            })
        }
    }

    private fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()
}
