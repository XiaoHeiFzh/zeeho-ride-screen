package io.github.shaonialife.carptocar.zeeho

internal data class ZeehoAudioChunk(val data: ByteArray, val rate: Int, val channels: Int) {
    val durationMs: Int = ((data.size.toLong() * 1_000) /
        (rate.coerceAtLeast(1).toLong() * channels.coerceIn(1, 2) * 2)).coerceAtLeast(1).toInt()
}

/** Audio age is bounded, so a stalled Bluetooth route never plays seconds-old directions. */
internal class ZeehoAudioQueue(private val maxDurationMs: Int) {
    private val monitor = java.lang.Object()
    private val chunks = ArrayDeque<ZeehoAudioChunk>()
    private var queuedMs = 0
    private var closed = false
    @Volatile var droppedChunks = 0
        private set

    fun bufferedMillis(): Int = synchronized(monitor) { queuedMs }

    fun offer(chunk: ZeehoAudioChunk): Boolean = synchronized(monitor) {
        if (closed) return@synchronized false
        if (chunk.durationMs > maxDurationMs) {
            droppedChunks++
            return@synchronized false
        }
        while (queuedMs + chunk.durationMs > maxDurationMs && chunks.isNotEmpty()) {
            queuedMs -= chunks.removeFirst().durationMs
            droppedChunks++
        }
        chunks.addLast(chunk)
        queuedMs += chunk.durationMs
        monitor.notifyAll()
        true
    }

    fun poll(): ZeehoAudioChunk? = synchronized(monitor) {
        if (chunks.isEmpty()) null else chunks.removeFirst().also { queuedMs -= it.durationMs }
    }

    fun take(): ZeehoAudioChunk? = synchronized(monitor) {
        while (!closed && chunks.isEmpty()) monitor.wait()
        if (closed) null else chunks.removeFirst().also { queuedMs -= it.durationMs }
    }

    fun clear() = synchronized(monitor) { chunks.clear(); queuedMs = 0 }

    fun close() = synchronized(monitor) { closed = true; clear(); monitor.notifyAll() }
}
