package com.headsup.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommandTest {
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
