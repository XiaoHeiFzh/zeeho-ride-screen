package io.github.shaonialife.carptocar.zeeho

import android.media.AudioDeviceInfo

/** Selects an audible Android output when the default track is captured by remote-submix. */
internal object ZeehoAudioRoutePolicy {
    fun preferredType(types: List<Int>): Int? = types
        .map { it to priority(it) }
        .filter { it.second > 0 }
        .maxByOrNull { it.second }
        ?.first

    private fun priority(type: Int): Int = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> 4
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_DEVICE -> 3
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 1
        else -> 0
    }
}
