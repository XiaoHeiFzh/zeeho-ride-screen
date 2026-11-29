package io.github.shaonialife.carptocar.zeeho

/** Leaves Honor only after a fresh, stable source stream is visible. */
internal class ZeehoCarLifeReturnGate {
    private var stableSince = -1L

    fun ready(now: Long, onHonorEntry: Boolean, videoLive: Boolean,
              fps: Int, frames: Long, lastFrameAt: Long): Boolean {
        val stable = onHonorEntry && videoLive && fps >= 5 && frames >= 30 &&
            lastFrameAt > 0 && now - lastFrameAt in 0L..1_500L
        if (!stable) { stableSince = -1; return false }
        if (stableSince < 0) stableSince = now
        return now - stableSince >= 1_500
    }
}
