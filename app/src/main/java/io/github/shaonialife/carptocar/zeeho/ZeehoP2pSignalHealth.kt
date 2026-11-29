package io.github.shaonialife.carptocar.zeeho

/** A P2P broadcast is a prompt to re-read state, not proof that the group was lost. */
internal class ZeehoP2pSignalHealth {
    enum class Decision { HEALTHY, RECHECK, LOST }
    private var confirmedMisses = 0

    fun reset() { confirmedMisses = 0 }

    /** Null means the Android query did not answer; it cannot establish disconnection. */
    fun observe(matched: Boolean?): Decision = when (matched) {
        true -> { confirmedMisses = 0; Decision.HEALTHY }
        false -> if (++confirmedMisses >= 2) Decision.LOST else Decision.RECHECK
        null -> Decision.RECHECK
    }
}
