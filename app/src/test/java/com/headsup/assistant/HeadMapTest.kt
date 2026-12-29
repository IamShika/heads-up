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

    private fun Calibration.look(head: Point?, from: Long, millis: Int): Long {
        var time = from
        while (time < from + millis) { add(head, time); time += 33 }
        return time
    }

    @Test fun `calibration walks through all five dots, then works`() {
        val calibration = Calibration()
        var time = 0L
        val seen = mutableListOf<Point>()
        while (calibration.dot != null && time < 60_000) {
            val dot = calibration.dot!!
            if (seen.lastOrNull() != dot) seen += dot
            time = calibration.look(headFor(dot), time, 33)
        }
        assertEquals(CALIBRATION_DOTS, seen)
        assertTrue("took $time ms", time in 4_000..15_000)
        assertNear(Point(0.3f, 0.4f), calibration.result()!!.toScreen(headFor(Point(0.3f, 0.4f))))
    }

    @Test fun `a slightly shaking head can still calibrate`() {
        val random = Random(5)
        val calibration = Calibration()
        var time = 0L
        while (calibration.dot != null && time < 60_000) {
            val head = headFor(calibration.dot!!)
            calibration.add(Point(head.x + 0.008f * random.nextGaussian().toFloat(), head.y + 0.008f * random.nextGaussian().toFloat()), time)
            time += 33
        }
        assertTrue("took $time ms", time < 15_000)
        assertNear(Point(0.8f, 0.8f), calibration.result()!!.toScreen(headFor(Point(0.8f, 0.8f))), 0.04f)
    }

    @Test fun `the ring fills only while the head is still, and starts again when it moves`() {
        val calibration = Calibration()
        var time = calibration.look(headFor(calibration.dot!!), 0, 1200)
        assertTrue("filling: ${calibration.progress}", calibration.progress > 0.1f)
        time = calibration.look(headFor(Point(0.9f, 0.9f)), time, 66)
        assertEquals(0f, calibration.progress, 0.05f)
        for (i in 0 until 60) time = calibration.look(headFor(Point(if (i % 4 < 2) 0.2f else 0.8f, 0.5f)), time, 33)
        assertEquals("a moving head never counts", CALIBRATION_DOTS[0], calibration.dot)
    }

    @Test fun `still looking at the last dot does not count for the next one`() {
        val calibration = Calibration()
        var time = 0L
        while (calibration.dot == CALIBRATION_DOTS[0]) time = calibration.look(headFor(CALIBRATION_DOTS[0]), time, 33)
        calibration.look(headFor(CALIBRATION_DOTS[0]), time, 4000)
        assertEquals(CALIBRATION_DOTS[1], calibration.dot)
        assertEquals(0f, calibration.progress, 0f)
    }

    @Test fun `shows where the nose points as soon as one dot is done`() {
        val calibration = Calibration()
        assertNull("nothing known yet", calibration.pointer(headFor(Point(0.5f, 0.5f))))
        var time = 0L
        while (calibration.dot != CALIBRATION_DOTS[2]) time = calibration.look(headFor(calibration.dot!!), time, 33)
        assertNear(Point(0.7f, 0.3f), calibration.pointer(headFor(Point(0.7f, 0.3f)))!!, 0.12f)
    }

    @Test fun `a hidden face starts the same dot again`() {
        val calibration = Calibration()
        val time = calibration.look(headFor(calibration.dot!!), 0, 1300)
        calibration.add(null, time)
        assertEquals(0f, calibration.progress, 0f)
        assertEquals(CALIBRATION_DOTS[0], calibration.dot)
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
