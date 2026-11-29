package io.github.shaonialife.carptocar.carlife

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** Debug build only: send a native CarLife hard key from ADB without a debugger pause. */
class CarLifeHardKeyProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_SEND) return
        val keycode = intent.getIntExtra("keycode", -1)
        if (keycode !in 1..0x22) return
        val pending = goAsync()
        Thread({
            try {
                val sent = CarLifeHijack.sendHardKeyCode(keycode)
                Log.i("CarLifeHardKeyProbe", "keycode=0x${keycode.toString(16)} sent=$sent")
                pending.setResultCode(if (sent) 1 else 0)
            } finally {
                pending.finish()
            }
        }, "carlife-hardkey-probe").start()
    }

    companion object {
        const val ACTION_SEND = "io.github.shaonialife.carptocar.DEBUG_CARLIFE_HARD_KEY"
    }
}
