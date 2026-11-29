package io.github.shaonialife.carptocar.zeeho

/** The confirm button refers to the output session actually presented on screen. */
class ZeehoPresentedOutput {
    private var displayedId: String? = null

    fun present(snapshot: ZeehoOutputController.Snapshot) {
        displayedId = snapshot.sessionId.takeIf {
            it.isNotBlank() && snapshot.phase == ZeehoOutputController.Phase.SENDING &&
                snapshot.framesSent > 0 && !snapshot.diagnostic
        }
    }

    fun confirmableId(live: ZeehoOutputController.Snapshot): String? =
        displayedId?.takeIf { id -> id == live.sessionId &&
            live.phase == ZeehoOutputController.Phase.SENDING && live.framesSent > 0 && !live.diagnostic }
}
