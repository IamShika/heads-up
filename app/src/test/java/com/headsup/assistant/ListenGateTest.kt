package com.headsup.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenGateTest {
    @Test fun `listens only when the screen is on and nobody else needs the microphone`() {
        assertEquals(Gate.LISTEN, gate(MicState(screenOn = true, inCall = false, otherAppRecording = false)))
        assertEquals(Gate.PAUSED_OTHER_APP, gate(MicState(screenOn = true, inCall = true, otherAppRecording = false)))
        assertEquals(Gate.PAUSED_OTHER_APP, gate(MicState(screenOn = true, inCall = false, otherAppRecording = true)))
        assertEquals(Gate.OFF_SCREEN, gate(MicState(screenOn = false, inCall = false, otherAppRecording = false)))
        assertEquals(Gate.OFF_SCREEN, gate(MicState(screenOn = false, inCall = true, otherAppRecording = true)))
    }

    @Test fun `our own recording is not another app`() {
        assertFalse(othersRecording(emptyList(), ownSession = 7))
        assertFalse(othersRecording(listOf(7), ownSession = 7))
        assertTrue(othersRecording(listOf(7, 9), ownSession = 7))
        assertTrue(othersRecording(listOf(9), ownSession = null))
    }

    @Test fun `quiet sound gets louder, loud sound does not get distorted, and silence stays silent`() {
        fun tone(size: Int) = ShortArray(1600) { (size * kotlin.math.sin(it / 5.0)).toInt().toShort() }
        val quiet = Volume()
        assertTrue(rms(quiet.even(tone(150))) > 1200)
        val loud = Volume()
        loud.even(tone(30_000))
        assertTrue(rms(loud.even(tone(30_000))) in 2500.0..3500.0)
        assertEquals(0.0, rms(Volume().even(ShortArray(1600))), 0.0)
        // After a loud word, the pause behind it is not blown up at once.
        assertTrue(rms(loud.even(tone(30))) < 100)
    }
}
