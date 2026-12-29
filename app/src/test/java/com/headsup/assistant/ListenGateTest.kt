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

    @Test fun `pauses inside a bank app, and rests first when locked`() {
        val inBank = MicState(screenOn = true, inCall = false, otherAppRecording = false, bankOpen = true)
        assertEquals(Gate.PAUSED_BANK, gate(inBank))
        assertEquals(Gate.OFF_SCREEN, gate(inBank.copy(screenOn = false)))
        assertEquals(Gate.LISTEN, gate(inBank.copy(bankOpen = false)))
    }

    @Test fun `our own recording is not another app`() {
        assertFalse(othersRecording(emptyList(), ownSession = 7))
        assertFalse(othersRecording(listOf(7), ownSession = 7))
        assertTrue(othersRecording(listOf(7, 9), ownSession = 7))
        assertTrue(othersRecording(listOf(9), ownSession = null))
    }
}
