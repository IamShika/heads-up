package com.headsup.assistant

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vosk.Model

/** Runs the real speech model on short computer-made recordings. Needs tools/get_model.sh first. */
class HearingTest {
    private val book = Phrasebook()
    private var chunksRead = 0
    private val apps = listOf("Facebook", "Roblox", "Camera").map { AppEntry(it, it) }
    private val names = knownNames(apps, emptySet())

    /** Plays the recordings one after another, then reports that the microphone stopped. */
    private fun hearing(vararg names: String) = hearing(names.map { samples(it) }.fold(ShortArray(0)) { a, b -> a + b })

    /** From far away: much quieter, with the hiss of a real microphone. */
    private fun farAway(vararg names: String): Hearing {
        val hiss = java.util.Random(1)
        return hearing(names.flatMap { samples(it).toList() }.map { (it * 0.05 + hiss.nextGaussian() * 12).toInt().toShort() }.toShortArray())
    }

    private fun hearing(sound: ShortArray): Hearing {
        val chunks = (0 until sound.size / 1600).map { sound.copyOfRange(it * 1600, (it + 1) * 1600) }.iterator()
        return Hearing(model) { if (chunks.hasNext()) chunks.next().also { chunksRead++ } else null }
    }

    private fun samples(name: String): ShortArray {
        if (name == "silence") return ShortArray(16000 * 12)
        val bytes = javaClass.getResourceAsStream("/speech/$name.wav")!!.readBytes()
        val data = String(bytes, Charsets.ISO_8859_1).indexOf("data") + 8
        val shorts = ByteBuffer.wrap(bytes, data, bytes.size - data).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        return ShortArray(shorts.remaining()).also { shorts.get(it) }
    }

    @Test fun `wakes for heads up, also after other talk`() {
        assertTrue(hearing("wake").waitForWake())
        assertTrue(hearing("talk", "silence", "wake").waitForWake())
    }

    @Test fun `short words that only resemble heads up do not wake`() {
        for (word in listOf("whats", "os", "birds", "house")) assertFalse(word, hearing("not_wake_$word").waitForWake())
    }

    @Test fun `Thai words that sound like parts of it do not wake`() {
        for (word in listOf("head", "kham_sap", "pha_sap")) assertFalse(word, hearing("not_wake_$word").waitForWake())
    }

    @Test fun `a quiet voice works for waking, commands and scrolling`() {
        assertTrue(farAway("wake").waitForWake())
        assertTrue(farAway("wake_british").waitForWake())
        assertEquals(Heard.Do(Command.Home), farAway("go_home").hearCommand(book, names))
        assertEquals(Heard.Do(Command.Switch(Switchable.WIFI, false)), farAway("wifi_off").hearCommand(book, names))
        assertEquals(listOf(Command.ScrollDown), farAway("scroll_down").hearRemote(book, Mode.SCROLL))
    }

    @Test fun `louder hiss and quiet short words still do nothing`() {
        assertFalse(farAway("silence").waitForWake())
        assertEquals(Heard.Unknown, farAway("silence").hearCommand(book, names))
        for (word in listOf("whats", "os", "birds", "house")) assertFalse(word, farAway("not_wake_$word").waitForWake())
    }

    @Test fun `a voice that the model writes as it's up wakes, but not in the middle of a sentence`() {
        assertTrue(hearing("wake_like_its_up").waitForWake())
        assertFalse(hearing("not_wake_up_to_you").waitForWake())
    }

    @Test fun `heads up with a soft s wakes`() = assertTrue(hearing("wake_soft_s").waitForWake())

    @Test fun `a refused word does not hide the real heads up after it`() {
        assertTrue(hearing("wake_british").waitForWake())
        assertTrue(hearing("not_wake_whats", "not_wake_house", "silence", "wake").waitForWake())
    }

    @Test fun `short words do not end scroll mode`() =
        assertEquals(listOf(Command.ScrollDown), hearing("not_wake_house", "not_wake_whats", "silence", "scroll_down").hearRemote(book, Mode.SCROLL))

    @Test fun `does not wake for other talk or silence`() = assertFalse(hearing("talk", "silence", "nonsense").waitForWake())

    @Test fun `hears a command right after waking`() {
        val hearing = hearing("wake", "go_home", "silence") // A real microphone goes on after the last word.
        assertTrue(hearing.waitForWake())
        assertEquals(Heard.Do(Command.Home), hearing.hearCommand(book, names))
    }

    @Test fun `hears go back and timers`() {
        assertEquals(Heard.Do(Command.Back), hearing("go_back").hearCommand(book, names))
        assertEquals(Heard.Do(Command.Timer(300)), hearing("timer_five").hearCommand(book, names))
        assertEquals(Heard.Do(Command.Timer(5400)), hearing("timer_long").hearCommand(book, names))
    }

