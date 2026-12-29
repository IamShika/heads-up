package com.headsup.assistant

/** When a command is listened for: after "heads up", in scroll mode, or while the head cursor is on. */
enum class Mode { COMMAND, SCROLL, CURSOR }

/** What can follow the words: nothing, "on" or "off", an app name, or a length of time. */
enum class Kind { PLAIN, SWITCH, APP, TIMER }

/** A command as the user knows it: its name, and the words for it. Without words it is switched off. */
data class Spoken(
    val id: String,
    val name: String,
    val phrases: List<String>,
    val command: Command,
    val kind: Kind = Kind.PLAIN,
    val modes: Set<Mode> = setOf(Mode.COMMAND),
) {
    val isOwn get() = id.startsWith(OWN)
}

/** Own commands have an id that starts with this. */
const val OWN = "my"

private val EVERYWHERE = Mode.entries.toSet()
private val CURSOR_TOO = setOf(Mode.COMMAND, Mode.CURSOR)
private val CURSOR_ONLY = setOf(Mode.CURSOR)

val BUILT_IN = listOf(
    Spoken("open", "Open an app", listOf("open"), Command.Open(""), Kind.APP),
    Spoken("pop", "Open in a floating window", listOf("pop"), Command.Open("", floating = true), Kind.APP),
    Spoken("wrong app", "Pick another app", listOf("wrong app"), Command.WrongApp),
    Spoken("screenshot", "Take a screenshot", listOf("screenshot", "take a screenshot", "take screenshot"), Command.Screenshot),
    Spoken("wifi", "Wi-Fi", listOf("wifi"), Command.Switch(Switchable.WIFI, null), Kind.SWITCH),
    Spoken("bluetooth", "Bluetooth", listOf("bluetooth"), Command.Switch(Switchable.BLUETOOTH, null), Kind.SWITCH),
    Spoken("flash", "Flashlight", listOf("flash", "flashlight"), Command.Switch(Switchable.FLASH, null), Kind.SWITCH),
    Spoken("mute", "Mute the phone", listOf("mute"), Command.Mute(true)),
    Spoken("unmute", "Bring the sound back", listOf("unmute"), Command.Mute(false)),
    Spoken("scroll down", "Scroll down, then wait for more", listOf("scroll down"), Command.ScrollDown, modes = EVERYWHERE),
    Spoken("scroll up", "Scroll up, then wait for more", listOf("scroll up"), Command.ScrollUp, modes = EVERYWHERE),
    Spoken("double tap", "Tap the middle twice", listOf("double tap"), Command.DoubleTap, modes = EVERYWHERE),
    Spoken("timer", "Set a timer", listOf("set timer for", "set a timer for"), Command.Timer(0), Kind.TIMER),
    Spoken("timer stop", "Silence a timer, or open the clock", listOf("timer stop", "stop timer", "stop the timer"), Command.StopTimer),
    Spoken("cursor", "Start the head cursor", listOf("cursor"), Command.Cursor),
    Spoken("lock", "Lock the screen", listOf("lock", "lock screen", "lock the screen"), Command.Lock),
    Spoken("back", "Go back", listOf("go back", "back"), Command.Back, modes = CURSOR_TOO),
    Spoken("home", "Go home", listOf("go home", "home"), Command.Home, modes = CURSOR_TOO),
    Spoken("stop", "End scroll mode or the cursor", listOf("stop"), Command.Stop, modes = EVERYWHERE),
    Spoken("click", "Click", listOf("click"), Command.Click, modes = CURSOR_ONLY),
    Spoken("up", "Scroll up", listOf("up"), Command.ScrollUp, modes = CURSOR_ONLY),
    Spoken("down", "Scroll down", listOf("down"), Command.ScrollDown, modes = CURSOR_ONLY),
    Spoken("slower", "Slower cursor", listOf("slower"), Command.Slower, modes = CURSOR_ONLY),
    Spoken("faster", "Faster cursor", listOf("faster"), Command.Faster, modes = CURSOR_ONLY),
    Spoken("reset", "Cursor to the middle", listOf("reset"), Command.Reset, modes = CURSOR_ONLY),
    Spoken("calibrate", "Calibrate again", listOf("calibrate"), Command.Calibrate, modes = CURSOR_ONLY),
    Spoken("exit", "Turn the cursor off", listOf("exit"), Command.Exit, modes = CURSOR_ONLY),
)

/** Words the speech model does not know, or knows with another sound, and what it hears instead. Measured with 5 voices. */
val SOUNDS_LIKE = mapOf(
    "wifi" to listOf("why fi", "wi fi"),
    "bluetooth" to listOf("blue tooth"),
    "unmute" to listOf("un mute", "on mute", "an mute", "and mute", "the mute", "a mute"),
    "screenshot" to listOf("screen shot"),
    "flashlight" to listOf("flash light"),
)

fun normalize(text: String): String = text.trim().lowercase().replace(Regex("\\s+"), " ")

/** Every way the speech model may write these words. */
fun forms(phrase: String): List<String> = normalize(phrase).split(" ").fold(listOf("")) { starts, word ->
    (listOf(word) + SOUNDS_LIKE[word].orEmpty()).flatMap { next -> starts.map { "$it $next".trim() } }
}

