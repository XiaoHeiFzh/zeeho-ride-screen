package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeehoTimelineTest {
    @Test fun `technical connection events become a short readable timeline`() {
        val text = """
            1795443000000 [源端] 取流会话 1 开始，等待本机 CarLife+ 画面
            1795443001000 [仪表端] 会话 a · WAIT_WIFI · 正在搜索已记住的仪表
            1795443002000 [仪表端] 会话 a · PXC_HANDSHAKE · 正在与仪表建立 PXC 会话
            1795443003000 [仪表端] 会话 a · SENDING · 已向仪表发送视频帧
            1795443004000 [仪表端] 会话 a 自动重连第 1 次：SocketException
        """.trimIndent()
        val events = ZeehoTimeline.recent(text, 5)
        assertEquals(5, events.size)
        assertTrue(events.any { it.label.contains("自动恢复") })
        assertFalse(events.any { it.label.contains("SocketException") })
    }

    @Test fun `repeated progress updates do not crowd out useful events`() {
        val events = ZeehoTimeline.recent("""
            1795443000000 [仪表端] WAIT_WIFI · 正在检查群组
            1795443001000 [仪表端] WAIT_WIFI · 正在扫描
            1795443002000 [仪表端] SENDING · 开始出帧
        """.trimIndent(), 6)
        assertEquals(2, events.size)
    }

    @Test fun `app switch and reconnect remain visible without heartbeat noise`() {
        val events = ZeehoTimeline.recent("""
            1795443000000 [界面] 首页 离开前台；源=VIDEO_RECEIVING/300帧；仪表=SENDING/200帧
            1795443015000 [后台] 连接仍在运行；源=VIDEO_RECEIVING/600帧；仪表=SENDING/500帧
            1795443016000 [仪表端] 会话 a 自动重连第 1 次：SocketException
            1795443016001 [仪表端] 重连现场：源=STALE/600帧；网络丢失=false
        """.trimIndent(), 12)
        assertEquals(3, events.size)
        assertEquals("首页 离开前台", events[0].label)
        assertTrue(events[1].label.contains("自动恢复"))
        assertTrue(events[2].label.contains("断开时"))
    }
}
