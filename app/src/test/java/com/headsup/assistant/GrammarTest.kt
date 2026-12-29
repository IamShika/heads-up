package com.headsup.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GrammarTest {
    private val names = setOf("cap cut")
    private fun words(text: String) = text.split(" ").mapIndexed { i, w -> Word(w, i + 1.0) }

    @Test fun `joined names are listened for both ways`() {
        assertEquals(setOf("tik tok", "tiktok"), spokenForms("TikTok"))
        assertEquals(setOf("youtube music", "you tube music", "youtubemusic"), spokenForms("YouTube Music"))
        assertEquals(setOf("camera"), spokenForms("Camera"))
    }

    @Test fun `symbols are dropped and names without English letters are left out`() {
        assertEquals(setOf("don't starve"), spokenForms("Don't Starve!") - "don'tstarve")
        assertEquals(emptySet<String>(), spokenForms("ช้อปปี้"))
        assertEquals(emptySet<String>(), spokenForms("★ \"\\"))
    }

    @Test fun `word list holds commands, apps, learned words and the unknown marker`() {
        val grammar = commandGrammar(knownNames(listOf(AppEntry("CapCut", "x")), setOf("blocks")))
        for (phrase in listOf("go home", "screenshot", "wrong app", "open", "open cap cut", "open blocks", "[unk]"))
            assertTrue(phrase, grammar.contains("\"$phrase\""))
    }

    @Test fun `every fixed phrase in the word list is a real command`() {
        for (phrase in FIXED_PHRASES) assertNotNull(phrase, parseCommand(phrase))
    }

    @Test fun `noise around a command is ignored`() {
        assertEquals(Heard.Do(Command.Home), interpret(words("[unk] go home [unk]"), names))
        assertEquals(Heard.Do(Command.Open("cap cut")), interpret(words("[unk] open cap cut"), names))
    }

    @Test fun `an unknown app name is heard again from right after open`() {
        assertEquals(Heard.UnclearName(1.0), interpret(words("open [unk]"), names))
        assertEquals(Heard.UnclearName(1.0), interpret(words("open"), names))
        assertEquals(Heard.UnclearName(2.0), interpret(words("[unk] open cap [unk]"), names))
    }

    @Test fun `pop works like open for known and unknown names`() {
        assertEquals(Heard.Do(Command.Open("cap cut", floating = true)), interpret(words("pop cap cut"), names))
        assertEquals(Heard.UnclearName(1.0, "pop"), interpret(words("pop [unk]"), names))
        assertTrue(commandGrammar(names).contains("\"pop cap cut\""))
    }

    @Test fun `words mixed from two phrases are not trusted as a name`() =
        assertEquals(Heard.UnclearName(1.0), interpret(words("open wrong cut"), names))

    @Test fun `anything else is unknown`() {
        assertEquals(Heard.Unknown, interpret(emptyList(), names))
        assertEquals(Heard.Unknown, interpret(words("[unk]"), names))
        assertEquals(Heard.Unknown, interpret(words("go [unk] home"), names))
    }
}
