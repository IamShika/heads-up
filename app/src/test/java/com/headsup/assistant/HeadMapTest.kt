package com.headsup.assistant

import java.util.Random
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadMapTest {
    /** A made-up person: turns the head 0.3 for the full width, 0.2 for the height, mirrored, slightly tilted. */
    private fun headFor(screen: Point) = Point(0.05f - 0.3f * (screen.x - 0.5f) + 0.02f * screen.y, -0.2f + 0.2f * (screen.y - 0.5f))
    private val map = HeadMap.fit(CALIBRATION_DOTS.map { headFor(it) to it })!!

    private fun assertNear(expected: Point, actual: Point, within: Float = 0.01f) =
        assertTrue("$expected but was $actual", abs(expected.x - actual.x) < within && abs(expected.y - actual.y) < within)

    @Test fun `after calibration the cursor goes where the nose points`() {
        for (spot in listOf(Point(0.5f, 0.5f), Point(0.2f, 0.7f), Point(0.95f, 0.05f))) assertNear(spot, map.toScreen(headFor(spot)))
    }

    @Test fun `not moving the head cannot be calibrated`() {
        assertNull(HeadMap.fit(CALIBRATION_DOTS.map { Point(0.1f, 0.1f) to it }))
        assertNull("only sideways", HeadMap.fit(CALIBRATION_DOTS.map { Point(0.3f * it.x, 0f) to it }))
    }

    @Test fun `looking at the wrong places is refused`() {
        val heads = CALIBRATION_DOTS.map(::headFor)
        assertNull(HeadMap.fit(listOf(heads[1], heads[0], heads[4], heads[2], heads[3]).zip(CALIBRATION_DOTS)))
    }

    @Test fun `reset puts the cursor in the middle for the way the head is held now`() {
        val now = headFor(Point(0.8f, 0.3f))
        assertNear(Point(0.5f, 0.5f), map.centredAt(now).toScreen(now))
    }

    @Test fun `is saved and loaded, and broken text is ignored`() {
        assertNear(map.toScreen(Point(0.1f, -0.1f)), HeadMap.fromText(map.toText())!!.toScreen(Point(0.1f, -0.1f)), 0.0001f)
        assertNull(HeadMap.fromText("1 2 three"))
        assertNull(HeadMap.fromText(null))
    }

    @Test fun `calibration walks through all five dots, then works`() {
        val calibration = Calibration()
        var time = 0L
        val seen = mutableListOf<Point>()
        while (calibration.dot != null && time < 60_000) {
            val dot = calibration.dot!!
            if (seen.lastOrNull() != dot) seen += dot
            calibration.add(headFor(dot), time)
            time += 33
        }
        assertEquals(CALIBRATION_DOTS, seen)
        assertTrue("took $time ms", time in 5_000..15_000)
        assertNear(Point(0.3f, 0.4f), calibration.result()!!.toScreen(headFor(Point(0.3f, 0.4f))))
    }

    @Test fun `a hidden face starts the same dot again`() {
        val calibration = Calibration()
        for (t in 0L..1500L step 33) calibration.add(headFor(calibration.dot!!), t)
        val dot = calibration.dot
        calibration.add(null, 1533)
        for (t in 1566L..2500L step 33) calibration.add(headFor(dot!!), t)
        assertEquals(dot, calibration.dot)
        assertNull("not finished", calibration.result())
    }

    @Test fun `smoothing calms a still head but follows a real move`() {
        val random = Random(1)
        val smoother = Smoother()
        var shake = 0f
        for (i in 0 until 90) {
            val out = smoother.next(Point(0.5f + 0.01f * random.nextGaussian().toFloat(), 0.5f), i * 33L)
            if (i > 45) shake = maxOf(shake, abs(out.x - 0.5f))
        }
        assertTrue("shake $shake", shake < 0.012f)
        var out = Point(0f, 0f)
        for (i in 90 until 105) out = smoother.next(Point(0.9f, 0.5f), i * 33L)
        assertTrue("after half a second at ${out.x}", out.x > 0.87f)
    }

    @Test fun `click aims where the cursor was before the word was said`() {
        val trail = Trail()
        assertNull(trail.at(0))
        for (t in 0L..5000L step 33) trail.add(Point(t / 5000f, 0.5f), t)
        assertEquals(3800 / 5000f, trail.at(3800)!!.x, 0.01f)
        assertEquals("too long ago gives the oldest known place", 2000 / 5000f, trail.at(0)!!.x, 0.02f)
    }

    @Test fun `camera pictures are turned upright`() {
        // 3 wide, 2 high, with 1 extra byte at the end of each row, as cameras often send.
        val picture = byteArrayOf(1, 2, 3, 99, 4, 5, 6, 99)
        fun turned(degrees: Int) = uprightGray(picture, 4, 3, 2, degrees).map { it and 0xFF }
        assertEquals(listOf(1, 2, 3, 4, 5, 6), turned(0))
        assertEquals(listOf(4, 1, 5, 2, 6, 3), turned(90))
        assertEquals(listOf(6, 5, 4, 3, 2, 1), turned(180))
        assertEquals(listOf(3, 6, 2, 5, 1, 4), turned(270))
        assertNotNull(turned(270))
    }
}
