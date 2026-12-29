package com.headsup.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.view.accessibility.AccessibilityEvent

/** Does what was asked. Android runs it while Accessibility access is on. Main thread only. */
class ActionService : AccessibilityService() {
    private val panel by lazy { ChoicePanel(this) }
    private val learned by lazy { learnedNames(this) }
    private val main = Handler(Looper.getMainLooper())
    private var choices = emptyList<AppEntry>()
    private var lastHeard: String? = null
    private var lastOpened: AppEntry? = null

    /** True while the user can answer by voice. */
    @Volatile var waitingForChoice = false
        private set

    override fun onServiceConnected() { instance = this }

    /** Accessibility access was switched off. Our windows must go before Android takes the permission back. */
    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        closePanel()
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    fun showDot() = panel.showDot()
    fun fadeDot() = panel.fadeOut()
    fun showScrollMode() = panel.showMessage("Scroll mode")

    /** Returns false if it could not be done. */
    fun perform(command: Command, apps: List<AppEntry>): Boolean = when (command) {
        // The short wait lets the orange dot leave the screen first.
        Command.Screenshot -> main.postDelayed({ performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) }, 300)
        Command.Back -> performGlobalAction(GLOBAL_ACTION_BACK)
        Command.Home -> performGlobalAction(GLOBAL_ACTION_HOME)
        Command.ScrollDown -> swipe(from = 0.7f, to = 0.3f)
        Command.ScrollUp -> swipe(from = 0.3f, to = 0.7f)
        Command.DoubleTap -> doubleTap()
        Command.Stop -> true
        is Command.Timer -> setTimer(command.seconds)
        is Command.Open -> open(command.heard, apps)
        Command.WrongApp -> correctLast(apps)
    }

    fun answer(word: String) = when (word) {
        "one", "two", "three" -> choices.getOrNull(listOf("one", "two", "three").indexOf(word))?.let { pick(it) }
        else -> closePanel()
    }

    fun closePanel() {
        waitingForChoice = false
        panel.hide()
    }

    private fun open(heard: String, apps: List<AppEntry>): Boolean {
        lastHeard = heard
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
        )
        lastOpened = app
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false // Some apps list an icon that other apps may not open.
    }

    private fun swipe(from: Float, to: Float) = touch(GestureDescription.StrokeDescription(
        middle(from).apply { lineTo(resources.displayMetrics.widthPixels / 2f, resources.displayMetrics.heightPixels * to) }, 0, 300))

    /** The phone's own clock app runs the timer, so it still rings if this app is stopped. */
    private fun setTimer(seconds: Int): Boolean = try {
        startActivity(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        panel.showMessage("Timer: ${timerText(seconds)}") // Numbers are easy to mishear, so show what was understood.
        panel.fadeOut(afterMillis = 3000)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    /** Two short taps, 100 ms apart, in the middle of the screen. */
    private fun doubleTap() = touch(
        GestureDescription.StrokeDescription(middle(0.5f), 0, 50),
        GestureDescription.StrokeDescription(middle(0.5f), 150, 50),
    )

    private fun middle(height: Float) = Path().apply {
        moveTo(resources.displayMetrics.widthPixels / 2f, resources.displayMetrics.heightPixels * height)
    }

    private fun touch(vararg strokes: GestureDescription.StrokeDescription): Boolean {
        val gesture = GestureDescription.Builder().apply { strokes.forEach { addStroke(it) } }.build()
        return dispatchGesture(gesture, null, null)
    }

    companion object {
        /** Null while Accessibility access is off. */
        @Volatile var instance: ActionService? = null
            private set
    }
}
