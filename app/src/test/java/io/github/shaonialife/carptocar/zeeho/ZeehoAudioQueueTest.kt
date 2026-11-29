package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ZeehoAudioQueueTest {
    @Test fun overflowDropsOldPcmAndKeepsTheLatestAudio() {
        val queue = ZeehoAudioQueue(250)
        fun chunk(value: Byte) = ZeehoAudioChunk(ByteArray(3_840) { value }, 48_000, 1)
        queue.offer(chunk(1))
        queue.offer(chunk(2))
        queue.offer(chunk(3))
        queue.offer(chunk(4))
        queue.offer(chunk(5))
        queue.offer(chunk(6))
        queue.offer(chunk(7))
        assertEquals(1, queue.droppedChunks)
        assertEquals(2.toByte(), queue.poll()?.data?.first())
        assertEquals(7.toByte(), generateSequence { queue.poll() }.last().data.first())
        assertNull(queue.poll())
    }
}