/** Turns words into commands, with the user's own words for them. */
class Phrasebook(val all: List<Spoken> = BUILT_IN) {
    private class Start(val words: String, val spoken: Spoken)

    private val exact: Map<Mode, Map<String, Command>> = Mode.entries.associateWith { mode ->
        val found = LinkedHashMap<String, Command>()
        for (spoken in all) if (mode in spoken.modes) for ((words, command) in complete(spoken)) found.putIfAbsent(words, command)
        found
    }
    private val openers = starts(Kind.APP)
    private val timers = starts(Kind.TIMER)

    /** Longer ones first, or "open" would win from "open up". */
    private fun starts(kind: Kind) = all.filter { it.kind == kind }
        .flatMap { spoken -> spoken.phrases.flatMap(::forms).map { Start(it, spoken) } }.sortedByDescending { it.words.length }

    fun parse(text: String, mode: Mode = Mode.COMMAND): Command? {
        val said = normalize(text)
        exact.getValue(mode)[said]?.let { return it }
        if (mode != Mode.COMMAND) return null
        timers.find { said.startsWith("${it.words} ") }?.let { start ->
            return timerSeconds(said.removePrefix("${start.words} "))?.let { Command.Timer(it) }
        }
        val opener = openers.find { said.startsWith("${it.words} ") } ?: return null
        return (opener.spoken.command as Command.Open).copy(heard = said.removePrefix("${opener.words} ").removePrefix("the "))
    }

    /** What to listen for in this mode, except app names. */
    fun phrases(mode: Mode): List<String> = exact.getValue(mode).keys.toList() +
        if (mode == Mode.COMMAND) timers.flatMap { start -> TIMER_LENGTHS.map { "${start.words} $it" } } else emptyList()

    /** The phrases speech recognition may choose from after "heads up", as the JSON list Vosk expects. */
    fun commandGrammar(names: Set<String>): String =
        grammar(phrases(Mode.COMMAND) + openers.map { it.words } + openers.flatMap { opener -> names.map { "${opener.words} $it" } })

    fun interpret(words: List<Word>, names: Set<String>): Heard {
        val start = words.dropWhile { it.text == UNKNOWN_WORD }
        val said = start.dropLastWhile { it.text == UNKNOWN_WORD }.joinToString(" ") { it.text }
        exact.getValue(Mode.COMMAND)[said]?.let { return Heard.Do(it) }
        val command = parse(said)
        val opener = openers.find { "$said ".startsWith("${it.words} ") } ?: return if (command == null) Heard.Unknown else Heard.Do(command)
        // Vosk can mix words from different phrases, so a name counts only if it is on the list.
        val sureName = command is Command.Open && command.heard in names && start.none { it.text == UNKNOWN_WORD }
        return if (sureName) Heard.Do(command!!)
        else Heard.UnclearName(start[opener.words.count { it == ' ' }].endSeconds, opener.words)
    }

    /** Why these words cannot be used for the command [id], in words for the user. Null if they can. */
    fun problem(phrase: String, id: String, knows: (String) -> Boolean): String? {
        val said = normalize(phrase)
        val mine = all.find { it.id == id }
        val modes = mine?.modes ?: setOf(Mode.COMMAND)
        val kind = mine?.kind ?: Kind.PLAIN
        if (said.isEmpty()) return "Write the words first."
        if (!said.matches(Regex("[a-z']+( [a-z']+)*"))) return "Use only English letters. Write numbers as words, like \"five\"."
        if (WAKE_PHRASE in said) return "\"Heads up\" is already the wake phrase."
        val unknown = said.split(" ").filter { it !in SOUNDS_LIKE && !knows(it) }
        if (unknown.isNotEmpty()) return "I can't hear the word \"${unknown.first()}\". Use Say it, or write it the way it sounds."
        val wanted = forms(said).flatMap { listOf(it) + if (kind == Kind.SWITCH) listOf("$it on", "$it off") else emptyList() }
        val other = all.find { it.id != id && it.modes.any(modes::contains) && (keys(it) intersect wanted.toSet()).isNotEmpty() } ?: return null
        return "\"$said\" already belongs to \"${other.name}\"."
    }

    private fun keys(spoken: Spoken) =
        if (spoken.kind == Kind.APP || spoken.kind == Kind.TIMER) spoken.phrases.flatMap(::forms).toSet() else complete(spoken).map { it.first }.toSet()

    /** The phrases that are a whole command by themselves. */
    private fun complete(spoken: Spoken): List<Pair<String, Command>> = when (spoken.kind) {
        Kind.APP, Kind.TIMER -> emptyList()
        Kind.PLAIN -> spoken.phrases.flatMap(::forms).map { it to spoken.command }
        Kind.SWITCH -> spoken.phrases.flatMap(::forms).flatMap {
            val switch = spoken.command as Command.Switch
            listOf(it to switch, "$it on" to switch.copy(on = true), "$it off" to switch.copy(on = false))
        }
    }
}
