package io.github.shaonialife.carptocar.carlife

import io.github.shaonialife.carptocar.audio.AudioSink

/** Keep the existing CarPlay stream authoritative; the ride screen is a fallback only. */
internal fun chooseCarLifeAudioOutput(carPlay: AudioSink?, local: AudioSink?): AudioSink? =
    carPlay?.takeIf { it.isRunning } ?: local?.takeIf { it.isRunning }
