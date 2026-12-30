package com.headsup.assistant

import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer

/**
 * Turns microphone sound into words. [read] gives the next 100 ms of sound,
 * or null when the microphone must stop.
 */
class Hearing(private val model: Model, private val read: () -> ShortArray?) {
    private val volume = Volume()

    /** The next sound at an even volume. The detector needs the raw sound instead, or silence would look loud. */
    private fun listen(): ShortArray? = read()?.let(volume::even)

    /** Waits for "heads up". Returns false if the microphone had to stop first. */
    fun waitForWake(): Boolean = recognizer(grammar(listOf(WAKE_PHRASE))).use { recognizer ->
        val detector = SoundDetector()
        val recent = ArrayDeque<ShortArray>()
        var hearing = false
        while (true) {
            val sound = detector.accept(read() ?: return false)
            if (sound.isEmpty() && hearing) {
                recognizer.reset()
                recent.clear()
            }
            hearing = sound.isNotEmpty()
            for (chunk in sound.map(volume::even)) {
                recent.keep(chunk)
                if (WAKE_PHRASE !in recognizer.hear(chunk)) continue
                if (reallyWake(recent) ?: return false) return true
                recognizer.reset()
                recent.clear()
            }
        }
        @Suppress("UNREACHABLE_CODE") false
    }

    private fun ArrayDeque<ShortArray>.keep(chunk: ShortArray) {
        addLast(chunk)
        if (size > LOOK_BACK) removeFirst()
    }

    /**
     * The wake listener knows only one phrase, so it bends short words like "what's" or "os" into it.
     * This listens to the same sound again with similar words to choose from. Null means the microphone had to stop.
     * The rule was measured with 50 computer voices, see docs/decisions.md.
     */
    private fun reallyWake(recent: ArrayDeque<ShortArray>): Boolean? {
        repeat(MORE_SOUND) { recent.keep(listen() ?: return null) }
        val words = recognizer(grammar(listOf(WAKE_PHRASE) + SIMILAR)).use { recognizer ->
            recent.flatMap { if (recognizer.acceptWaveForm(it, it.size)) sureWordsIn(recognizer.result) else emptyList() } + sureWordsIn(recognizer.finalResult)
        }
        for (i in 1..words.lastIndex) {
            val before = words[i - 1].first
            // People do say "it's up to you", so a doubtful form counts only if nothing follows it.
            if (words[i].first == "up" && (before in HEADS || before in DOUBTFUL && i == words.lastIndex)) return true
        }
        // In noise, only the "up" may be left of the real phrase. "Head" alone is not enough: it is a word, and เห็ด sounds the same.
        return words.none { it.second >= SURE } && words.any { it.first == "up" }
    }

    /** What was heard last, for the setup screen. */
    var lastWords = ""
        private set

    /** Listens for one command. Returns null if the microphone had to stop. */
    fun hearCommand(book: Phrasebook, names: Set<String>): Heard? {
        val sound = mutableListOf<ShortArray>()
        val heard = recognizer(book.commandGrammar(names)).use { recognizer ->
            var words = emptyList<Word>()
            while (words.all { it.text == UNKNOWN_WORD }) {
                val chunk = listen() ?: return null
                sound += chunk
                if (recognizer.acceptWaveForm(chunk, chunk.size)) {
                    words = wordsIn(recognizer.result)
                } else if (sound.size >= MAX_COMMAND || (sound.size >= COMMAND_WINDOW && recognizer.nothingYet())) {
                    words = wordsIn(recognizer.finalResult)
                    break
                }
            }
            lastWords = words.joinToString(" ") { it.text }.replace(UNKNOWN_WORD, "…")
            book.interpret(words, names)
        }
        if (heard !is Heard.UnclearName) return heard
        val name = hearAnything(sound, (heard.fromSeconds * SAMPLE_RATE).toInt())
        lastWords = "${heard.opener} $name"
        return book.parse(lastWords)?.let { Heard.Do(it) } ?: Heard.Unknown
    }

    /**
     * Listens for "one", "two", "three" or "none" while the panel is open.
     * The pick is remembered, so only a finished answer with nothing else in it counts.
     */
    fun hearChoice(stillOpen: () -> Boolean): String? = recognizer(grammar(CHOICES)).use { recognizer ->
        repeat(CHOICE_WINDOW) {
            if (!stillOpen()) return null
            val chunk = listen() ?: return null
            if (recognizer.acceptWaveForm(chunk, chunk.size)) textIn(recognizer.result).takeIf { it in CHOICES }?.let { return it }
        }
        textIn(recognizer.finalResult).takeIf { it in CHOICES }
    }

