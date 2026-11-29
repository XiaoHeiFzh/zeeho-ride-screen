package io.github.shaonialife.carptocar.carlife

import io.github.shaonialife.carptocar.audio.AudioSink
import org.junit.Assert.assertSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertEquals
import org.junit.Test

class CarLifeAudioRoutingTest {
    private class Sink(override val isRunning: Boolean) : AudioSink {
        var calls = 0
        var rate = 0
        var channels = 0
        override fun feedPcm(srcPcm: ByteArray, size: Int, srcRate: Int, srcChannels: Int) {
            calls++
            rate = srcRate
            channels = srcChannels
        }
    }

    @Test fun localOutputUsedOnlyWhenAirPlayOutputIsUnavailable() {
        val carPlay = Sink(true)
        val stoppedCarPlay = Sink(false)
        val phone = Sink(true)
        assertSame(carPlay, chooseCarLifeAudioOutput(carPlay, phone))
        assertSame(phone, chooseCarLifeAudioOutput(null, phone))
        assertSame(phone, chooseCarLifeAudioOutput(stoppedCarPlay, phone))
        assertNull(chooseCarLifeAudioOutput(null, Sink(false)))
    }

    @Test fun navigationPcmReachesLocalOutputWithItsOwnFormat() {
        val phone = Sink(true)
        val sink = CarLifeAudioSink({}, dropWhenPaused = false, isNavigation = true,
            localTarget = { phone }, nowMs = { 1L }, carAudioAcquired = { false })
        sink.configure(16_000, 1)
        sink.write(0, 0, ByteArray(640), 640)
        assertEquals(1, phone.calls)
        assertEquals(16_000, phone.rate)
        assertEquals(1, phone.channels)
    }
}
