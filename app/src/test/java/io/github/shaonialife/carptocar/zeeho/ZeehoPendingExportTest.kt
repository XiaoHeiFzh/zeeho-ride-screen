package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ZeehoPendingExportTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun `prepared export survives activity recreation and is deleted after use`() {
        val root = folder.newFolder()
        val id = ZeehoPendingExport(root).prepare(byteArrayOf(1, 2, 3))
        val recreated = ZeehoPendingExport(root)
        assertArrayEquals(byteArrayOf(1, 2, 3), recreated.consume(id))
        assertFalse(root.listFiles().orEmpty().any { it.name == "$id.bin" })
    }
}
