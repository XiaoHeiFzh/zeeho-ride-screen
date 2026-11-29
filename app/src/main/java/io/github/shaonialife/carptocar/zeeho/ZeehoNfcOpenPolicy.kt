package io.github.shaonialife.carptocar.zeeho

internal class ZeehoNfcOpenPolicy {
    private var fieldSince = -1L
    private var lastOpenAt = Long.MIN_VALUE

    fun onFieldChanged(present: Boolean, nowMillis: Long): Boolean {
        if (present) {
            if (fieldSince < 0L) fieldSince = nowMillis
            return false
        }
        val started = fieldSince
        fieldSince = -1L
        if (started < 0L || nowMillis - started !in 0L..MAX_FIELD_MILLIS) return false
        if (lastOpenAt != Long.MIN_VALUE && nowMillis - lastOpenAt < COOLDOWN_MILLIS) return false
        lastOpenAt = nowMillis
        return true
    }

    private companion object {
        const val MAX_FIELD_MILLIS = 30_000L
        const val COOLDOWN_MILLIS = 30_000L
    }
}
