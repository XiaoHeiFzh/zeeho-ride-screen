package io.github.shaonialife.carptocar.zeeho

import java.io.File
import java.util.UUID

/** Private temporary export payload; its ID survives a document picker's activity recreation. */
class ZeehoPendingExport(private val root: File) {
    fun prepare(bytes: ByteArray): String {
        root.mkdirs()
        val id = UUID.randomUUID().toString()
        File(root, "$id.bin").writeBytes(bytes)
        return id
    }

    fun consume(id: String?): ByteArray? {
        if (id == null || !id.matches(Regex("[0-9a-f-]{36}"))) return null
        val file = File(root, "$id.bin")
        return if (file.isFile) try { file.readBytes() } finally { file.delete() } else null
    }

    fun prune(now: Long = System.currentTimeMillis()) {
        root.listFiles()?.filter { it.isFile && it.name.endsWith(".bin") && now - it.lastModified() > 86_400_000L }
            ?.forEach(File::delete)
    }
}
