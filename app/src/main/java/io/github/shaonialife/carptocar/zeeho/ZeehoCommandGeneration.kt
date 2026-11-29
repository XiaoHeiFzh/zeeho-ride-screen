package io.github.shaonialife.carptocar.zeeho

/** Serializes user intent across deferred service actions. */
class ZeehoCommandGeneration {
    private var value = 0L
    private var starting = false
    val sourceStarting: Boolean @Synchronized get() = starting
    @Synchronized fun next(): Long {
        starting = false
        return ++value
    }
    @Synchronized fun isCurrent(ticket: Long): Boolean = ticket == value
    @Synchronized fun beginSourceStart(): Long {
        val ticket = next()
        starting = true
        return ticket
    }
    @Synchronized fun completeSourceStart(ticket: Long) {
        if (ticket == value) starting = false
    }
}