    @Test fun `hears the switches, mute and unmute`() {
        assertEquals(Heard.Do(Command.Switch(Switchable.WIFI, false)), hearing("wifi_off").hearCommand(book, names))
        assertEquals(Heard.Do(Command.Switch(Switchable.BLUETOOTH, null)), hearing("bluetooth").hearCommand(book, names))
        assertEquals(Heard.Do(Command.Switch(Switchable.FLASH, true)), hearing("flash_on").hearCommand(book, names))
        assertEquals(Heard.Do(Command.Mute(true)), hearing("mute").hearCommand(book, names))
        val last = hearing("unmute")
        assertEquals(last.lastWords, Heard.Do(Command.Mute(false)), last.hearCommand(book, names))
    }

    @Test fun `writes down an own phrase and hears it from then on`() {
        val phrase = hearing("music_time").hearPhrase()!!
        assertEquals("music time", phrase)
        val mine = Command.Run(listOf(Command.Home))
        val own = Phrasebook(listOf(Spoken("my1", "Music", listOf(phrase), mine)) + BUILT_IN)
        assertEquals(Heard.Do(mine), hearing("music_time").hearCommand(own, names))
        assertNull("silence is not a phrase", hearing("silence").hearPhrase())
    }

    @Test fun `remembers the words it heard, to show them in the app`() {
        val hearing = hearing("go_back")
        hearing.hearCommand(book, names)
        assertEquals("go back", hearing.lastWords)
    }

    @Test fun `hears a known app name`() =
        assertEquals(Heard.Do(Command.Open("facebook")), hearing("open_facebook").hearCommand(book, names))

    @Test fun `hears something for a strange app name`() {
        val heard = hearing("open_roblox").hearCommand(book, names)
        assertTrue("$heard", heard is Heard.Do && heard.command is Command.Open)
    }

    @Test fun `a learned name is heard straight away`() {
        val open = (hearing("open_roblox").hearCommand(book, names) as Heard.Do).command as Command.Open
        val again = hearing("open_roblox").hearCommand(book, knownNames(apps, setOf(open.heard)))
        assertEquals(Heard.Do(open), again)
    }

    @Test fun `gives up after five seconds of silence`() {
        assertEquals(Heard.Unknown, hearing("silence").hearCommand(book, names))
        assertEquals(50, chunksRead)
    }

    @Test fun `nonsense is not a command`() = assertEquals(Heard.Unknown, hearing("nonsense", "silence").hearCommand(book, names))

    @Test fun `stops at once when the microphone is taken`() = assertNull(hearing().hearCommand(book, names))

    @Test fun `hears a choice, gives up after ten seconds, and stops when the panel closes`() {
        assertEquals("two", hearing("two").hearChoice { true })
        chunksRead = 0
        assertNull(hearing("silence").hearChoice { true })
        assertEquals(100, chunksRead)
        assertNull(hearing("two").hearChoice { false })
    }

    @Test fun `other talk never picks an app`() {
        for (sound in listOf("wake", "talk", "nonsense", "go_home", "open_facebook"))
            assertNull(sound, hearing(sound, "silence").hearChoice { true })
    }

    @Test fun `scroll mode hears commands without heads up, one after another`() {
        val hearing = hearing("scroll_down", "silence", "scroll_up", "double_tap", "stop")
        assertEquals(listOf(Command.ScrollDown), hearing.hearRemote(book, Mode.SCROLL))
        assertEquals(listOf(Command.ScrollUp), hearing.hearRemote(book, Mode.SCROLL))
        assertEquals(listOf(Command.DoubleTap), hearing.hearRemote(book, Mode.SCROLL))
        assertEquals(listOf(Command.Stop), hearing.hearRemote(book, Mode.SCROLL))
        assertNull("microphone stopped", hearing.hearRemote(book, Mode.SCROLL))
    }

    @Test fun `cursor mode hears click`() =
        assertEquals(listOf(Command.Click), hearing("silence", "click", "silence").hearRemote(book, Mode.CURSOR))

    @Test fun `cursor mode ends when the cursor is switched off`() =
        assertNull(hearing("silence", "click").hearRemote(book, Mode.CURSOR, stillOn = { chunksRead < 10 }))

    @Test fun `scroll mode does both when said twice in one breath`() =
        assertEquals(listOf(Command.ScrollDown, Command.ScrollDown), hearing("scroll_twice").hearRemote(book, Mode.SCROLL))

    @Test fun `scroll mode ignores other talk and gives way to heads up`() {
        assertNull(hearing("talk", "nonsense", "go_home", "open_facebook", "silence").hearRemote(book, Mode.SCROLL))
        assertEquals(emptyList<Command>(), hearing("talk", "wake").hearRemote(book, Mode.SCROLL))
    }

    private companion object {
        val model by lazy { Model("src/main/assets/model-en-us") }
    }
}
