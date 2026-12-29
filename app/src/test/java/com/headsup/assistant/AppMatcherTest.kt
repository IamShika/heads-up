package com.headsup.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppMatcherTest {
    private fun app(label: String, id: String = label) = AppEntry(label, "pkg.$id")
    private val phone = listOf("TikTok", "YouTube", "YouTube Music", "Camera", "CapCut", "Capital", "Chrome",
        "Settings", "Spotify", "WhatsApp", "Zoom", "Sea", "Facebook", "Messenger").map { app(it) }

    private fun assertSure(label: String, heard: String) =
        assertEquals("heard '$heard'", Match.Sure(app(label)), matchApp(heard, phone))

    @Test fun `split or misspelled names open the right app`() {
        assertSure("TikTok", "tick tock")
        assertSure("YouTube", "you tube")
        assertSure("CapCut", "cap cut")
        assertSure("Camera", "camera")
        assertSure("Facebook", "face book")
    }

    @Test fun `exact name wins even when another app sounds the same`() {
        val apps = listOf(app("Kamera"), app("Camera"))
        assertEquals(Match.Sure(app("Camera")), matchApp("camera", apps))
    }

    @Test fun `no close name gives three choices and never opens one`() {
        val match = matchApp("purple elephant", phone)
        assertEquals(3, (match as Match.Unsure).top.size)
    }

    @Test fun `short sounds alone are not enough to open an app`() =
        assertTrue(matchApp("so", phone) is Match.Unsure)

    @Test fun `closest name is offered first`() =
        assertEquals("Spotify", (matchApp("spot a fly", phone) as Match.Unsure).top.first().label)

    @Test fun `fewer than three apps gives them all`() =
        assertEquals(2, (matchApp("purple elephant", phone.take(2)) as Match.Unsure).top.size)

    @Test fun `two apps with the same name are never guessed`() {
        val clones = listOf(app("WhatsApp", "one"), app("WhatsApp", "two"))
        assertEquals(clones, (matchApp("whatsapp", clones) as Match.Unsure).top)
    }

    @Test fun `no apps or a name made only of symbols does not crash`() {
        assertEquals(Match.Unsure(emptyList()), matchApp("camera", emptyList()))
        assertTrue(matchApp("camera", listOf(app("★"))) is Match.Unsure)
    }

    @Test fun `words the speech test really heard for Roblox find it`() {
        val apps = phone + app("Roblox")
        assertEquals(Match.Sure(app("Roblox")), matchApp("rob locks", apps))
        assertEquals("Roblox", (matchApp("roadblocks", apps) as Match.Unsure).top.first().label)
    }

    @Test fun `closest ranks every app`() {
        val ranked = closest("cap cut", phone)
        assertEquals("CapCut", ranked.first().label)
        assertEquals(phone.size, ranked.size)
    }

    @Test fun `a learned pick opens straight away`() =
        assertEquals(Match.Sure(app("CapCut")), chooseApp("purple elephant", phone, learned = app("CapCut")))

    @Test fun `without a learned pick the closest name decides`() =
        assertEquals(Match.Sure(app("CapCut")), chooseApp("cap cut", phone, learned = null))

    @Test fun `teaching camera to mean Canva still lets you reach Camera`() {
        val canva = app("Canva")
        val match = chooseApp("camera", phone + canva, learned = canva) as Match.Unsure
        assertEquals(listOf(canva, app("Camera")), match.top.take(2))
        assertEquals(3, match.top.size)
    }

    @Test fun `a pick between two apps with the same name is not asked again`() {
        val twins = listOf(app("YouTube", "official"), app("YouTube", "other"))
        assertTrue(chooseApp("you tube", twins, learned = null) is Match.Unsure)
        assertEquals(Match.Sure(twins[1]), chooseApp("you tube", twins, learned = twins[1]))
    }
}
