package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ZeehoPresentedOutputTest {
    private fun snapshot(id: String) = ZeehoOutputController.Snapshot(
        ZeehoOutputController.Phase.SENDING, "已发送", 3,
        ZeehoFramePolicy.Path.PASSTHROUGH, false, 0, ZeehoVideoSize(1024, 480), id)

    @Test fun `displayed A cannot confirm newly started B before refresh`() {
        val presented = ZeehoPresentedOutput()
        presented.present(snapshot("A"))
        assertNull(presented.confirmableId(snapshot("B")))
        presented.present(snapshot("B"))
        assertEquals("B", presented.confirmableId(snapshot("B")))
    }
}
