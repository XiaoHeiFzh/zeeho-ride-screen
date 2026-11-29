package io.github.shaonialife.carptocar.zeeho

/** A small, serial touch gesture for the CarLife canvas. This is scrolling, not focus navigation. */
class ZeehoRemoteActions(
    private val touch: (Int, Int, Boolean) -> Boolean,
    private val pause: (Long) -> Unit = Thread::sleep,
) {
    enum class Action { PREVIOUS, CONFIRM, NEXT }

    fun perform(action: Action): Boolean {
        val x = ZeehoSourceController.TOUCH_CANVAS_WIDTH / 2
        val middle = ZeehoSourceController.TOUCH_CANVAS_HEIGHT / 2
        val start = when (action) {
            Action.PREVIOUS -> middle - 80
            Action.CONFIRM -> middle
            Action.NEXT -> middle + 80
        }
        val end = when (action) {
            Action.PREVIOUS -> middle + 80
            Action.CONFIRM -> middle
            Action.NEXT -> middle - 80
        }
        if (!touch(x, start, true)) return false
        var complete = false
        try {
            if (action == Action.CONFIRM) {
                pause(45)
            } else {
                for (step in 1..4) {
                    pause(20)
                    if (!touch(x, start + (end - start) * step / 4, true)) return false
                }
            }
            complete = true
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } finally {
            if (!touch(x, end, false)) complete = false
        }
        return complete
    }
}
