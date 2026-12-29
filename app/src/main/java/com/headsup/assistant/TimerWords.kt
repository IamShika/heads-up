package com.headsup.assistant

private val ONES = "one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen sixteen seventeen eighteen nineteen".split(" ")
private val TENS = "twenty thirty forty fifty".split(" ")
private val NUMBERS: Map<String, Int> = (1..59).associateBy(::numberWords) + mapOf("a" to 1, "an" to 1)
private val UNITS = mapOf("hour" to 3600, "minute" to 60, "second" to 1)
private const val LONGEST = 24 * 3600 // The most Android's clock accepts.

private fun numberWords(n: Int): String = when {
    n < 20 -> ONES[n - 1]
    n % 10 == 0 -> TENS[n / 10 - 2]
    else -> "${TENS[n / 10 - 2]} ${ONES[n % 10 - 1]}"
}

/** Reads "one hour and thirty minutes". Returns null if any word does not fit, because a wrong timer is worse than none. */
fun timerSeconds(words: String): Int? {
    if (words == "half an hour") return 1800
    val parts = Regex("(?:and )?([a-z ]+?) (hour|minute|second)s?(?: |$)").findAll(words).toList()
    val units = parts.map { it.groupValues[2] }
    if (parts.isEmpty() || parts.joinToString("") { it.value } != words || units.distinct() != units) return null
    val total = parts.sumOf { (NUMBERS[it.groupValues[1]] ?: return null) * UNITS.getValue(it.groupValues[2]) }
    return total.takeIf { it <= LONGEST }
}

/** 5400 becomes "1 hour 30 minutes". */
fun timerText(seconds: Int): String = listOf("hour" to seconds / 3600, "minute" to seconds / 60 % 60, "second" to seconds % 60)
    .filter { it.second > 0 }.joinToString(" ") { (unit, n) -> if (n == 1) "1 $unit" else "$n ${unit}s" }

/** What speech recognition should expect. It can also combine the parts, such as hours with minutes. */
val TIMER_PHRASES: List<String> = (1..59).flatMap { n ->
    UNITS.keys.filter { it != "hour" || n <= 24 }.map { unit -> "set timer for ${numberWords(n)} $unit${if (n == 1) "" else "s"}" }
} + listOf("set a timer for five minutes", "set timer for a minute", "set timer for an hour", "set timer for half an hour",
    "set a timer for one hour and thirty minutes", "set timer for two hours and fifteen minutes")
