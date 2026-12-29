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
    data class Open(val heard: String) : Command
}

fun normalize(text: String): String = text.trim().lowercase().replace(Regex("\\s+"), " ")

fun parseCommand(text: String): Command? = when (val said = normalize(text)) {
    "go back", "back" -> Command.Back
    "go home", "home" -> Command.Home
    "scroll down" -> Command.ScrollDown
    "scroll up" -> Command.ScrollUp
    "wrong app" -> Command.WrongApp
    "double tap" -> Command.DoubleTap
    "stop" -> Command.Stop
    else -> when {
        said.matches(SCREENSHOT) -> Command.Screenshot
        said.contains(TIMER) -> timerSeconds(said.replace(TIMER, ""))?.let { Command.Timer(it) }
        said.startsWith("open ") -> Command.Open(said.removePrefix("open ").removePrefix("the "))
        else -> null
    }
}

private val TIMER = Regex("^set (a )?timer for ")
private val SCREENSHOT = Regex("(take )?(a )?screen ?shot")
