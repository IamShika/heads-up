package com.headsup.assistant

import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PhrasebookTest {
    private var file = mapOf<String, String>()
    private val store = CommandStore({ file }, { file = it })
    private val steps = listOf(Command.Launch("com.music/x.Main", floating = false), Command.Wait, Command.MediaKey(85), Command.Touch(0.25f, 0.5f, hold = true))
    private val mine = Spoken("my1", "Music time", listOf("music time"), Command.Run(steps))
    private fun words(text: String) = text.split(" ").mapIndexed { i, w -> Word(w, i + 1.0) }
    private fun renamed(id: String, vararg phrases: String) = Phrasebook(BUILT_IN.map { if (it.id == id) it.copy(phrases = phrases.toList()) else it })

    @Test fun `an own command is saved with all its steps`() {
        store.put(mine)
        assertEquals(mine, store.all().first())
        assertEquals(Command.Run(steps), Phrasebook(store.all()).parse("music time"))
        store.remove("my1")
        assertEquals(BUILT_IN, store.all())
    }

    @Test fun `every action can be saved and read again`() {
        for (action in ACTIONS) assertEquals(action.id, action.command, stepFromText(stepToText(action.command)))
        assertEquals("ids are unique", ACTIONS.size, ACTIONS.distinctBy { it.id }.size)
        assertEquals("actions are unique", ACTIONS.size, ACTIONS.distinctBy { it.command }.size)
    }

    @Test fun `a built in command takes new words and can go back`() {
        val back = BUILT_IN.first { it.id == "back" }
        store.put(back.copy(name = "Return", phrases = listOf("return")))
        val book = Phrasebook(store.all())
        assertEquals(Command.Back, book.parse("return"))
        assertEquals(Command.Back, book.parse("return", Mode.CURSOR))
        assertNull(book.parse("go back"))
        assertTrue(store.isChanged("back"))
        store.remove("back")
        assertEquals(Command.Back, Phrasebook(store.all()).parse("go back"))
    }

    @Test fun `damaged and unknown entries do not break the others`() {
        store.put(mine)
        file = file + ("my2" to "{oops") + ("back" to "[]") + ("my3" to """{"name":"New","phrases":["new thing"],"steps":["from the future","home","tap|9|9","open|"]}""")
        assertEquals(listOf("my3", "my1"), store.all().filter { it.isOwn }.map { it.id })
        assertEquals(Command.Run(listOf(Command.Home)), store.all().first().command)
        assertEquals(BUILT_IN.first { it.id == "back" }, store.all().first { it.id == "back" })
    }

    @Test fun `new words for open and timers work with names and times`() {
        val open = renamed("open", "start up", "launch")
        assertEquals(Command.Open("cap cut"), open.parse("start up cap cut"))
        assertEquals(Heard.Do(Command.Open("cap cut")), open.interpret(words("start up cap cut"), setOf("cap cut")))
        assertEquals(Heard.UnclearName(2.0, "start up"), open.interpret(words("start up [unk]"), setOf("cap cut")))
        assertNull(open.parse("open cap cut"))
        assertTrue(open.commandGrammar(setOf("cap cut")).contains("\"launch cap cut\""))
        assertEquals(Command.Timer(300), renamed("timer", "wake me in").parse("wake me in five minutes"))
    }

    @Test fun `an own phrase may begin with open`() {
        val book = Phrasebook(listOf(mine.copy(phrases = listOf("open sesame"))) + BUILT_IN)
        assertEquals(Heard.Do(Command.Run(steps)), book.interpret(words("open sesame"), emptySet()))
    }

    @Test fun `without words a command is off`() = assertNull(renamed("lock").parse("lock"))

    @Test fun `words that cannot work are explained`() {
        val book = Phrasebook(listOf(mine) + BUILT_IN)
        val knows = { word: String -> word != "gojo" }
        assertNull(book.problem("Party  time", "my2", knows))
        assertNull("its own words are fine", book.problem("music time", "my1", knows))
        assertNull("a word with a stand-in is fine", book.problem("unmute now", "my2", knows))
        for ((said, part) in mapOf("" to "first", "timer 5" to "numbers", "heads up friend" to "wake phrase", "go gojo" to "gojo",
            "music time" to "Music time", "why fi on" to "Wi-Fi", "open" to "Open an app", "go home" to "Go home"))
            assertTrue(said, book.problem(said, "my2", knows)!!.contains(part))
        assertNull("click is free outside the cursor", book.problem("click", "my2", knows))
        assertNotNull("but not inside", book.problem("click", "exit", knows))
    }

    @Test fun `the word list is read from the real speech model`() {
        val known = Vocabulary.read(File("src/main/assets/model-en-us/graph/Gr.fst").inputStream())
        for (word in listOf("music", "time", "flash", "don't")) assertTrue(word, word in known)
        for (word in listOf("unmute", "gojo", "tiktok", "")) assertFalse(word, word in known)
        // Every built in word must be one the model can hear, itself or through a stand-in.
        for (spoken in BUILT_IN) for (word in spoken.phrases.flatMap { it.split(" ") })
            assertTrue(word, word in known || SOUNDS_LIKE[word].orEmpty().any { it.split(" ").all(known::contains) })
    }

    @Test fun `a file that is not a speech model is refused`() {
        for (bytes in listOf(ByteArray(0), ByteArray(9000), ByteArray(9000) { 7 })) assertThrows(IOException::class.java) { Vocabulary.read(ByteArrayInputStream(bytes)) }
    }
}
