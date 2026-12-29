package com.headsup.assistant

import android.accessibilityservice.AccessibilityService
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Rect
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo

/** Mutes the phone and remembers every volume. Alarms are left alone, so nobody oversleeps. */
class Volumes(context: Context) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val saved = context.getSharedPreferences("mute", Context.MODE_PRIVATE)

    fun mute(): Boolean {
        // Read all of them first, because on many phones one changes another.
        val now = STREAMS.associateWith(audio::getStreamVolume)
        if (now.values.any { it > 0 }) saved.edit().apply {
            // A stream that is silent already keeps its older saved volume, so muting twice loses nothing.
            for ((stream, volume) in now) putInt("$stream", if (volume > 0) volume else saved.getInt("$stream", 0))
        }.apply()
        return STREAMS.map { set(it, 0) }.any { it }
    }

    fun unmute(): Boolean {
        val back = STREAMS.filter { audio.getStreamVolume(it) == 0 }
            .associateWith { saved.getInt("$it", audio.getStreamMaxVolume(it) / 2) }.filterValues { it > 0 }
        val done = back.map { (stream, volume) -> set(stream, volume) }
        saved.edit().clear().apply()
        return done.isEmpty() || done.any { it }
    }

    /** An eighth louder or quieter, because some phones have more than a hundred steps. */
    fun change(stream: Int, up: Boolean): Boolean {
        val most = audio.getStreamMaxVolume(stream)
        val step = (most / 8).coerceAtLeast(1) * if (up) 1 else -1
        return set(stream, (audio.getStreamVolume(stream) + step).coerceIn(0, most), AudioManager.FLAG_SHOW_UI)
    }

    fun muteMedia() = audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_TOGGLE_MUTE, AudioManager.FLAG_SHOW_UI)

    private fun set(stream: Int, volume: Int, flags: Int = 0): Boolean = try {
        audio.setStreamVolume(stream, volume, flags)
        true
    } catch (e: SecurityException) {
        false // Do Not Disturb is on, and Android protects the ring volume then.
    }

    private companion object {
        // The ring volume first: it decides if the others may sound at all.
        val STREAMS = listOf(AudioManager.STREAM_RING, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_MUSIC)
    }
}

/** The light on the back of the phone. It needs no camera permission. */
class Torch(context: Context) {
    private val cameras = context.getSystemService(CameraManager::class.java)
    private var on = false
    private val watcher = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(id: String, enabled: Boolean) { if (id == lamp) on = enabled }
    }
    private val lamp: String? by lazy {
        try {
            cameras.cameraIdList.firstOrNull { cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        } catch (e: CameraAccessException) {
            null
        }
    }

    fun start() = cameras.registerTorchCallback(watcher, Handler(Looper.getMainLooper()))
    fun stop() = cameras.unregisterTorchCallback(watcher)

    fun switch(wanted: Boolean?): Boolean {
        val lamp = lamp ?: return false
        return try {
            cameras.setTorchMode(lamp, wanted ?: !on)
            true
        } catch (e: CameraAccessException) {
            false // A camera app is using it.
        }
    }
}

/** Switches that Android lets an app change after the user allowed it once. */
class SystemSwitches(private val context: Context) {
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val settings = context.contentResolver

    fun switch(what: Switchable, wanted: Boolean?): Boolean = when (what) {
        Switchable.DO_NOT_DISTURB -> {
            val on = notifications.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
            notifications.setInterruptionFilter(if (wanted ?: !on) NotificationManager.INTERRUPTION_FILTER_PRIORITY else NotificationManager.INTERRUPTION_FILTER_ALL)
            true
        }
        Switchable.AUTO_ROTATE -> flip(Settings.System.ACCELEROMETER_ROTATION, wanted)
        Switchable.AUTO_BRIGHTNESS -> flip(Settings.System.SCREEN_BRIGHTNESS_MODE, wanted)
        else -> false
    }

    fun brightness(change: Change): Boolean {
        // The highest number is not the same on every phone.
        val name = Resources.getSystem().getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
        val most = if (name == 0) 255 else Resources.getSystem().getInteger(name)
        val now = Settings.System.getInt(settings, Settings.System.SCREEN_BRIGHTNESS, most / 2)
        // The eye sees doubling as one even step.
        val next = when (change) { Change.UP -> now * 2; Change.DOWN -> now / 2; Change.MOST -> most }
        Settings.System.putInt(settings, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) // Automatic would change it back.
        return Settings.System.putInt(settings, Settings.System.SCREEN_BRIGHTNESS, next.coerceIn(most / 60 + 1, most))
    }

