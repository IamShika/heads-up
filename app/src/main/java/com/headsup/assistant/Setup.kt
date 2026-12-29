package com.headsup.assistant

/** The first setup. Each step needs the one before it. */
enum class Setup { HEAR, ACT, WAKE }

/** What the user has allowed. */
data class Access(val mic: Boolean, val actions: Boolean)

fun firstStep(now: Access) = when {
    !now.mic -> Setup.HEAR
    !now.actions -> Setup.ACT
    else -> Setup.WAKE
}

/** Moves on when this step's permission was just given, and back when an earlier one is gone. */
fun nextStep(step: Setup, before: Access, now: Access): Setup {
    val missing = firstStep(now)
    val justAllowed = step == Setup.HEAR && !before.mic && now.mic || step == Setup.ACT && !before.actions && now.actions
    return if (justAllowed || step > missing) missing else step
}
