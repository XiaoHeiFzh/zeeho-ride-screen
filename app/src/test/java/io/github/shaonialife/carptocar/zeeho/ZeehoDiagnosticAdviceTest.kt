package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertTrue
import org.junit.Test

class ZeehoDiagnosticAdviceTest {
    @Test fun `port conflict advice explains what to close before retry`() {
        val advice = ZeehoDiagnosticAdvice.forFailure("仪表通信端口仍被占用")
        assertTrue(advice.contains("桥接"))
        assertTrue(advice.contains("重新连接"))
    }

    @Test fun `system pairing fallback tells user that output resumes automatically`() {
        val advice = ZeehoDiagnosticAdvice.forFailure("请在系统 WLAN 直连中连接已记住的仪表")
        assertTrue(advice.contains("打开系统 WLAN 直连"))
        assertTrue(advice.contains("自动继续"))
    }
}
