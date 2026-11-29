package io.github.shaonialife.carptocar.zeeho

import java.io.File
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Small redacted connection logs, written off the video thread. */
class ZeehoSessionLogStore(
    private val root: File,
    private val now: () -> Long = System::currentTimeMillis,
    private val maxSessions: Int = 20,
    private val maxAgeMillis: Long = 7 * 86_400_000L,
    private val maxBytes: Long = 5 * 1024 * 1024L,
) : AutoCloseable {
    data class Session(val id: String, val startedAtMillis: Long, val bytes: Long)

    private val io = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "zeeho-session-logs").apply { isDaemon = true }
    }
    @Volatile private var activeId: String? = null

    @Synchronized fun begin(label: String): String {
        val id = "${now()}-${UUID.randomUUID()}"
        activeId = id
        val line = "${now()} [会话] 开始 ${redact(label)}\n"
        io.execute { root.mkdirs(); writeBounded(file(id), line); prune() }
        return id
    }

    @Synchronized fun append(stage: String, message: String) {
        val id = activeId ?: return
        val line = "${now()} [${redact(stage)}] ${redact(message).take(4096)}\n"
        io.execute { writeBounded(file(id), line); prune() }
    }

    @Synchronized fun end() {
        val id = activeId ?: return
        activeId = null
        val line = "${now()} [会话] 结束\n"
        io.execute { writeBounded(file(id), line); prune() }
    }

    fun list(): List<Session> = io.submit<List<Session>> {
        prune()
        files().mapNotNull(::summary).sortedByDescending { it.startedAtMillis }
    }.get()

    fun read(id: String, stage: String? = null): String = io.submit<String> {
        prune()
        if (!id.matches(Regex("[0-9]+-[0-9a-f-]{36}"))) return@submit ""
        val target = file(id)
        if (!target.isFile) return@submit ""
        target.useLines { lines -> lines.filter { stage == null || it.contains(" [$stage] ") }.joinToString("\n") }
    }.get()

    fun flush() { io.submit {}.get(10, TimeUnit.SECONDS) }

    override fun close() { flush(); io.shutdown() }

    private fun file(id: String) = File(root, "$id.log")
    private fun files() = root.listFiles { candidate -> candidate.isFile && candidate.name.endsWith(".log") }
        ?.toList() ?: emptyList()
    private fun summary(file: File): Session? {
        val id = file.name.removeSuffix(".log")
        val started = id.substringBefore('-').toLongOrNull() ?: return null
        return Session(id, started, file.length())
    }

    private fun writeBounded(file: File, line: String) {
        val bytes = line.toByteArray(Charsets.UTF_8)
        if (file.length() + bytes.size > maxBytes) return
        file.appendBytes(bytes)
    }

    private fun prune() {
        val current = activeId
        val sorted = files().mapNotNull { file -> summary(file)?.let { it to file } }
            .sortedWith(compareBy<Pair<Session, File>> { it.first.startedAtMillis }.thenBy { it.first.id })
            .toMutableList()
        val cutoff = now() - maxAgeMillis
        sorted.filter { it.first.startedAtMillis < cutoff && it.first.id != current }.forEach {
            it.second.delete(); sorted.remove(it)
        }
        while ((sorted.size > maxSessions || sorted.sumOf { it.first.bytes } > maxBytes) && sorted.size > 1) {
            val oldest = sorted.firstOrNull { it.first.id != current } ?: break
            oldest.second.delete(); sorted.remove(oldest)
        }
    }

    companion object {
        fun redact(message: String): String = message
            .replace(Regex("""(?i)(?:["'])?\b(password|pwd|token|ssid|huid|passphrase)\b(?:["'])?\s*[:=：]\s*(?:"[^"]*"|'[^']*'|[^,;\r\n}]+)"""), "\$1=[隐藏]")
            .replace(Regex("(?i)(?:[0-9a-f]{2}[:-]){5}[0-9a-f]{2}"), "[MAC]")
            .replace(Regex("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b"), "[IP]")
            .replace(Regex("""(?i)(?<![a-z0-9])(?:[0-9a-f]{0,4}:){2,}[0-9a-f]{0,4}(?:%[a-z0-9]+)?(?![a-z0-9])"""), "[IP]")
    }
}
