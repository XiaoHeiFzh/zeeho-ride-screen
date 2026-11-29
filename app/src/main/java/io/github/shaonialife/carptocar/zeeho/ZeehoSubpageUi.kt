package io.github.shaonialife.carptocar.zeeho

import android.content.res.Configuration
import android.graphics.Typeface
import android.util.TypedValue
import android.view.View
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.ContextCompat
import io.github.shaonialife.carptocar.R

/** Shared visual language for settings and diagnostics. */
internal class ZeehoSubpageUi(private val activity: AppCompatActivity) {
    val content: LinearLayout = activity.findViewById(R.id.zeeho_subpage_content)
    private val text = color(R.color.zeeho_text)
    private val muted = color(R.color.zeeho_muted)
    private fun color(id: Int) = ContextCompat.getColor(activity, id)
    fun dp(value: Int) = (value * activity.resources.displayMetrics.density + 0.5f).toInt()

    init {
        val night = activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        activity.window.statusBarColor = color(R.color.zeeho_bg)
        activity.window.navigationBarColor = color(R.color.zeeho_bg)
        @Suppress("DEPRECATION")
        activity.window.decorView.systemUiVisibility = if (night) 0 else
            View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
    }

    fun header(title: String, subtitle: String, onBack: (() -> Unit)? = null) {
        content.addView(label("‹", 32, text).apply {
            gravity = Gravity.CENTER_VERTICAL
            contentDescription = "返回"
            val ripple = TypedValue()
            if (activity.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true))
                foreground = ContextCompat.getDrawable(activity, ripple.resourceId)
            setOnClickListener { if (onBack != null) onBack() else ZeehoMotion.close(activity) }
            isClickable = true; isFocusable = true
        }, LinearLayout.LayoutParams(dp(48), dp(48)))
        content.addView(label(title, 27, text, true), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(9) })
        content.addView(label(subtitle, 13, muted), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(7) })
    }

    fun section(title: String): LinearLayout {
        content.addView(label(title, 13, muted), LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(28); bottomMargin = dp(10)
        })
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = ContextCompat.getDrawable(activity, R.drawable.zeeho_card)
            setPadding(dp(18), dp(17), dp(18), dp(17))
            content.addView(this, LinearLayout.LayoutParams(-1, -2))
        }
    }

    fun label(value: String, size: Int = 14, color: Int = text, bold: Boolean = false): TextView =
        TextView(activity).apply {
            this.text = value; textSize = size.toFloat(); setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setLineSpacing(dp(2).toFloat(), 1f)
        }

    fun row(parent: LinearLayout, title: String, detail: String = "", action: (() -> Unit)? = null): TextView {
        separatorBefore(parent)
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            minimumHeight = dp(60)
            setPadding(0, dp(10), 0, dp(10))
            if (action != null) {
                isClickable = true; isFocusable = true
                val ripple = TypedValue()
                if (activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true))
                    foreground = ContextCompat.getDrawable(activity, ripple.resourceId)
                setOnClickListener { action() }
            }
        }
        val line = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val view = label(title, 15, text, true).apply { gravity = Gravity.CENTER_VERTICAL }
        line.addView(view, LinearLayout.LayoutParams(0, -2, 1f))
        if (action != null) line.addView(label("›", 23, muted).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(dp(24), dp(30)))
        container.addView(line)
        if (detail.isNotEmpty()) container.addView(label(detail, 13, muted), LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(3)
        })
        parent.addView(container, LinearLayout.LayoutParams(-1, -2))
        return view
    }

    fun switchRow(parent: LinearLayout, title: String, detail: String, checked: Boolean,
                  onChanged: (Boolean) -> Unit) {
        separatorBefore(parent)
        val line = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10)); minimumHeight = dp(62)
            isClickable = true; isFocusable = true
            val ripple = TypedValue()
            if (activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, ripple, true))
                foreground = ContextCompat.getDrawable(activity, ripple.resourceId)
        }
        val words = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        words.addView(label(title, 15, text, true))
        words.addView(label(detail, 12, muted), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) })
        line.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
        val toggle = SwitchCompat(activity).apply {
            isChecked = checked
            contentDescription = title
            setOnCheckedChangeListener { _, enabled -> onChanged(enabled) }
        }
        line.addView(toggle)
        line.setOnClickListener { toggle.isChecked = !toggle.isChecked }
        parent.addView(line)
    }

    private fun separatorBefore(parent: LinearLayout) {
        if (parent.childCount > 0) parent.addView(View(activity).apply {
            setBackgroundColor(color(R.color.zeeho_border))
        }, LinearLayout.LayoutParams(-1, dp(1)))
    }

    fun field(parent: LinearLayout, caption: String, value: String, hint: String = ""): EditText {
        parent.addView(label(caption, 12, muted), LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(13); bottomMargin = dp(5)
        })
        return EditText(activity).apply {
            setText(value); this.hint = hint; textSize = 15f; setTextColor(this@ZeehoSubpageUi.text)
            setSingleLine(true); minHeight = dp(48)
            parent.addView(this, LinearLayout.LayoutParams(-1, -2))
        }
    }

    fun primary(label: String, action: () -> Unit): TextView = label(label, 15,
        color(R.color.zeeho_accent_text), true).apply {
        gravity = android.view.Gravity.CENTER; minHeight = dp(54)
        background = ContextCompat.getDrawable(activity, R.drawable.zeeho_primary_button)
        setOnClickListener { action() }; isClickable = true; isFocusable = true
        content.addView(this, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(22) })
    }

    fun note(value: String) { content.addView(label(value, 12, muted), LinearLayout.LayoutParams(-1, -2).apply {
        topMargin = dp(12)
    }) }

}
