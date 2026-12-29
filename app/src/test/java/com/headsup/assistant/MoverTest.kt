package com.headsup.assistant

import java.util.Random
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoverTest {
    private var time = 0L

    /** Moves the head evenly from one place to another and returns where the cursor ends. */
    private fun Mover.turn(from: Point, to: Point, millis: Int): Point {
        var at = Point(0f, 0f)
        for (i in 0..millis / 33) {
            val share = i * 33f / millis
            at = next(Point(from.x + (to.x - from.x) * share, from.y + (to.y - from.y) * share), time)
            time += 33
        }
        return at
    }
    private val middle = Point(0.5f, 0.5f)

    @Test fun `starts in the middle, wherever the head points`() =
        assertEquals(middle, Mover(1f).next(Point(0.9f, 0.1f), 0))

    @Test fun `slow moves are for aiming, quick moves for travelling`() {
        val slow = Mover(1f).turn(middle, Point(0.7f, 0.5f), 1000).x - 0.5f
        val quick = Mover(1f).turn(middle, Point(0.7f, 0.5f), 150).x - 0.5f
        assertTrue("slow $slow", slow in 0.04f..0.11f)
        assertTrue("quick $quick", quick in 0.15f..0.21f)
    }

    @Test fun `a slow sway of the head does not move the cursor`() {
        val end = Mover(1f).turn(middle, Point(0.75f, 0.6f), 10_000)
        assertTrue("drifted to $end", abs(end.x - 0.5f) < 0.01f && abs(end.y - 0.5f) < 0.01f)
    }

    @Test fun `camera noise does not make the cursor wander`() {
        val random = Random(2)
        val smoother = Smoother()
        val mover = Mover(1f)
        var furthest = 0f
        repeat(900) {
            val raw = Point(0.5f + 0.015f * random.nextGaussian().toFloat(), 0.5f + 0.015f * random.nextGaussian().toFloat())
            val at = mover.next(smoother.next(raw, time), time)
            time += 33
            furthest = maxOf(furthest, abs(at.x - 0.5f), abs(at.y - 0.5f))
        }
        assertTrue("wandered $furthest", furthest < 0.03f)
    }

    @Test fun `turning past the edge and back lines the cursor up again, like a mouse`() {
        val mover = Mover(1f)
        assertEquals(1f, mover.turn(middle, Point(1.8f, 0.5f), 600).x, 0f)
        assertTrue(mover.turn(Point(1.8f, 0.5f), Point(1.6f, 0.5f), 150).x < 0.9f)
    }

    @Test fun `a face that was lost does not make the cursor jump when it comes back`() {
        val mover = Mover(1f)
        val before = mover.turn(middle, Point(0.7f, 0.5f), 200)
        mover.lift()
        assertEquals(before, mover.next(Point(0.1f, 0.9f), time))
    }

    @Test fun `half the speed moves half as far`() {
        val full = Mover(1f).turn(middle, Point(0.7f, 0.5f), 400).x - 0.5f
        val half = Mover(0.5f).turn(middle, Point(0.7f, 0.5f), 400).x - 0.5f
        assertEquals(full / 2, half, 0.005f)
    }
}
