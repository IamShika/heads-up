package com.headsup.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LearnedNamesTest {
    private val capCut = AppEntry("CapCut", "com.capcut/.Main")
    private val capital = AppEntry("Capital", "com.capital/.Main")
    private val apps = listOf(capCut, capital)
    private var stored = mapOf<String, String>()
    private fun names() = LearnedNames({ stored }, { stored = it })

    @Test fun `a pick is remembered after a restart`() {
        names().learn("cup cat", capCut)
        assertEquals(capCut, names().find("cup cat", apps))
    }

    @Test fun `case and spaces do not matter`() {
        names().learn("cup cat", capCut)
        assertEquals(capCut, names().find("Cup  Cat ", apps))
    }

    @Test fun `a new pick replaces the old one`() {
        val names = names()
        names.learn("cup cat", capital)
        names.learn("cup cat", capCut)
        assertEquals(capCut, names.find("cup cat", apps))
        assertEquals(1, names.all().size)
    }

    @Test fun `forget removes one pick for good and keeps the others`() {
        val names = names()
        names.learn("cup cat", capCut)
        names.learn("the capital", capital)
        names.forget("cup cat")
        assertNull(names().find("cup cat", apps))
        assertEquals(capital, names().find("the capital", apps))
    }

    @Test fun `a removed app is ignored but comes back if installed again`() {
        val names = names()
        names.learn("cup cat", capCut)
        assertNull(names.find("cup cat", listOf(capital)))
        assertEquals(capCut, names.find("cup cat", apps))
    }

    @Test fun `unknown words find nothing`() = assertNull(names().find("camera", apps))

    @Test fun `a name deleted on one screen is not brought back by another`() {
        names().learn("cup cat", capCut)
        val service = names()
        val setupScreen = names()
        setupScreen.forget("cup cat")
        service.learn("the capital", capital)
        assertEquals(setOf("the capital"), stored.keys)
    }
}