    private fun flip(name: String, wanted: Boolean?): Boolean {
        val on = Settings.System.getInt(settings, name, 0) == 1
        return Settings.System.putInt(settings, name, if (wanted ?: !on) 1 else 0)
    }
}

fun isAllowed(context: Context, need: Need) = when (need) {
    Need.CHANGE_SETTINGS -> Settings.System.canWrite(context)
    Need.DO_NOT_DISTURB -> context.getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted
}

fun pageFor(context: Context, need: Need): Intent = when (need) {
    Need.CHANGE_SETTINGS -> Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
    Need.DO_NOT_DISTURB -> Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
}.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

/**
 * Wi-Fi and Bluetooth. Android does not let apps switch them, so this opens the phone's own settings page,
 * presses the switch there, and goes back. Main thread only.
 */
class RadioSwitch(private val service: AccessibilityService, private val say: (String) -> Unit, private val tap: (Point) -> Boolean) {
    private val main = Handler(Looper.getMainLooper())
    private var pageOpen = false

    fun switch(what: Switchable, wanted: Boolean?): Boolean {
        main.removeCallbacksAndMessages(null)
        val on = isOn(what)
        val target = wanted ?: !on
        if (target == on) {
            say("${what.title} is already ${word(on)}")
            return true
        }
        pageOpen = false
        val page = if (what == Switchable.WIFI) Settings.ACTION_WIFI_SETTINGS else Settings.ACTION_BLUETOOTH_SETTINGS
        try {
            // A fresh page, or it could be scrolled down or show something else.
            service.startActivity(Intent(page).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK or
                Intent.FLAG_ACTIVITY_NO_ANIMATION or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS))
        } catch (e: ActivityNotFoundException) {
            return false
        }
        val start = SystemClock.uptimeMillis()
        look(what, target, until = start + PATIENCE, pressedAt = 0, tapped = false)
        return true
    }

    fun stop() = main.removeCallbacksAndMessages(null)

    /** The service reports each new window here. Only then is it sure that the switch on the screen is the right one. */
    fun windowOpened(app: String) { if ("settings" in app) pageOpen = true }

    private fun look(what: Switchable, target: Boolean, until: Long, pressedAt: Long, tapped: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (isOn(what) == target) {
            say("${what.title} ${word(target)}")
            main.postDelayed({ service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) }, 250)
            return
        }
        if (now > until) return say("Tap the switch here")
        var pressed = pressedAt
        var touched = tapped
        val switch = if (pageOpen && (pressedAt == 0L || !tapped && now - pressedAt > SLOW)) {
            service.rootInActiveWindow?.takeIf { "settings" in it.packageName.toString() }?.let { findSwitch(it, on = !target) }
        } else null
        if (switch != null) {
            // Some phones ignore the polite way, so the second try is a real touch.
            touched = pressedAt != 0L || !press(switch)
            if (touched) tap(Rect().also(switch::getBoundsInScreen).run { Point(exactCenterX(), exactCenterY()) })
            pressed = now
        }
        main.postDelayed({ look(what, target, until, pressed, touched) }, 150)
    }

    private fun press(switch: AccessibilityNodeInfo): Boolean =
        generateSequence(switch) { it.parent }.take(4).find { it.isClickable }?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true

    private fun isOn(what: Switchable): Boolean {
        val name = if (what == Switchable.WIFI) Settings.Global.WIFI_ON else Settings.Global.BLUETOOTH_ON
        return Settings.Global.getInt(service.contentResolver, name, 0) in 1..2 // 2 is: on during flight mode.
    }

    private fun word(on: Boolean) = if (on) "on" else "off"

    private companion object {
        const val PATIENCE = 6000L
        const val SLOW = 1500L
    }
}

/** The first switch from the top that shows the state the phone has now. On these pages, that is the main one. */
fun findSwitch(page: AccessibilityNodeInfo, on: Boolean): AccessibilityNodeInfo? {
    val waiting = ArrayDeque(listOf(page))
    while (waiting.isNotEmpty()) {
        val node = waiting.removeFirst()
        if (node.isCheckable && node.isVisibleToUser) return node.takeIf { it.isChecked == on }
        // Children before neighbours, so the order is the same as on the screen.
        for (i in node.childCount - 1 downTo 0) node.getChild(i)?.let(waiting::addFirst)
    }
    return null
}
