package com.couchframe.tv

import org.junit.Assert.*
import org.junit.Test

class RemotePointerStateTest {
    @Test fun startsCenteredAndResets() {
        val state = RemotePointerState()
        assertEquals(.5f, state.x, .0001f)
        assertEquals(.5f, state.y, .0001f)
        state.move(RemotePointerState.Direction.DOWN, 0)
        state.down(23, 0)
        state.reset()
        assertEquals(.5f, state.y, .0001f)
        assertFalse(state.up(23, false))
    }
    @Test fun acceleratedMovementClamps() {
        val state = RemotePointerState()
        state.move(RemotePointerState.Direction.RIGHT, 0)
        val slow = state.x - .5f
        val before = state.x
        state.move(RemotePointerState.Direction.RIGHT, 8)
        assertTrue(state.x - before > slow)
        repeat(100) { state.move(RemotePointerState.Direction.RIGHT, 8); state.move(RemotePointerState.Direction.UP, 8) }
        assertEquals(.995f, state.x, .0001f)
        assertEquals(.005f, state.y, .0001f)
        repeat(100) { state.move(RemotePointerState.Direction.LEFT, 8); state.move(RemotePointerState.Direction.DOWN, 8) }
        assertEquals(.005f, state.x, .0001f)
        assertEquals(.995f, state.y, .0001f)
    }
    @Test fun oneTapOnlyOnMatchingUncanceledRelease() {
        val state = RemotePointerState()
        state.down(23, 0); state.down(23, 10)
        assertFalse(state.up(66, false))
        assertTrue(state.up(23, false))
        assertFalse(state.up(23, false))
        state.down(23, 1)
        assertFalse(state.up(23, false))
        state.down(23, 0)
        assertFalse(state.up(23, true))
        state.down(23, 0); state.cancel()
        assertFalse(state.up(23, false))
    }
}
