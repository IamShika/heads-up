package com.headsup.assistant

import kotlin.math.hypot

/** The place of a button on the screen, in pixels. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val middle get() = Point((left + right) / 2f, (top + bottom) / 2f)
    val area get() = (right - left).toLong() * (bottom - top)

    fun contains(other: Box) = left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom

    /** How far a place is outside. 0 means inside. */
    fun distance(at: Point): Float =
        hypot(maxOf(left - at.x, 0f, at.x - right), maxOf(top - at.y, 0f, at.y - bottom))
}

/** Icons, buttons and list rows. Bigger things, such as videos and maps, are better clicked freely. */
fun Box.isButtonSize(screenWidth: Int, screenHeight: Int) =
    right - left > 8 && bottom - top > 8 && area < screenWidth.toLong() * screenHeight / 7

/** One window on the screen and the buttons in it. */
class WindowButtons(val area: Box, val isApp: Boolean, val buttons: List<Box>)

/**
 * The buttons that can be touched, given the windows from the top one down. Phones also have invisible system windows
 * over the whole screen, so a system window hides what is under it only if it has buttons itself.
 */
fun reachable(windows: List<WindowButtons>): List<Box> {
    val above = mutableListOf<Box>()
    return windows.flatMap { window ->
        window.buttons.filter { button -> above.none { it.distance(button.middle) == 0f } }
            .also { if (window.isApp || window.buttons.isNotEmpty()) above += window.area }
    }.distinct()
}

/**
 * The button the cursor should hold on to, or null if none is within [reach].
 * It keeps the button it has [now] until the cursor clearly leaves it, so a shaking head does not jump between two.
 */
fun snapTo(at: Point, boxes: List<Box>, now: Box?, reach: Float): Box? {
    val best = boxes.filter { it.distance(at) <= reach }.minWithOrNull(compareBy({ it.distance(at) }, { it.area })) ?: return null
    if (now == null || now !in boxes || now == best) return best
    val buttonInside = now.contains(best) && best.distance(at) == 0f
    return if (buttonInside || now.distance(at) > reach * HOLD) best else now
}

private const val HOLD = 0.75f