    /**
     * Scroll and cursor mode: waits for the next commands, with no time limit and no "heads up" needed.
     * An empty list means "heads up" was said. Null means the microphone or the mode itself had to stop.
     */
    fun hearRemote(book: Phrasebook, mode: Mode, stillOn: () -> Boolean = { true }): List<Command>? =
        recognizer(grammar(book.phrases(mode) + WAKE_PHRASE)).use { recognizer ->
        val detector = SoundDetector()
        val recent = ArrayDeque<ShortArray>()
        var hearing = false
        while (true) {
            if (!stillOn()) return null
            val sound = detector.accept(read() ?: return null)
            val texts = mutableListOf<String>()
            for (chunk in sound.map(volume::even)) {
                recent.keep(chunk)
                if (recognizer.acceptWaveForm(chunk, chunk.size)) texts += textIn(recognizer.result)
                else if (WAKE_PHRASE in JSONObject(recognizer.partialResult).optString("partial")) {
                    if (reallyWake(recent) ?: return null) return emptyList()
                    recognizer.reset()
                    recent.clear()
                }
            }
            if (sound.isEmpty()) recent.clear()
            if (sound.isEmpty() && hearing) texts += textIn(recognizer.finalResult)
            hearing = sound.isNotEmpty()
            val commands = texts.flatMap { remoteCommands(it, book, mode) }
            if (commands.isNotEmpty()) return commands
        }
        @Suppress("UNREACHABLE_CODE") null
    }

    /** Only complete remote phrases count, so talk that merely contains one is ignored. */
    private fun remoteCommands(text: String, book: Phrasebook, mode: Mode): List<Command> {
        // Longer ones first, or "stop" would hide "stop now".
        val phrases = Regex(book.phrases(mode).sortedByDescending { it.length }.joinToString("|", "\\b(", ")\\b")).findAll(text).map { it.value }.toList()
        return if (phrases.joinToString(" ") == text) phrases.mapNotNull { book.parse(it, mode) } else emptyList()
    }

    /** Writes down what is said, with every word allowed. Null if nothing was heard, or the microphone had to stop. */
    fun hearPhrase(): String? = Recognizer(model, SAMPLE_RATE).use { recognizer ->
        repeat(COMMAND_WINDOW + CHUNKS_TO_FINISH) { i ->
            val chunk = listen() ?: return null
            if (recognizer.acceptWaveForm(chunk, chunk.size)) textIn(recognizer.result).ifBlank { null }?.let { return it }
            else if (i >= COMMAND_WINDOW && recognizer.nothingYet()) return null
        }
        textIn(recognizer.finalResult).ifBlank { null }
    }

    private fun hearAnything(sound: List<ShortArray>, fromSample: Int): String = Recognizer(model, SAMPLE_RATE).use { recognizer ->
        val all = sound.fold(ShortArray(0)) { a, b -> a + b }
        val rest = all.copyOfRange(fromSample.coerceAtMost(all.size), all.size)
        val first = if (recognizer.acceptWaveForm(rest, rest.size)) textIn(recognizer.result) else ""
        "$first ${textIn(recognizer.finalResult)}".trim()
    }

    private fun recognizer(grammar: String) = Recognizer(model, SAMPLE_RATE, grammar).apply { setWords(true) }

    private fun Recognizer.hear(chunk: ShortArray): String =
        if (acceptWaveForm(chunk, chunk.size)) textIn(result) else JSONObject(partialResult).optString("partial")

    private fun Recognizer.nothingYet() = JSONObject(partialResult).optString("partial").replace(UNKNOWN_WORD, "").isBlank()

    private fun textIn(json: String) = JSONObject(json).optString("text")

    /** Each word with how sure the model is, from 0 to 1. */
    private fun sureWordsIn(json: String): List<Pair<String, Double>> {
        val words = JSONObject(json).optJSONArray("result") ?: return emptyList()
        return List(words.length()) { words.getJSONObject(it).run { getString("word") to getDouble("conf") } }
    }

    private fun wordsIn(json: String): List<Word> {
        val words = JSONObject(json).optJSONArray("result") ?: return emptyList()
        return List(words.length()) { words.getJSONObject(it).run { Word(getString("word"), getDouble("end")) } }
    }

    companion object {
        const val SAMPLE_RATE = 16000f
        private const val COMMAND_WINDOW = 50 // chunks of 100 ms: 5 seconds to start speaking
        private const val MAX_COMMAND = 100
        private const val CHUNKS_TO_FINISH = 30
        private const val CHOICE_WINDOW = 100
        private const val LOOK_BACK = 25
        private const val MORE_SOUND = 2
        private const val SURE = 0.995
        private val HEADS = setOf("heads", "head")
        /** How the model also writes "heads" for some voices and accents. "What's" is not one of them. */
        private val DOUBTFUL = setOf("hats", "has", "that's", "as", "it's", "hits")
        private val SIMILAR = listOf("heads", "up", "head", "what's", "has", "hats", "as", "it's", "that's", "let's",
            "pets", "house", "words", "yes", "hits", "os",
            "comes", "pass", "toss", "does") // The last line is what the model hears in โทรศัพท์, คำศัพท์ and ผ้าซับ.
        private val CHOICES = listOf("one", "two", "three", "none")
    }
}
