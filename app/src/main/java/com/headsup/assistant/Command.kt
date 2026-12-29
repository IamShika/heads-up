package com.headsup.assistant

/** One thing the phone can do. */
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
    /** Null means: change it to the other. */
    data class Switch(val what: Switchable, val on: Boolean?) : Command
    data class Mute(val on: Boolean) : Command

    // These work while the head cursor is on.
    data object Click : Command
    data object Reset : Command
    data object Slower : Command
    data object Faster : Command
    data object Calibrate : Command
    data object Exit : Command

    // These are for the user's own commands.
    /** One of Android's own actions, by its number. */
    data class Global(val action: Int) : Command
    data class MediaKey(val key: Int) : Command
    data class Volume(val stream: Int, val up: Boolean) : Command
    data object MuteMedia : Command
    data class Brightness(val change: Change) : Command
    data object Assistant : Command
    data object PreviousApp : Command
    data class Launch(val component: String, val floating: Boolean) : Command
    /** A place on the screen, from 0 to 1. */
    data class Touch(val x: Float, val y: Float, val hold: Boolean) : Command
    data object Wait : Command
    /** Several, one after another. */
    data class Run(val steps: List<Command>) : Command
}

enum class Switchable(val title: String) {
    WIFI("Wi-Fi"), BLUETOOTH("Bluetooth"), FLASH("Flashlight"), DO_NOT_DISTURB("Do Not Disturb"),
    AUTO_ROTATE("Auto-rotate"), AUTO_BRIGHTNESS("Auto brightness")
}

enum class Change { UP, DOWN, MOST }
