package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertEquals
import org.junit.Test

class ZeehoNotificationStateTest {
    @Test fun `background notification names the actual stage`() {
        assertEquals("正在连接仪表网络", ZeehoNotificationState.label(
            ZeehoOutputController.Phase.WAIT_WIFI, false, false))
        assertEquals("等待 CarLife+ 画面", ZeehoNotificationState.label(
            ZeehoOutputController.Phase.WAIT_SOURCE, false, true))
        assertEquals("车联画面输出到仪表中", ZeehoNotificationState.label(
            ZeehoOutputController.Phase.SENDING, false, true))
        assertEquals("仪表测试图输出中", ZeehoNotificationState.label(
            ZeehoOutputController.Phase.SENDING, true, false))
    }
}
