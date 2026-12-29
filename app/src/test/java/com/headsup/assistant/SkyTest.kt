package com.headsup.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkyTest {
    private val flight = Flight()

    @Test fun `stars stretch while the page moves and are round again after it stops`() {
        var y = 0f
        repeat(20) { y += 40; flight.step(y, 1 / 60f) }
        assertTrue("${flight.speed}", flight.speed > 1500)
        repeat(60) { flight.step(y, 1 / 60f) }
        assertEquals(0f, flight.speed, 1f)
    }

    @Test fun `scrolling back stretches them the other way`() {
        var y = 5000f
        flight.step(y, 1f)
        repeat(60) { flight.step(y, 1 / 60f) }
        repeat(20) { y -= 40; flight.step(y, 1 / 60f) }
        assertTrue(flight.speed < -1500)
    }

    @Test fun `two pictures at the same moment do no harm`() {
        flight.step(0f, 0f)
        flight.step(300f, 0f)
        assertTrue(flight.speed.isFinite())
    }

    @Test fun `a star that leaves the sky comes back on the other side`() {
        for (moved in listOf(-10_000f, -1f, 0f, 500f, 99_999f)) assertTrue(wrap(100f - moved, 1000f) in 0f..1000f)
        assertEquals(900f, wrap(-100f, 1000f), 0f)
    }
}
