package io.github.shaonialife.carptocar.zeeho

/** A user's Start action may open CarLife+ once, after Wi-Fi Direct is ready. */
internal class ZeehoCarLifeLaunchGate {
    private var pending = false

    @Synchronized fun arm() { pending = true }
    @Synchronized fun clear() { pending = false }

    @Synchronized fun consumeIfReady(phase: ZeehoOutputController.Phase, sourceLive: Boolean): Boolean {
        if (!pending) return false
        if (phase == ZeehoOutputController.Phase.ERROR) {
            pending = false
            return false
        }
        if (phase != ZeehoOutputController.Phase.WAIT_SOURCE) return false
        pending = false
        return !sourceLive
    }
}
