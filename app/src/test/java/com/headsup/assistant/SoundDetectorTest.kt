package com.headsup.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundDetectorTest {
    private val detector = SoundDetector()
    private fun chunk(level: Int) = ShortArray(1600) { if (it % 2 == 0) level.toShort() else (-level).toShort() }
    private fun passed(level: Int, times: Int) = (1..times).sumOf { detector.accept(chunk(level)).size }

    @Test fun `silence and faint noise are skipped`() {
        assertEquals(0, passed(level = 0, times = 50))
        assertEquals(0, passed(level = 50, times = 50))
    }

    @Test fun `a quiet voice gets through, but the same level as a steady noise is dropped within two seconds`() {
        assertTrue(passed(level = 100, times = 1) > 0)
        passed(level = 100, times = 20)
        assertEquals(0, passed(level = 100, times = 20))
    }

    @Test fun `sound brings the half second before it, in order`() {
        val quiet = List(8) { chunk(20) }
        quiet.forEach { detector.accept(it) }
        val loud = chunk(3000)
        val out = detector.accept(loud)
        assertEquals(6, out.size)
        assertSame(quiet[3], out.first())
        assertSame(loud, out.last())
    }

    @Test fun `continues for one second after the sound ends, without repeats`() {
        passed(level = 20, times = 10)
        detector.accept(chunk(3000))
        assertEquals(10, passed(level = 20, times = 30))
    }

    @Test fun `a steady hum stops being heard within five seconds`() {
        passed(level = 20, times = 10)
        passed(level = 1000, times = 50)
        assertEquals(0, passed(level = 1000, times = 20))
    }

    @Test fun `a voice is still heard over a steady hum`() {
        passed(level = 500, times = 60)
        assertTrue(detector.accept(chunk(3000)).isNotEmpty())
    }
}
