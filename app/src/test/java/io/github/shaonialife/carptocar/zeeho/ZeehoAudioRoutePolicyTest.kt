package io.github.shaonialife.carptocar.zeeho

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ZeehoAudioRoutePolicyTest {
    @Test fun remoteSubmixIsNeverSelectedAsAudibleOutput() {
        assertEquals(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            ZeehoAudioRoutePolicy.preferredType(listOf(
                AudioDeviceInfo.TYPE_REMOTE_SUBMIX,
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP)))
        assertEquals(AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            ZeehoAudioRoutePolicy.preferredType(listOf(
                AudioDeviceInfo.TYPE_REMOTE_SUBMIX,
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER)))
        assertNull(ZeehoAudioRoutePolicy.preferredType(listOf(AudioDeviceInfo.TYPE_REMOTE_SUBMIX)))
    }
}
