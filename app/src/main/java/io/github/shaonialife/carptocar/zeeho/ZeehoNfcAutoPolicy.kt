package io.github.shaonialife.carptocar.zeeho

/** NFC is only a trigger. The saved P2P address must match a freshly discovered peer. */
internal object ZeehoNfcAutoPolicy {
    private val MAC = Regex("(?i)([0-9a-f]{2}:){5}[0-9a-f]{2}")

    fun hasExactIdentity(name: String?, address: String?): Boolean =
        address != null && MAC.matches(address)

    fun mayStart(enabled: Boolean, exactIdentity: Boolean,
                 outputRunning: Boolean, sourceRunning: Boolean): Boolean =
        enabled && exactIdentity && !outputRunning && !sourceRunning
}
