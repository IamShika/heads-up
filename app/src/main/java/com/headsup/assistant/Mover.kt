package com.headsup.assistant

import kotlin.math.hypot

/**
 * Moves the cursor like a mouse: it follows how the head moves, not where it points. Slow moves count less, for aiming.
 * Very slow ones do not count at all, because a head is never quite still. Pushing past an edge lines the cursor up again.
 */
class Mover(private val speed: Float, start: Point = Point(0.5f, 0.5f)) {
    var place = start
        private set
    private var last: Point? = null
    private var lastTime = 0L

    /** [head] is where the nose points, in screens. It may be outside 0 to 1. */
    fun next(head: Point, timeMs: Long): Point {
        last?.let {
            val x = head.x - it.x
            val y = head.y - it.y
            val seconds = ((timeMs - lastTime) / 1000f).coerceAtLeast(0.001f)
            val share = speed * share(hypot(x, y) / seconds)
            place = Point((place.x + x * share).coerceIn(0f, 1f), (place.y + y * share).coerceIn(0f, 1f))
        }
        last = head
        lastTime = timeMs
        return place
    }

    /** The face was lost. Wherever it comes back, the cursor stays, like a mouse that was lifted. */
    fun lift() { last = null }

    // shortcut: chosen from simulated heads, adjust after trying on a real phone.
    private fun share(screensPerSecond: Float) = when {
        screensPerSecond < SWAY -> 0f
        screensPerSecond < AIM -> 0.5f * (screensPerSecond - SWAY) / (AIM - SWAY)
        screensPerSecond < TRAVEL -> 0.5f + 0.5f * (screensPerSecond - AIM) / (TRAVEL - AIM)
        else -> 1f
    }

    private companion object {
        const val SWAY = 0.03f
        const val AIM = 0.3f
        const val TRAVEL = 1.2f
    }
}
