package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeehoCarLifeReturnGateTest {
    @Test fun `returns only after continuous live video on Honor entry`() {
        val gate = ZeehoCarLifeReturnGate()
        assertFalse(gate.ready(10_000, true, false, 0, 0, 0))
        assertFalse(gate.ready(11_000, true, true, 20, 100, 10_900))
        assertFalse(gate.ready(12_000, false, true, 20, 120, 11_900))
        assertFalse(gate.ready(13_000, true, true, 20, 140, 12_900))
        assertTrue(gate.ready(14_500, true, true, 20, 170, 14_400))
    }
}
