package com.headsup.assistant

/** One icon in the app drawer. The component is its exact address, because one package can have several icons. */
data class AppEntry(val label: String, val component: String) {
    val packageName get() = component.substringBefore('/')
}

sealed interface Match {
    data class Sure(val app: AppEntry) : Match
    data class Unsure(val top: List<AppEntry>) : Match
}

/**
 * A learned pick wins, also between two apps with the same name. Only when the words are another app's
 * real name and not the learned app's own (Canva learned as "camera") does the user choose again.
 */
fun chooseApp(heard: String, apps: List<AppEntry>, learned: AppEntry?): Match {
    if (learned == null) return matchApp(heard, apps)
    val others = apps - learned
    val saysName = { app: AppEntry -> letters(app.label) == letters(heard) }
    if (saysName(learned) || others.none(saysName)) return Match.Sure(learned)
    return Match.Unsure(listOf(learned) + closest(heard, others).take(2))
}

fun matchApp(heard: String, apps: List<AppEntry>): Match {
    val wanted = letters(heard)
    apps.filter { letters(it.label) == wanted }.singleOrNull()?.let { return Match.Sure(it) }

    val ranked = rank(wanted, apps)
    val best = ranked.firstOrNull() ?: return Match.Unsure(emptyList())
    val lead = best.second - (ranked.getOrNull(1)?.second ?: 0.0)
    return if (best.second >= SURE_SCORE && lead >= SURE_LEAD) Match.Sure(best.first)
    else Match.Unsure(ranked.take(3).map { it.first })
}

/** Every app, closest name first. */
fun closest(heard: String, apps: List<AppEntry>): List<AppEntry> = rank(letters(heard), apps).map { it.first }

private fun rank(wanted: String, apps: List<AppEntry>) =
    apps.map { it to score(wanted, letters(it.label)) }.sortedByDescending { it.second }

private const val SURE_SCORE = 0.80
private const val SURE_LEAD = 0.10

private fun letters(name: String) = name.lowercase().filter { it.isLetterOrDigit() }

private fun score(a: String, b: String): Double {
    val soundA = soundKey(a)
    val soundB = soundKey(b)
    // Two-letter keys match far too many names, so short ones are compared by letters only.
    val sound = if (minOf(soundA.length, soundB.length) >= 3) 0.95 * similarity(soundA, soundB) else 0.0
    return maxOf(similarity(a, b), sound)
}

/** Keeps the first letter and the consonants, written the same way for the same sound. */
private fun soundKey(name: String): String {
    val same = name.replace("ck", "k").replace("ph", "f").replace('c', 'k').replace('q', 'k').replace('z', 's').replace("x", "ks")
    return same.filterIndexed { i, ch -> i == 0 || (ch !in "aeiou" && ch != same[i - 1]) }
}

private fun similarity(a: String, b: String) = 1.0 - distance(a, b).toDouble() / maxOf(a.length, b.length, 1)

/** Levenshtein distance: how many letters to add, remove or swap to turn a into b. */
private fun distance(a: String, b: String): Int {
    var previous = IntArray(b.length + 1) { it }
    for (i in a.indices) {
        val current = IntArray(b.length + 1)
        current[0] = i + 1
        for (j in b.indices) {
            val swap = previous[j] + if (a[i] == b[j]) 0 else 1
            current[j + 1] = minOf(swap, previous[j + 1] + 1, current[j] + 1)
        }
        previous = current
    }
    return previous[b.length]
}
