package com.headsup.assistant

/** One heard word and the second in the recording where it ends. */
data class Word(val text: String, val endSeconds: Double)

sealed interface Heard {
    data class Do(val command: Command) : Heard
    /** "open" or "pop" was clear but the name was not. Listen again from this second with every word allowed. */
    data class UnclearName(val fromSeconds: Double, val opener: String = "open") : Heard
    data object Unknown : Heard
}

const val UNKNOWN_WORD = "[unk]"
const val WAKE_PHRASE = "heads up"
val FIXED_PHRASES = listOf("screenshot", "screen shot", "take a screenshot", "take screenshot", "go back", "back",
    "go home", "home",
    "scroll down", "scroll up", "double tap", "stop", "wrong app",
    "lock", "lock screen", "lock the screen", "timer stop", "stop timer", "stop the timer", "cursor") + TIMER_PHRASES

/** What works in scroll mode without saying "heads up" again. */
val REMOTE_PHRASES = listOf("scroll down", "scroll up", "double tap", "stop")

/** What works while the head cursor is on, also without "heads up". */
val CURSOR_PHRASES = listOf("click", "reset", "slower", "faster", "up", "down", "exit", "calibrate", "go back", "go home") + REMOTE_PHRASES

/** TikTok can be heard as one word or as two, so every form is listened for. */
fun spokenForms(label: String): Set<String> {
    val plain = plainWords(label)
    if (plain.none { it in 'a'..'z' }) return emptySet()
    val split = plainWords(label.replace(Regex("(?<=[a-z])(?=[A-Z])"), " "))
    return setOf(plain, split, plain.replace(" ", ""))
}

private fun plainWords(label: String) = normalize(label.replace(Regex("[^A-Za-z0-9' ]"), " "))

/** Every way to say an app: its own name, and the words learned for it. */
fun knownNames(apps: List<AppEntry>, learned: Set<String>): Set<String> =
    apps.flatMapTo(learned.toMutableSet()) { spokenForms(it.label) }

/** The phrases speech recognition may choose from, as the JSON list Vosk expects. */
fun commandGrammar(names: Set<String>): String = 
    grammar(FIXED_PHRASES + OPENERS + OPENERS.flatMap { opener -> names.map { "$opener $it" } })

/** Phrases hold only letters, digits, spaces and apostrophes, so they need no escaping. */
fun grammar(phrases: List<String>): String = (phrases + UNKNOWN_WORD).joinToString(",", "[", "]") { "\"$it\"" }

fun interpret(words: List<Word>, names: Set<String>): Heard {
    val start = words.dropWhile { it.text == UNKNOWN_WORD }
    val command = parseCommand(start.dropLastWhile { it.text == UNKNOWN_WORD }.joinToString(" ") { it.text })
    // Vosk can mix words from different phrases, so a name counts only if it is on the list.
    val sureName = command is Command.Open && command.heard in names && start.none { it.text == UNKNOWN_WORD }
    return when {
        start.firstOrNull()?.text in OPENERS && !sureName -> Heard.UnclearName(start.first().endSeconds, start.first().text)
        command != null -> Heard.Do(command)
        else -> Heard.Unknown
    }
}
