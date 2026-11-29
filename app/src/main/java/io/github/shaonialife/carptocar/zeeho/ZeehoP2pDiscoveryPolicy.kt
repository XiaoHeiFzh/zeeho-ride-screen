package io.github.shaonialife.carptocar.zeeho

/** Refresh a missing target without letting unrelated peers keep an old scan alive forever. */
internal object ZeehoP2pDiscoveryPolicy {
    enum class Action { NONE, RESTART_STALLED, RESTART_STOPPED }

    fun action(elapsedMs: Long, sincePeerChangeMs: Long, sinceRestartMs: Long,
               restartCount: Int, discoveryStopped: Boolean, targetFound: Boolean): Action {
        if (targetFound || restartCount >= 4 || sinceRestartMs < 2_000) return Action.NONE
        if (discoveryStopped) return Action.RESTART_STOPPED
        if (elapsedMs < 20_000 && restartCount < 2 &&
            sinceRestartMs >= 8_000) return Action.RESTART_STALLED
        if (elapsedMs >= 20_000 && sinceRestartMs >= 15_000) return Action.RESTART_STALLED
        return Action.NONE
    }
}
