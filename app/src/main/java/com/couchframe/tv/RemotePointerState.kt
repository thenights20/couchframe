package com.couchframe.tv

/** Coordinates are independent of screen size and only move on explicit remote input. */
internal class RemotePointerState {
    enum class Direction { LEFT, RIGHT, UP, DOWN }
    var x = 0.5f
        private set
    var y = 0.5f
        private set
    private var armed: Int? = null

    fun move(direction: Direction, repeat: Int) {
        val step = when { repeat >= 8 -> .07f; repeat >= 3 -> .04f; else -> .022f }
        when (direction) {
            Direction.LEFT -> x = (x - step).coerceIn(.005f, .995f)
            Direction.RIGHT -> x = (x + step).coerceIn(.005f, .995f)
            Direction.UP -> y = (y - step).coerceIn(.005f, .995f)
            Direction.DOWN -> y = (y + step).coerceIn(.005f, .995f)
        }
    }

    fun down(key: Int, repeat: Int) { if (repeat == 0 && armed == null) armed = key }
    fun up(key: Int, canceled: Boolean): Boolean {
        if (armed != key) return false
        armed = null
        return !canceled
    }
    fun cancel() { armed = null }
    fun reset() { x = .5f; y = .5f; cancel() }
}
