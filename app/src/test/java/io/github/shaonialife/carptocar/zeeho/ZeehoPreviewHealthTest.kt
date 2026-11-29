package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ZeehoPreviewHealthTest {
    @Test fun `decode failure is visible until explicit retry`() {
        val health = ZeehoPreviewHealth()
        health.fail("手机遥控预览失败：CodecException")
        assertEquals("手机遥控预览失败：CodecException", health.error)
        health.retry()
        assertNull(health.error)
    }
}
