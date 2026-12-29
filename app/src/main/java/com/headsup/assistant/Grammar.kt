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

/** Phrases hold only letters, digits, spaces and apostrophes, so they need no escaping. */
fun grammar(phrases: List<String>): String = (phrases + UNKNOWN_WORD).joinToString(",", "[", "]") { "\"$it\"" }
