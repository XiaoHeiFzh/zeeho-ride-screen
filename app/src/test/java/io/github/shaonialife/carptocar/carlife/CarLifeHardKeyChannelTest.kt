package io.github.shaonialife.carptocar.carlife

import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CarLifeHardKeyChannelTest {
    @Test
    fun `native back key is sent on touch socket`() {
        val client = CarLifeHuClient(log = {}, onVideoFrame = { _, _, _ -> })
        val commandSocket = ByteArrayOutputStream()
        val touchSocket = ByteArrayOutputStream()
        CarLifeHuClient::class.java.getDeclaredField("cmdOut").apply {
            isAccessible = true
            set(client, commandSocket)
        }
        CarLifeHuClient::class.java.getDeclaredField("touchOut").apply {
            isAccessible = true
            set(client, touchSocket)
        }
        (CarLifeHuClient::class.java.getDeclaredField("running").apply {
            isAccessible = true
        }.get(client) as AtomicBoolean).set(true)

        assertTrue(client.sendHardKeyCode(CarLifeProtocol.HardKey.BACK))
        assertArrayEquals(
            byteArrayOf(0, 2, 0, 0, 0, 6, -128, 8, 8, 14),
            touchSocket.toByteArray(),
        )
        assertEquals(0, commandSocket.size())
    }
}
