package io.github.shaonialife.carptocar.zeeho

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZeehoRemoteActionsTest {
    @Test fun nextScrollsUpAndPreviousScrollsDown() {
        val events = mutableListOf<Triple<Int, Int, Boolean>>()
        val remote = ZeehoRemoteActions({ x, y, down -> events.add(Triple(x, y, down)); true }, {})
        assertTrue(remote.perform(ZeehoRemoteActions.Action.NEXT))
        assertEquals(Triple(512, 320, true), events.first())
        assertEquals(Triple(512, 160, false), events.last())
        events.clear()
        assertTrue(remote.perform(ZeehoRemoteActions.Action.PREVIOUS))
        assertEquals(Triple(512, 160, true), events.first())
        assertEquals(Triple(512, 320, false), events.last())
    }

    @Test fun confirmTapsCenterAndFailedDownDoesNotContinue() {
        val events = mutableListOf<Triple<Int, Int, Boolean>>()
        val remote = ZeehoRemoteActions({ x, y, down -> events.add(Triple(x, y, down)); true }, {})
        assertTrue(remote.perform(ZeehoRemoteActions.Action.CONFIRM))
        assertEquals(listOf(Triple(512, 240, true), Triple(512, 240, false)), events)
        events.clear()
        assertFalse(ZeehoRemoteActions({ x, y, down -> events.add(Triple(x, y, down)); false }, {})
            .perform(ZeehoRemoteActions.Action.NEXT))
        assertEquals(1, events.size)
    }

    @Test fun interruptedGestureStillReleasesTouch() {
        val events = mutableListOf<Boolean>()
        val remote = ZeehoRemoteActions({ _, _, down -> events.add(down); true },
            { throw InterruptedException() })
        assertFalse(remote.perform(ZeehoRemoteActions.Action.NEXT))
        assertEquals(false, events.last())
    }
}
