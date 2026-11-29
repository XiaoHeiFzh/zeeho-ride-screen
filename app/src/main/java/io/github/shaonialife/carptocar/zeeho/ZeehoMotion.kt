package io.github.shaonialife.carptocar.zeeho

import android.content.Intent
import android.animation.ValueAnimator
import androidx.appcompat.app.AppCompatActivity
import io.github.shaonialife.carptocar.R

internal object ZeehoMotion {
    @Suppress("DEPRECATION")
    fun open(activity: AppCompatActivity, intent: Intent) {
        activity.startActivity(intent)
        if (ValueAnimator.areAnimatorsEnabled())
            activity.overridePendingTransition(R.anim.zeeho_page_enter, R.anim.zeeho_page_exit)
        else activity.overridePendingTransition(0, 0)
    }

    @Suppress("DEPRECATION")
    fun close(activity: AppCompatActivity) {
        activity.finish()
        if (ValueAnimator.areAnimatorsEnabled())
            activity.overridePendingTransition(R.anim.zeeho_page_return, R.anim.zeeho_page_leave)
        else activity.overridePendingTransition(0, 0)
    }
}
