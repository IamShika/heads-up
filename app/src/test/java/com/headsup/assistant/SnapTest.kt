package com.headsup.assistant

import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapTest {
    // A home screen: icons of 150 pixels with gaps of 100, reach 100.
    private val icons = (0 until 4).flatMap { row -> (0 until 4).map { column ->
        Box(column * 250 + 50, row * 250 + 50, column * 250 + 200, row * 250 + 200) } }
    private fun snap(x: Int, y: Int, now: Box? = null, boxes: List<Box> = icons) = snapTo(Point(x.toFloat(), y.toFloat()), boxes, now, 100f)

    @Test fun `snaps to the icon under or near the cursor`() {
        assertEquals(icons[0], snap(100, 100))
        assertEquals("a little beside it", icons[0], snap(215, 100))
        assertEquals(icons[1], snap(270, 100))
        assertNull("far from everything", snap(1500, 1500))
    }

    @Test fun `a shaking head between two icons stays on one`() {
        val random = Random(3)
        var now: Box? = snap(200, 100)
        var changes = 0
        repeat(300) {
            val next = snap(225 + (random.nextGaussian() * 12).toInt(), 100, now)
            if (next != now) changes++
            now = next
        }
        assertEquals(0, changes)
    }

    @Test fun `a real move leaves the icon`() = assertEquals(icons[1], snap(330, 100, now = icons[0]))

    @Test fun `a small button inside a row wins over the row`() {
        val row = Box(0, 0, 1000, 200)
        val button = Box(800, 50, 900, 150)
        assertEquals(button, snap(850, 100, now = row, boxes = listOf(row, button)))
        assertEquals(row, snap(300, 100, boxes = listOf(row, button)))
    }

    @Test fun `an icon that is gone is not kept`() = assertNull(snap(100, 100, now = icons[0], boxes = emptyList()))

    @Test fun `only things of button size are useful`() {
        assertTrue(Box(0, 0, 150, 150).isButtonSize(1080, 2400))
        assertTrue("a wide list row", Box(0, 0, 1080, 200).isButtonSize(1080, 2400))
        assertTrue("a video is clicked freely", !Box(0, 0, 1080, 700).isButtonSize(1080, 2400))
        assertTrue("nothing to see", !Box(5, 5, 5, 60).isButtonSize(1080, 2400))
    }

    @Test fun `buttons under a floating window are left out, but an empty system window hides nothing`() {
        val screen = Box(0, 0, 1000, 2000)
        val floating = Box(300, 100, 1000, 900)
        val inFloating = Box(400, 200, 500, 300)
        val hidden = Box(600, 400, 700, 500)
        val open = Box(50, 1500, 150, 1600)
        val windows = listOf(
            WindowButtons(screen, isApp = false, emptyList()),
            WindowButtons(floating, isApp = true, listOf(inFloating)),
            WindowButtons(screen, isApp = true, listOf(hidden, open)),
        )
        assertEquals(listOf(inFloating, open), reachable(windows))
        val shade = WindowButtons(screen, isApp = false, listOf(Box(0, 0, 100, 100)))
        assertEquals("the open notification shade does hide the app", shade.buttons, reachable(listOf(shade) + windows))
    }
}
