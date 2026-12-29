package com.headsup.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class SetupTest {
    private val none = Access(mic = false, actions = false)
    private val mic = Access(mic = true, actions = false)
    private val actions = Access(mic = false, actions = true)
    private val both = Access(mic = true, actions = true)

    @Test fun `it starts at the first thing that is missing`() {
        assertEquals(Setup.HEAR, firstStep(none))
        assertEquals(Setup.HEAR, firstStep(actions))
        assertEquals(Setup.ACT, firstStep(mic))
        assertEquals(Setup.WAKE, firstStep(both))
    }

    @Test fun `allowing something moves on by itself`() {
        assertEquals(Setup.ACT, nextStep(Setup.HEAR, none, mic))
        assertEquals(Setup.WAKE, nextStep(Setup.ACT, mic, both))
        assertEquals(Setup.WAKE, nextStep(Setup.HEAR, actions, both))
    }

    @Test fun `nothing moves while the user reads a step again`() {
        assertEquals(Setup.HEAR, nextStep(Setup.HEAR, both, both))
        assertEquals(Setup.ACT, nextStep(Setup.ACT, both, both))
    }

    @Test fun `it goes back when access was taken away`() {
        assertEquals(Setup.ACT, nextStep(Setup.WAKE, both, mic))
        assertEquals(Setup.HEAR, nextStep(Setup.WAKE, both, none))
    }
}
