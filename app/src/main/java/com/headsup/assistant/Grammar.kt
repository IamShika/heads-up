package com.headsup.assistant

/** One heard word and the second in the recording where it ends. */
data class Word(val text: String, val endSeconds: Double)

sealed interface Heard {
    data class Do(val command: Command) : Heard
    /** "open" was clear but the name was not. Listen again from this second with every word allowed. */
    data class UnclearName(val fromSeconds: Double) : Heard
    data object Unknown : Heard
}

const val UNKNOWN_WORD = "[unk]"
const val WAKE_PHRASE = "heads up"
val FIXED_PHRASES = listOf("screenshot", "screen shot", "take a screenshot", "take screenshot", "go back", "go home",
    "scroll down", "scroll up", "wrong app")

/** TikTok can be heard as one word or as two, so every form is listened for. */
fun spokenForms(label: String): Set<String> {
    val plain = plainWords(label)
    if (plain.none { it in 'a'..'z' }) return emptySet()
    val split = plainWords(label.replace(Regex("(?<=[a-z])(?=[A-Z])"), " "))
    return setOf(plain, split, plain.replace(" ", ""))
}

private fun plainWords(label: String) = normalize(label.replace(Regex("[^A-Za-z0-9' ]"), " "))

/** The phrases speech recognition may choose from, as the JSON list Vosk expects. */
fun commandGrammar(apps: List<AppEntry>, learned: Set<String>): String {
    val names = apps.flatMapTo(mutableSetOf()) { spokenForms(it.label) } + learned
    return grammar(FIXED_PHRASES + "open" + names.map { "open $it" })
}

/** Phrases hold only letters, digits, spaces and apostrophes, so they need no escaping. */
fun grammar(phrases: List<String>): String = (phrases + UNKNOWN_WORD).joinToString(",", "[", "]") { "\"$it\"" }

fun interpret(words: List<Word>): Heard {
    val start = words.dropWhile { it.text == UNKNOWN_WORD }
    if (start.firstOrNull()?.text == "open" && (start.size == 1 || start.any { it.text == UNKNOWN_WORD }))
        return Heard.UnclearName(start.first().endSeconds)
    val said = start.dropLastWhile { it.text == UNKNOWN_WORD }.joinToString(" ") { it.text }
    return parseCommand(said)?.let { Heard.Do(it) } ?: Heard.Unknown
}
