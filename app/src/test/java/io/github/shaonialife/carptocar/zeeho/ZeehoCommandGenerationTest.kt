package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeehoCommandGenerationTest {
    @Test fun `new ride invalidates delayed cleanup from previous end`() {
        val commands = ZeehoCommandGeneration()
        val end = commands.next()
        val ride = commands.next()
        assertFalse(commands.isCurrent(end))
        assertTrue(commands.isCurrent(ride))
    }

    @Test fun `end invalidates delayed source start`() {
        val commands = ZeehoCommandGeneration()
        val start = commands.next()
        commands.next()
        assertFalse(commands.isCurrent(start))
    }

    @Test fun `superseding a pending source start clears busy state`() {
        val commands = ZeehoCommandGeneration()
        val start = commands.beginSourceStart()
        assertTrue(commands.sourceStarting)
        commands.next()
        commands.completeSourceStart(start)
        assertFalse(commands.sourceStarting)
    }
}
