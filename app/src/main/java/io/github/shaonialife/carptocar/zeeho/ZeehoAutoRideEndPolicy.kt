package io.github.shaonialife.carptocar.zeeho

/** Automatic rides tolerate short outages, then release resources after sustained loss. */
internal class ZeehoAutoRideEndPolicy {
    private var lossSince = -1L
    private var sentBefore = false
    private var wifiRecovery = false

    fun reset() { lossSince = -1L; sentBefore = false; wifiRecovery = false }

    fun tick(nowMs: Long, autoRide: Boolean, phase: String): Boolean {
        if (!autoRide) { reset(); return false }
        if (phase == "SENDING") {
            sentBefore = true
            lossSince = -1L
            wifiRecovery = false
            return false
        }
        val terminal = phase == "ERROR" || phase == "STOPPED"
        if (phase == "WAIT_WIFI") wifiRecovery = true
        // Initial discovery can legitimately take the full scan and system-assist budget.
        if (!sentBefore && !terminal) return false
        if (lossSince < 0) lossSince = nowMs
        // A full discovery plus system-assist attempt may exceed the normal outage grace.
        val grace = if (terminal) 30_000L else if (wifiRecovery) 150_000L else 90_000L
        return nowMs - lossSince >= grace
    }
}
