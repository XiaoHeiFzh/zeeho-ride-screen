package io.github.shaonialife.carptocar.zeeho

import android.app.Activity
import android.content.Intent
import android.provider.Settings
import android.widget.Toast

/** Best-effort device-specific shortcut, with the public Wi-Fi settings page as fallback. */
internal object ZeehoP2pSettings {
    fun open(activity: Activity) {
        if (runCatching { activity.startActivity(Intent("android.settings.WIFI_DIRECT_SETTINGS")) }.isFailure)
            activity.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
        Toast.makeText(activity, "在 WLAN 直连中点已记住的仪表，连接后会自动继续", Toast.LENGTH_LONG).show()
    }
}
