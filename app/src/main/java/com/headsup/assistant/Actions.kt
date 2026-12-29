package com.headsup.assistant

import android.accessibilityservice.AccessibilityService
import android.media.AudioManager
import android.view.KeyEvent

/** An access that Android gives only on its own settings page. */
enum class Need { CHANGE_SETTINGS, DO_NOT_DISTURB }

/** One line in the list of actions for own commands. [id] is saved on the phone, so it must never change. */
class Action(val id: String, val title: String, val command: Command, val need: Need? = null)

private fun switches(id: String, what: Switchable, need: Need? = null) = listOf(
    Action(id, "${what.title}: on or off", Command.Switch(what, null), need),
    Action("$id on", "${what.title}: turn on", Command.Switch(what, true), need),
    Action("$id off", "${what.title}: turn off", Command.Switch(what, false), need),
)

/** Every action that needs no more details. Apps and places on the screen are added by the editor. */
val ACTIONS: List<Action> = listOf(
    Action("back", "Go back", Command.Back),
    Action("home", "Go home", Command.Home),
    Action("recents", "Recent apps", Command.Global(AccessibilityService.GLOBAL_ACTION_RECENTS)),
    Action("previous app", "Previous app", Command.PreviousApp),
    Action("notifications", "Open notifications", Command.Global(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS)),
    Action("quick settings", "Open quick settings", Command.Global(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)),
    Action("split screen", "Split screen", Command.Global(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)),
    Action("power menu", "Power menu", Command.Global(AccessibilityService.GLOBAL_ACTION_POWER_DIALOG)),
    Action("lock", "Lock the screen", Command.Lock),
    Action("screenshot", "Screenshot", Command.Screenshot),
    Action("scroll down", "Scroll down once", Command.ScrollDown),
    Action("scroll up", "Scroll up once", Command.ScrollUp),
    Action("double tap", "Double tap the middle", Command.DoubleTap),
    Action("play", "Play or pause", Command.MediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)),
    Action("next track", "Next track", Command.MediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)),
    Action("previous track", "Previous track", Command.MediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)),
    Action("volume up", "Media volume up", Command.Volume(AudioManager.STREAM_MUSIC, true)),
    Action("volume down", "Media volume down", Command.Volume(AudioManager.STREAM_MUSIC, false)),
    Action("ring up", "Ring volume up", Command.Volume(AudioManager.STREAM_RING, true)),
    Action("ring down", "Ring volume down", Command.Volume(AudioManager.STREAM_RING, false)),
    Action("mute media", "Media sound: on or off", Command.MuteMedia),
    Action("mute", "Mute the phone", Command.Mute(true)),
    Action("unmute", "Unmute the phone", Command.Mute(false)),
) + switches("flash", Switchable.FLASH) + switches("wifi", Switchable.WIFI) + switches("bluetooth", Switchable.BLUETOOTH) +
    switches("do not disturb", Switchable.DO_NOT_DISTURB, Need.DO_NOT_DISTURB) +
    switches("rotate", Switchable.AUTO_ROTATE, Need.CHANGE_SETTINGS) +
    switches("auto brightness", Switchable.AUTO_BRIGHTNESS, Need.CHANGE_SETTINGS) + listOf(
    Action("brighter", "Brighter", Command.Brightness(Change.UP), Need.CHANGE_SETTINGS),
    Action("darker", "Darker", Command.Brightness(Change.DOWN), Need.CHANGE_SETTINGS),
    Action("brightest", "Full brightness", Command.Brightness(Change.MOST), Need.CHANGE_SETTINGS),
    Action("assistant", "Phone's own assistant", Command.Assistant),
    Action("wait", "Wait one second", Command.Wait),
)

/** What this action needs, also for actions that the voice asks for directly. */
fun needOf(command: Command): Need? = ACTIONS.find { it.command == command }?.need

/** How a step is saved. */
fun stepToText(step: Command): String = when (step) {
    is Command.Launch -> "${if (step.floating) "pop" else "open"}|${step.component}"
    is Command.Touch -> "${if (step.hold) "hold" else "tap"}|${step.x}|${step.y}"
    else -> ACTIONS.first { it.command == step }.id
}

/** Null if the text is damaged or from a newer version. */
fun stepFromText(text: String): Command? {
    val parts = text.split("|")
    return when (parts[0]) {
        "open", "pop" -> parts.getOrNull(1)?.takeIf { '/' in it }?.let { Command.Launch(it, floating = parts[0] == "pop") }
        "tap", "hold" -> {
            val x = parts.getOrNull(1)?.toFloatOrNull()
            val y = parts.getOrNull(2)?.toFloatOrNull()
            if (x == null || y == null || x !in 0f..1f || y !in 0f..1f) null else Command.Touch(x, y, hold = parts[0] == "hold")
        }
        else -> ACTIONS.find { it.id == text }?.command
    }
}
