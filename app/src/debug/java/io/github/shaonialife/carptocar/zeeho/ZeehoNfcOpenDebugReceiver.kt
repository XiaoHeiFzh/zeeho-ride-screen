package io.github.shaonialife.carptocar.zeeho

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** ADB-only synthetic field transition for verifying the launch path away from the bike. */
class ZeehoNfcOpenDebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_SIMULATE) return
        context.startForegroundService(Intent(context, ZeehoNfcOpenService::class.java)
            .setAction(ZeehoNfcOpenService.ACTION_DEBUG_SIMULATE))
    }

    companion object {
        const val ACTION_SIMULATE = "io.github.shaonialife.carptocar.zeeho.DEBUG_NFC_TAP"
    }
}
