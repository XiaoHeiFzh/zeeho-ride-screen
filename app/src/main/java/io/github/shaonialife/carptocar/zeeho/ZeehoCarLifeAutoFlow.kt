package io.github.shaonialife.carptocar.zeeho

/** One user-initiated Honor connection attempt. The service never acts without an armed flow. */
internal class ZeehoCarLifeAutoFlow(private val now: () -> Long) {
    enum class Step { OPEN_WLAN, NEXT, CONFIRM, START, DONE }

    var step = Step.DONE
        private set
    private var deadline = 0L

    fun arm() {
        step = Step.OPEN_WLAN
        deadline = now() + 90_000
    }

    fun active(): Boolean {
        if (step == Step.DONE) return false
        if (now() >= deadline) { step = Step.DONE; return false }
        return true
    }

    fun advanced(expected: Step) {
        if (active() && step == expected) step = when (expected) {
            Step.OPEN_WLAN -> Step.NEXT
            Step.NEXT -> Step.CONFIRM
            Step.CONFIRM -> Step.START
            Step.START, Step.DONE -> Step.DONE
        }
    }

    fun cancel() { step = Step.DONE }
}
