package io.github.shaonialife.carptocar.zeeho

import android.app.Dialog
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import io.github.shaonialife.carptocar.R

/** Explicit end-of-trip action; closing a preview alone still keeps the bridge running. */
internal object ZeehoSessionExit {
    fun confirm(activity: AppCompatActivity, onEnded: () -> Unit = {}, onDismissed: () -> Unit = {}) {
        if (!ZeehoStages.isSourceRunning() && !ZeehoStages.isOutputRunning()) {
            Toast.makeText(activity, "当前没有正在进行的连接", Toast.LENGTH_SHORT).show()
            onEnded()
            onDismissed()
            return
        }
        val dialog = Dialog(activity)
        dialog.setOnDismissListener { onDismissed() }
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setContentView(R.layout.zeeho_end_sheet)
        dialog.findViewById<TextView>(R.id.zeeho_end_cancel).setOnClickListener { dialog.dismiss() }
        dialog.findViewById<TextView>(R.id.zeeho_end_confirm).setOnClickListener {
            dialog.dismiss()
            val intent = Intent(activity, ZeehoBridgeService::class.java)
                .setAction(ZeehoBridgeService.ACTION_END_SESSION)
            ContextCompat.startForegroundService(activity, intent)
            onEnded()
        }
        dialog.show()
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setGravity(Gravity.BOTTOM)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.45f)
            navigationBarColor = ContextCompat.getColor(activity, R.color.zeeho_surface)
        }
    }
}
