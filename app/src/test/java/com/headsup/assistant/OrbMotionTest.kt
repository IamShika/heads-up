package com.headsup.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrbMotionTest {
    private val orb = OrbMotion()

    private fun run(seconds: Float, dawn: Float = 1f, heard: Boolean = false, loudness: Float = 0f, frame: Float = 1 / 60f) =
        repeat((seconds / frame).toInt()) { orb.step(dawn, heard, loudness, frame) }

    @Test fun `light rises after Start and stays`() {
        run(0.2f)
        assertTrue(orb.dawn in 0.01f..0.5f)
        run(4f)
        assertEquals(1f, orb.dawn, 0.01f)
    }

    @Test fun `an orb that is off comes to rest, so it uses no battery`() {
        run(3f, heard = true, loudness = 1f)
        assertFalse(orb.resting)
        run(6f, dawn = 0f)
        assertTrue(orb.resting)
    }

    @Test fun `a lit orb never rests`() {
        run(10f)
        assertFalse(orb.resting)
    }

    @Test fun `each heads up sends one wave`() {
        run(1f)
        assertEquals(1f, orb.burst, 0f)
        orb.step(1f, true, 0f, 1 / 60f)
        assertTrue(orb.burst < 0.1f)
        run(3f, heard = true)
        assertEquals(1f, orb.burst, 0f)
        assertEquals(1f, orb.heat, 0.01f)
    }

    @Test fun `the voice shows fast and fades slowly`() {
        run(0.15f, loudness = 1f)
        val loud = orb.voice
        assertTrue(loud > 0.7f)
        run(0.15f)
        assertTrue(orb.voice > 0.2f && orb.voice < loud)
    }

    @Test fun `a long pause between frames does not throw it off`() {
        orb.step(1f, true, 1f, 30f)
        for (value in listOf(orb.dawn, orb.heat, orb.voice, orb.burst)) assertTrue("$value", value in 0f..1f)
    }

    @Test fun `without animations it goes straight to the end`() {
        orb.jump(1f, true)
        assertEquals(listOf(1f, 1f, 0f, 1f), listOf(orb.dawn, orb.heat, orb.voice, orb.burst))
    }

    @Test fun `loudness runs from a quiet room to a loud voice`() {
        assertEquals(0f, loudness(ShortArray(1600)), 0f)
        assertEquals(0f, loudness(ShortArray(1600) { 100 }), 0f)
        assertTrue(loudness(ShortArray(1600) { 1500 }) in 0.4f..0.8f)
        assertEquals(1f, loudness(ShortArray(1600) { Short.MAX_VALUE }), 0f)
    }

    @Test fun `the light tells what the service does`() {
        assertEquals(0f, dawnFor(null), 0f)
        assertEquals(1f, dawnFor(ListenService.READY), 0f)
        assertTrue(dawnFor("Resting while the phone is locked") in 0.1f..0.6f)
    }
}
