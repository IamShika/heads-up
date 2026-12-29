package com.headsup.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandTest {
    private val book = Phrasebook()
    private fun parseCommand(text: String, mode: Mode = Mode.COMMAND) = book.parse(text, mode)

    @Test fun `every way of asking for a screenshot works`() {
        for (said in listOf("screenshot", "screen shot", "take a screenshot", "take a screen shot", "take screenshot"))
            assertEquals(said, Command.Screenshot, parseCommand(said))
    }

    @Test fun `fixed phrases give their command`() {
        assertEquals(Command.Back, parseCommand("go back"))
        assertEquals(Command.Home, parseCommand("go home"))
        assertEquals(Command.ScrollDown, parseCommand("scroll down"))
        assertEquals(Command.ScrollUp, parseCommand("scroll up"))
        assertEquals(Command.WrongApp, parseCommand("wrong app"))
        assertEquals(Command.DoubleTap, parseCommand("double tap"))
        assertEquals(Command.Stop, parseCommand("stop"))
    }

    @Test fun `back and home also work alone`() {
        assertEquals(Command.Back, parseCommand("back"))
        assertEquals(Command.Home, parseCommand("home"))
    }

    @Test fun `timers understand seconds, minutes, hours and mixes`() {
        val expected = mapOf(
            "set timer for five minutes" to 300,
            "set a timer for one minute" to 60,
            "set timer for a minute" to 60,
            "set timer for forty five seconds" to 45,
            "set timer for an hour" to 3600,
            "set timer for half an hour" to 1800,
            "set a timer for one hour and thirty minutes" to 5400,
            "set timer for two hours fifteen minutes" to 8100,
            "set timer for twenty four hours" to 86400,
        )
        for ((said, seconds) in expected) assertEquals(said, Command.Timer(seconds), parseCommand(said))
    }

    @Test fun `unclear timers are refused, never guessed`() {
        for (said in listOf("set timer for", "set timer for five", "set timer for minutes", "set timer for five go minutes",
            "set timer for five five minutes", "set timer for twenty twenty minutes", "set timer for five ten minutes",
            "set timer for half", "set timer for thirty hours", "set timer for five minutes five"))
            assertNull(said, parseCommand(said))
    }

    @Test fun `timer length is shown in words`() {
        assertEquals("5 minutes", timerText(300))
        assertEquals("1 hour 30 minutes", timerText(5400))
        assertEquals("1 minute 1 second", timerText(61))
    }

    @Test fun `lock, stop timer and cursor`() {
        for (said in listOf("lock", "lock screen", "lock the screen")) assertEquals(said, Command.Lock, parseCommand(said))
        for (said in listOf("timer stop", "stop timer", "stop the timer")) assertEquals(said, Command.StopTimer, parseCommand(said))
        assertEquals(Command.Cursor, parseCommand("cursor"))
    }

    @Test fun `pop opens an app in a floating window`() {
        assertEquals(Command.Open("cap cut", floating = true), parseCommand("pop cap cut"))
        assertNull(parseCommand("pop"))
    }

    @Test fun `the cursor has its own short words`() {
        val expected = mapOf("up" to Command.ScrollUp, "down" to Command.ScrollDown, "click" to Command.Click, "slower" to Command.Slower,
            "faster" to Command.Faster, "exit" to Command.Exit, "go back" to Command.Back, "scroll down" to Command.ScrollDown)
        for ((said, command) in expected) assertEquals(said, command, parseCommand(said, Mode.CURSOR))
        assertNull("only while the cursor is on", parseCommand("click"))
        assertNull("not while the cursor is on", parseCommand("lock", Mode.CURSOR))
    }

    @Test fun `every phrase that is listened for is a real command`() {
        for (mode in Mode.entries) for (phrase in book.phrases(mode)) assertTrue("$mode $phrase", parseCommand(phrase, mode) != null)
    }

    @Test fun `wifi, bluetooth and flash switch alone, or listen to on and off`() {
        for ((said, what) in mapOf("wifi" to Switchable.WIFI, "why fi" to Switchable.WIFI, "blue tooth" to Switchable.BLUETOOTH, "flash" to Switchable.FLASH)) {
            assertEquals(said, Command.Switch(what, null), parseCommand(said))
            assertEquals(said, Command.Switch(what, true), parseCommand("$said on"))
            assertEquals(said, Command.Switch(what, false), parseCommand("$said off"))
        }
    }

    @Test fun `mute and unmute are never mixed up`() {
        assertEquals(Command.Mute(true), parseCommand("mute"))
        for (said in listOf("unmute", "un mute", "on mute", "an mute", "and mute")) assertEquals(said, Command.Mute(false), parseCommand(said))
    }

    @Test fun `open keeps the app words`() = assertEquals(Command.Open("cap cut"), parseCommand("open cap cut"))

    @Test fun `the before an app name is dropped`() =
        assertEquals(Command.Open("calculator"), parseCommand("open the calculator"))

    @Test fun `case and extra spaces do not matter`() =
        assertEquals(Command.Open("cap cut"), parseCommand("  Open  Cap   Cut "))

    @Test fun `anything else is not a command`() {
        for (said in listOf("", "open", "hello there", "opening night", "do not go back"))
            assertNull(said, parseCommand(said))
    }
}
