package io.github.shaonialife.carptocar.zeeho

/** An observation belongs to one live real-video output session only. */
class ZeehoOutputConfirmation {
    @Volatile private var confirmedId: String? = null
    val confirmedSessionId: String? get() = confirmedId

    fun confirm(snapshot: ZeehoOutputController.Snapshot): Boolean {
        if (snapshot.sessionId.isBlank() || snapshot.diagnostic ||
            snapshot.phase != ZeehoOutputController.Phase.SENDING || snapshot.framesSent <= 0) return false
        confirmedId = snapshot.sessionId
        return true
    }

    fun isConfirmed(sessionId: String): Boolean = sessionId.isNotBlank() && sessionId == confirmedId
}
