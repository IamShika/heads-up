package com.headsup.assistant

sealed interface Command {
    data object Screenshot : Command
    data object Back : Command
    data object Home : Command
    data object ScrollDown : Command
    data object ScrollUp : Command
    data object WrongApp : Command
    data object DoubleTap : Command
    data object Stop : Command
    data class Timer(val seconds: Int) : Command
    data class Open(val heard: String, val floating: Boolean = false) : Command
    data object Lock : Command
    data object StopTimer : Command
    data object Cursor : Command

    // These work while the head cursor is on.
    data object Click : Command
    data object Reset : Command
    data object Slower : Command
    data object Faster : Command
    data object Calibrate : Command
    data object Exit : Command
}

fun normalize(text: String): String = text.trim().lowercase().replace(Regex("\\s+"), " ")

fun parseCommand(text: String): Command? = when (val said = normalize(text)) {
    "go back", "back" -> Command.Back
    "go home", "home" -> Command.Home
    "scroll down", "down" -> Command.ScrollDown
    "scroll up", "up" -> Command.ScrollUp
    "wrong app" -> Command.WrongApp
    "double tap" -> Command.DoubleTap
    "stop" -> Command.Stop
    "lock", "lock screen", "lock the screen" -> Command.Lock
    "timer stop", "stop timer", "stop the timer" -> Command.StopTimer
    "cursor" -> Command.Cursor
    "click" -> Command.Click
    "reset" -> Command.Reset
    "slower" -> Command.Slower
    "faster" -> Command.Faster
    "calibrate" -> Command.Calibrate
    "exit" -> Command.Exit
    else -> when {
        said.matches(SCREENSHOT) -> Command.Screenshot
        said.contains(TIMER) -> timerSeconds(said.replace(TIMER, ""))?.let { Command.Timer(it) }
        OPENERS.any { said.startsWith("$it ") } ->
            Command.Open(said.substringAfter(' ').removePrefix("the "), floating = said.startsWith("pop "))
        else -> null
    }
}

/** Words that come before an app name: "open" uses the whole screen, "pop" a floating window. */
val OPENERS = listOf("open", "pop")
private val TIMER = Regex("^set (a )?timer for ")
private val SCREENSHOT = Regex("(take )?(a )?screen ?shot")
