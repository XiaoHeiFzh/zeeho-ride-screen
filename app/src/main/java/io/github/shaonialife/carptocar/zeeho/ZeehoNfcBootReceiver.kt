package io.github.shaonialife.carptocar.zeeho

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** Restores the explicitly enabled listener after the user unlocks following a reboot. */
class ZeehoNfcBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED || !ZeehoNfcOpenPrefs.enabled(context)) return
        runCatching { ZeehoNfcOpenService.start(context) }
            .onFailure { Log.e("ZeehoNfcOpen", "boot_restart=failed", it) }
    }
}
