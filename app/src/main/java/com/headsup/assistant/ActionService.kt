package com.headsup.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.AlarmClock
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

/** Does what was asked. Android runs it while Accessibility access is on. Main thread only. */
class ActionService : AccessibilityService() {
    private val panel by lazy { ChoicePanel(this) }
    private val learned by lazy { learnedNames(this) }
    private val main = Handler(Looper.getMainLooper())
    private var choices = emptyList<AppEntry>()
    private var lastHeard: String? = null
    private var lastOpened: AppEntry? = null
    private var lastFloating = false
    private var timerEnds = 0L
    private val cursor by lazy { HeadCursor(this, ::say) }

    private var lastSeenApp: String? = null

    val cursorOn get() = cursor.isOn

    /** True while the user can answer by voice. */
    @Volatile var waitingForChoice = false
        private set

    override fun onCreate() {
        super.onCreate()
        offForBank = false
    }

    override fun onServiceConnected() { instance = this }

    /** Accessibility access was switched off. Our windows must go before Android takes the permission back. */
    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        cursor.stop()
        closePanel()
        return super.onUnbind(intent)
    }

    /** Only new windows are reported, and only the app they belong to is used. */
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val app = event?.packageName?.toString() ?: return
        if (app == lastSeenApp) return
        lastSeenApp = app
        turnOffIfBank(app)
    }

    /**
     * Banks refuse to work while an app like this one has Accessibility access, so it really gives the access back.
     * Android lets only the user turn it on again.
     */
    private fun turnOffIfBank(id: String) {
        val name = try {
            packageManager.getApplicationInfo(id, 0).loadLabel(packageManager).toString()
        } catch (e: PackageManager.NameNotFoundException) {
            return
        }
        if (offForBank || !isBank(AppEntry(name, "$id/"), BankChoices(this).all())) return
        offForBank = true
        val how = if (volumeShortcutIsSet(this)) "Hold both volume keys" else "Tap the Heads Up notification"
        Toast.makeText(this, "Heads Up is off for $name. $how to turn it on again.", Toast.LENGTH_LONG).show()
        disableSelf()
    }

    override fun onInterrupt() = Unit

    fun showDot() = panel.showDot()
    fun fadeDot() = panel.fadeOut()
    fun showScrollMode() = panel.showMessage("Scroll mode")
    fun stopCursor() = cursor.stop()

    /** Returns false if it could not be done. */
    fun perform(command: Command, apps: List<AppEntry>): Boolean = when (command) {
        // The short wait lets the orange dot leave the screen first.
        Command.Screenshot -> main.postDelayed({ performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) }, 300)
        Command.Back -> performGlobalAction(GLOBAL_ACTION_BACK)
        Command.Home -> performGlobalAction(GLOBAL_ACTION_HOME)
        Command.Lock -> performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        Command.ScrollDown -> swipe(from = 0.7f, to = 0.3f)
        Command.ScrollUp -> swipe(from = 0.3f, to = 0.7f)
        Command.DoubleTap -> doubleTap()
        is Command.Timer -> setTimer(command.seconds)
        Command.StopTimer -> stopTimer()
        is Command.Open -> open(command.heard, command.floating, apps)
        Command.WrongApp -> correctLast(apps)
        Command.Cursor -> cursor.start() || askForCamera()
        Command.Click -> cursor.target()?.let(::tap) ?: false
        Command.Slower -> cursor.isOn.also { if (it) cursor.changeSpeed(0.8f) }
        Command.Faster -> cursor.isOn.also { if (it) cursor.changeSpeed(1.25f) }
        Command.Reset -> cursor.isOn.also { cursor.reset() }
        Command.Calibrate -> cursor.isOn.also { if (it) cursor.calibrate() }
        Command.Exit -> cursor.isOn.also { cursor.stop() }
        Command.Stop -> true.also { cursor.stop() }
    }

    fun answer(word: String) = when (word) {
        "one", "two", "three" -> choices.getOrNull(listOf("one", "two", "three").indexOf(word))?.let { pick(it) }
        else -> closePanel()
    }

    fun closePanel() {
        waitingForChoice = false
        panel.hide()
    }

    private fun say(message: String) {
        if (waitingForChoice) return // The choices are more important than a message.
        panel.showMessage(message)
        panel.fadeOut(afterMillis = 3000)
    }

    private fun askForCamera(): Boolean {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        say("Allow the camera first")
        return false
    }

    private fun open(heard: String, floating: Boolean, apps: List<AppEntry>): Boolean {
        lastHeard = heard
        lastFloating = floating
        lastOpened = null
        return when (val match = chooseApp(heard, apps, learned.find(heard, apps))) {
            is Match.Sure -> launch(match.app)
            is Match.Unsure -> ask(match.top, apps)
        }
    }

    private fun correctLast(apps: List<AppEntry>): Boolean {
        val heard = lastHeard ?: return false
        return ask(closest(heard, apps - setOfNotNull(lastOpened)).take(3), apps)
    }

    private fun ask(top: List<AppEntry>, apps: List<AppEntry>): Boolean {
        choices = top
        waitingForChoice = true
        panel.showChoices(lastHeard.orEmpty(), top, onPick = ::pick, onOther = {
            waitingForChoice = false
            panel.showAllApps(apps, ::pick)
        })
        return true
    }

    private fun pick(app: AppEntry?) {
        closePanel()
        if (app != null && launch(app)) lastHeard?.let { learned.learn(it, app) }
    }

    private fun launch(app: AppEntry): Boolean = try {
        startActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setComponent(ComponentName.unflattenFromString(app.component))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
            if (lastFloating) floatingWindow() else null,
        )
        lastOpened = app
        turnOffIfBank(app.packageName) // Before the bank looks, not after.
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false // Some apps list an icon that other apps may not open.
    }

    /** Asks for a floating window. Phones that have none ignore this and use the whole screen. */
    private fun floatingWindow(): Bundle {
        // OPPO, OnePlus and realme have their own kind, and choose its place themselves.
        if (Build.MANUFACTURER.lowercase() in listOf("oppo", "oneplus", "realme"))
            return ActivityOptions.makeBasic().toBundle().apply { putInt("android.activity.windowingMode", OPPO_FLOATING) }
        val size = resources.displayMetrics
        val place = Rect(size.widthPixels * 35 / 100, size.heightPixels * 6 / 100, size.widthPixels * 97 / 100, size.heightPixels * 54 / 100)
        return ActivityOptions.makeBasic().setLaunchBounds(place).toBundle().apply { putInt("android.activity.windowingMode", FREEFORM) }
    }

    private fun swipe(from: Float, to: Float) = touch(GestureDescription.StrokeDescription(
        middle(from).apply { lineTo(resources.displayMetrics.widthPixels / 2f, resources.displayMetrics.heightPixels * to) }, 0, 300))

    /** The phone's own clock app runs the timer, so it still rings if this app is stopped. */
    private fun setTimer(seconds: Int): Boolean = try {
        startActivity(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        timerEnds = SystemClock.elapsedRealtime() + seconds * 1000L
        say("Timer: ${timerText(seconds)}") // Numbers are easy to mishear, so show what was understood.
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    /**
     * Android lets apps silence a timer that rings, but not cancel one that still runs.
     * For a running timer, this opens the clock's timer page, where it can be stopped.
     */
    private fun stopTimer(): Boolean {
        val running = SystemClock.elapsedRealtime() < timerEnds
        if (!running && openClock(AlarmClock.ACTION_DISMISS_TIMER)) return true
        return openClock(AlarmClock.ACTION_SHOW_TIMERS).also { if (it && running) say("Stop it here") }
    }

    private fun openClock(action: String): Boolean = try {
        startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    private fun tap(at: Point) = touch(GestureDescription.StrokeDescription(Path().apply { moveTo(at.x, at.y) }, 0, 50))

    /** Two short taps, 100 ms apart, at the cursor or in the middle of the screen. */
    private fun doubleTap(): Boolean {
        val path = if (!cursor.isOn) middle(0.5f) else cursor.target()?.let { Path().apply { moveTo(it.x, it.y) } } ?: return false
        return touch(GestureDescription.StrokeDescription(path, 0, 50), GestureDescription.StrokeDescription(path, 150, 50))
    }

    private fun middle(height: Float) = Path().apply {
        moveTo(resources.displayMetrics.widthPixels / 2f, resources.displayMetrics.heightPixels * height)
    }

    private fun touch(vararg strokes: GestureDescription.StrokeDescription): Boolean {
        val gesture = GestureDescription.Builder().apply { strokes.forEach { addStroke(it) } }.build()
        return dispatchGesture(gesture, null, null)
    }

    companion object {
        /** True after a bank app opened, until the user turns the access on again. */
        @Volatile var offForBank = false
            private set
        private const val OPPO_FLOATING = 100
        private const val FREEFORM = 5 // Android's number for a floating window.

        /** Null while Accessibility access is off. */
        @Volatile var instance: ActionService? = null
            private set
    }
}
