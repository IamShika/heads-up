package com.headsup.assistant

import android.Manifest.permission.CAMERA
import android.Manifest.permission.POST_NOTIFICATIONS
import android.Manifest.permission.RECORD_AUDIO
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** The orb with Start and Stop, the first setup, and below them everything the app can do. */
class MainActivity : Activity() {
    private val ui by lazy { Ui(this) }
    private val saved by lazy { getSharedPreferences("setup", MODE_PRIVATE) }
    private val orb by lazy { OrbView(this, ::look) }
    private val stars by lazy { StarsView(this) }
    private val scroll by lazy { ScrollView(this) }
    private val status by lazy { ui.centered(ui.text("", 28f, R.color.on_surface)).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE } }
    private val hint by lazy { ui.centered(ui.text("", 16f, R.color.on_surface_soft)) }
    private val buttons by lazy { FrameLayout(this) }
    private lateinit var body: LinearLayout
    private val main = Handler(Looper.getMainLooper())

    /** The setup step on the screen, or null when the setup is over. */
    private var step: Setup? = null
    private var access = Access(mic = false, actions = false)
    private var wakesBefore = 0
    private var helpOpen = false // The way out of the grey switch leads through the settings and back, so it must stay open.
    private var drawnStatus: Any? = null
    private var drawnBody: Any? = null

    // Android and the service report changes late, so the page looks for them while it is open.
    private val refresh = object : Runnable {
        override fun run() {
            update()
            main.postDelayed(this, 200)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        access = access()
        if (!saved.getBoolean("done", false)) step = firstStep(access)
        wakesBefore = ListenService.wakes
        buildPage()
    }

    /** From back to front: stars, the page that scrolls, the bar with the name, and the orb, which flies into the bar. */
    private fun buildPage() {
        val screen = resources.displayMetrics
        val side = maxOf(ui.dp(20), (screen.widthPixels - ui.dp(600)) / 2) // Wide screens get more space, so lines stay easy to read.
        val orbSize = minOf(screen.widthPixels, ui.dp(380), screen.heightPixels * 6 / 10)
        val barHeight = ui.dp(64)
        body = ui.column()
        val page = ui.column().apply {
            setPadding(side, barHeight, side, ui.dp(32))
            clipToPadding = false
            addView(View(context).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO // Start does the same.
                setOnClickListener { touchOrb() }
            }, LinearLayout.LayoutParams(MATCH_PARENT, orbSize * 84 / 100))
            add(body)
        }
        scroll.apply { isVerticalScrollBarEnabled = false; addView(page) }
        val bar = ui.row().apply {
            setPadding(side, 0, side, 0)
            addView(ui.title("Heads Up"))
            setOnClickListener { scroll.smoothScrollTo(0, 0) }
            isClickable = false // Only once the page is under it, see placeOrb.
        }
        val front = FrameLayout(this).apply {
            fitsSystemWindows = true
            addView(scroll)
            addView(bar, FrameLayout.LayoutParams(MATCH_PARENT, barHeight))
            addView(orb, FrameLayout.LayoutParams(orbSize, orbSize, Gravity.CENTER_HORIZONTAL).apply { topMargin = barHeight - orbSize * 6 / 100 })
        }
        scroll.setOnScrollChangeListener { _, _, y, _, _ -> placeOrb(y, orbSize, side, bar) }
        setContentView(FrameLayout(this).apply { addView(stars, FrameLayout.LayoutParams(MATCH_PARENT, screen.heightPixels * 5 / 4)); addView(front) })
    }

    /** While the page scrolls, the orb shrinks and flies into the bar on a curved path, so it stays in sight. */
    private fun placeOrb(y: Int, size: Int, side: Int, bar: View) {
        val way = (y / (size * 0.84f)).coerceIn(0f, 1f)
        val small = ui.dp(36) / (size * OrbView.PLANET)
        orb.scaleX = 1 + (small - 1) * way
        orb.scaleY = orb.scaleX
        orb.translationX = (scroll.width / 2f - side - ui.dp(18)) * way * way
        orb.translationY = (bar.height / 2f - (orb.top + size / 2f)) * way
        bar.setBackgroundColor(getColor(R.color.surface) and 0xFFFFFF or ((255 * way).toInt() shl 24))
        // Once the page is under the bar, the bar takes the touch, or it would press a hidden button.
        bar.isClickable = way > 0f
        stars.translationY = -y * 0.06f
        stars.alpha = 1 - 0.6f * way // Now there are words in front of the bright ones.
    }

    private fun look(): OrbLook {
        val status = ListenService.status
        val dawn = if (step != null && status == null) step!!.ordinal * 0.3f else dawnFor(status)
        return OrbLook(dawn, status != null && ListenService.heard, if (status != null) ListenService.loudness else 0f)
    }

    private fun touchOrb() {
        if (step == null && ListenService.status == null && access.mic && access.actions) ListenService.start(this) else orb.poke()
    }

    override fun onResume() {
        super.onResume()
        drawnBody = null // Names and shortcuts may have changed.
        allowCameraInService() // It may have been allowed in the phone's settings.
        refresh.run()
    }

    override fun onPause() {
        main.removeCallbacks(refresh)
        super.onPause()
    }

    private fun access() = Access(micGranted(), ActionService.instance != null)

    /** Draws only what changed. */
    private fun update() {
        val before = access
        access = access()
        val oldStep = step
        step = step?.let { nextStep(it, before, access) }
        val wanted = listOf(step, access, cameraGranted(), step == Setup.WAKE && awake(), if (step == Setup.WAKE) ListenService.status else null)
        if (wanted != drawnBody) {
            drawnBody = wanted
            drawBody()
            if (step != oldStep) arrive()
        }
        val now = listOf(ListenService.status, ListenService.heard, ListenService.lastCommand, access, step)
        if (now != drawnStatus) {
            drawnStatus = now
            if (step == null) drawStatus()
            orb.invalidate() // It rests while the app is off.
        }
    }

    /** New content comes up from below, like everything here. */
    private fun arrive() {
        scroll.scrollTo(0, 0)
        body.alpha = 0f
        body.translationY = ui.dp(32).toFloat()
        body.animate().alpha(1f).translationY(0f).setDuration(420).setInterpolator(DecelerateInterpolator(2.5f)).start()
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<String>, results: IntArray) {
        // After two refusals Android stops asking, so the only way left is the app's settings page.
        val wanted = if (code == ASK_CAMERA) CAMERA else RECORD_AUDIO
        if (permissions.isNotEmpty() && !granted(wanted) && !shouldShowRequestPermissionRationale(wanted)) openAppSettings()
        allowCameraInService()
        update()
    }

    private fun drawBody() {
        body.removeAllViews()
        step?.let { return drawSetup(it) }
        for (view in listOf(status, hint, buttons)) (view.parent as? LinearLayout)?.removeView(view)
        body.add(status)
        body.add(hint, above = 6)
        body.addView(buttons, LinearLayout.LayoutParams(ui.dp(240), WRAP_CONTENT).apply { topMargin = ui.dp(20); gravity = Gravity.CENTER_HORIZONTAL })
        drawnStatus = null
        if (!access.mic) drawStep("Allow the microphone", MIC_WHY) { addMicButton() }
        if (!access.actions) drawStep("Turn on Accessibility access", ACTIONS_WHY) { addActionsButtons() }
        if (!cameraGranted()) drawCursor() // First, so "Allow camera" is easy to find.
        drawCommands()
        if (cameraGranted()) drawCursor()
        drawBanks()
        drawLearnedNames()
        body.add(ui.textButton("Show the setup again") { go(Setup.HEAR) }, above = 32)
    }

    private fun drawStatus() {
        val now = ListenService.status
        val canStart = access.mic && access.actions
        change(status, when {
            now == null -> "Off"
            ListenService.heard -> "I'm listening"
            now == ListenService.READY -> "Say \"heads up\"" // One line, so the page does not jump.
            else -> now
        })
        val last = ListenService.lastCommand?.let { "Last heard: $it" }
        change(hint, when {
            now == null && !canStart -> "Finish the setup below first."
            now == null -> "Press Start, or touch the planet."
            ListenService.heard -> "Say a command now."
            now == ListenService.READY -> last ?: "Speak when the planet turns orange."
            else -> last.orEmpty()
        })
        buttons.removeAllViews()
        buttons.addView(if (now != null) ui.quietButton("Stop") { ListenService.stop(this) }
            else ui.primaryButton("Start") { ListenService.start(this) }.apply {
                isEnabled = canStart
                alpha = if (canStart) 1f else 0.38f
            })
    }

    /** New words rise into place. */
    private fun change(view: TextView, words: String) {
        if (view.text.toString() == words) return
        val first = view.text.isEmpty()
        view.text = words
        if (first) return
        view.alpha = 0f
        view.translationY = ui.dp(12).toFloat()
        view.animate().alpha(1f).translationY(0f).setDuration(260).setInterpolator(DecelerateInterpolator(2f)).start()
    }

    private fun awake() = ListenService.wakes > wakesBefore

    private fun go(to: Setup?) {
        if (to == null) saved.edit().putBoolean("done", true).apply()
        if (to == Setup.WAKE) wakesBefore = ListenService.wakes
        step = to
        drawnBody = null
        update()
        arrive()
    }

    private fun drawSetup(now: Setup) {
        body.add(PlanetsView(this, now.ordinal, Setup.entries.size))
        fun say(title: String, words: String) {
            body.add(ui.centered(ui.text(title, 28f, R.color.on_surface)).apply {
                isAccessibilityHeading = true
                accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            }, above = 16)
            body.add(ui.centered(ui.body(words)), above = 8)
        }
        val actions = ui.column()
        when (now) {
            Setup.HEAR -> {
                say("Let it hear you", MIC_WHY)
                if (access.mic) actions.add(ui.primaryButton("Next") { go(Setup.ACT) }) else actions.addMicButton()
            }
            Setup.ACT -> {
                say("Let it use the phone for you", ACTIONS_WHY)
                if (access.actions) actions.add(ui.primaryButton("Next") { go(Setup.WAKE) }) else actions.addActionsButtons()
            }
            Setup.WAKE -> when {
                awake() -> {
                    say("It heard you!", "Every time: say \"heads up\", wait for the orange, then say what you want. Try \"heads up\", then \"screenshot\".")
                    actions.add(ui.primaryButton("Finish") { go(null) })
                }
                ListenService.status == null -> {
                    say("Wake your planet", "Start it, then say \"heads up\".")
                    actions.add(ui.primaryButton("Start") { ListenService.start(this) })
                }
                ListenService.status == ListenService.READY ->
                    say("Say \"heads up\"", "The planet ripples when it hears your voice, and turns orange when it understands. If nothing happens, come closer and say it again.")
                else -> {
                    say("Not listening yet", ListenService.status.orEmpty())
                    actions.add(ui.quietButton("Stop") { ListenService.stop(this) })
                }
            }
        }
        body.add(actions, above = 24)
        if (!awake() || now != Setup.WAKE) body.add(ui.textButton("Skip the setup") { go(null) }, above = 4)
    }

    private fun LinearLayout.addMicButton() = add(ui.primaryButton("Allow microphone and notifications") { askPermissions() })

    /** Android blocks this switch for apps from outside the Play Store, so the way around it is one touch away. */
    private fun LinearLayout.addActionsButtons() {
        add(ui.primaryButton("Open Accessibility settings") { startActivity(accessibilitySettings(this@MainActivity)) })
        val help = ui.column().apply {
            visibility = if (helpOpen) View.VISIBLE else View.GONE
            add(ui.body("1. Tap the grey switch once and close the message.\n2. Open App settings with the button below.\n" +
                "3. Tap the three dots, then \"Allow restricted settings\".\n4. Come back and turn the switch on."), above = 8)
            add(ui.textButton("App settings") { openAppSettings() }, above = 4)
        }
        add(ui.textButton("Is the switch grey?") {
            helpOpen = !helpOpen
            help.visibility = if (helpOpen) View.VISIBLE else View.GONE
        }, above = 4)
        add(help)
    }

    private fun drawStep(title: String, why: String, buttons: LinearLayout.() -> Unit) {
        body.add(ui.title(title), above = 32)
        body.add(ui.body(why), above = 4)
        body.add(ui.column().apply(buttons), above = 16)
    }

    private fun drawCommands() {
        body.add(ui.title("What you can say"), above = 32)
        body.add(ui.column().apply {
            background = ui.shape(R.color.group, 24)
            setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(8))
            for ((phrase, effect) in COMMANDS) add(ui.row().apply {
                setPadding(0, ui.dp(10), 0, ui.dp(10))
                addView(ui.strong(phrase), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = ui.dp(12) })
                addView(ui.small(effect), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1.3f))
            })
        }, above = 12)
        body.add(ui.small("After \"scroll down\" or \"scroll up\", keep saying scroll down, scroll up or double tap. " +
            "It ends with \"stop\" or \"heads up\"."), above = 12)
    }

    private fun drawCursor() {
        body.add(ui.title("Head cursor"), above = 32)
        body.add(ui.body("Say \"heads up\", then \"cursor\". Point your nose at the dots once, then move the cursor with your head. It snaps to buttons and app icons. " +
            "The camera is on only while the cursor is on, and no picture is saved."), above = 4)
        if (cameraGranted()) body.add(ui.small("While it is on, say: click, double tap, up, down, slower, faster, go back, go home, reset, calibrate or exit."), above = 8)
        else body.add(ui.primaryButton("Allow camera") { requestPermissions(arrayOf(CAMERA), ASK_CAMERA) }, above = 16)
    }

    private fun drawBanks() {
        body.add(ui.title("Bank apps"), above = 32)
        body.add(ui.body("Banks do not trust apps with Accessibility access. So when a bank app opens, Heads Up turns itself off completely.\n\n" +
            if (volumeShortcutIsSet(this)) "To turn it on again, hold both volume keys for 3 seconds. Your shortcut is set up."
            else "To turn it on again, tap the Heads Up notification.\n\nQuicker: set up a shortcut once. Open Accessibility settings, choose " +
                "Heads Up, then its shortcut, then the volume keys. After that, holding both volume keys for 3 seconds is enough."), above = 4)
        body.add(ui.textButton("Open Accessibility settings") { startActivity(accessibilitySettings(this)) }, above = 4)
        body.add(ui.textButton("Choose bank apps") { startActivity(Intent(this, BankActivity::class.java)) }, above = 4)
    }

    private fun drawLearnedNames() {
        body.add(ui.title("Learned names"), above = 32)
        val learned = learnedNames(this)
        if (learned.all().isEmpty()) body.add(ui.body("When you pick an app from the choices, the words you said are saved here."), above = 4)
        for ((words, component) in learned.all().toSortedMap())
            body.add(ui.appRow("\"$words\"", "opens ${labelOf(component)}\n${component.substringBefore('/')}", ui.iconOf(component)).apply {
                addView(ui.iconButton(R.drawable.ic_delete, "Forget \"$words\"") { learned.forget(words); drawnBody = null; update() })
            }, above = 4)
    }

    /** A running service must tell Android again that it may now use the camera. */
    private fun allowCameraInService() { if (cameraGranted() && ListenService.status != null) ListenService.start(this) }

    private fun granted(permission: String) = checkSelfPermission(permission) == PERMISSION_GRANTED
    private fun micGranted() = granted(RECORD_AUDIO)
    private fun cameraGranted() = granted(CAMERA)

    private fun askPermissions() = requestPermissions(
        if (Build.VERSION.SDK_INT >= 33) arrayOf(RECORD_AUDIO, POST_NOTIFICATIONS) else arrayOf(RECORD_AUDIO), ASK_MIC)

    private fun openAppSettings() =
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))

    private fun labelOf(component: String): String = try {
        packageManager.getActivityInfo(ComponentName.unflattenFromString(component)!!, 0).loadLabel(packageManager).toString()
    } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
        "an app that was removed"
    }

    private companion object {
        const val ASK_MIC = 0
        const val ASK_CAMERA = 1
        const val MIC_WHY = "Heads Up listens on this phone only. It has no internet access."
        const val ACTIONS_WHY = "Accessibility access lets the app take screenshots, go back, go home, scroll, tap, lock and open apps for you. " +
            "While the head cursor is on, it looks for buttons on the screen to snap to them. It uses only where they are, and it has no internet access."
        val COMMANDS = listOf(
            "open [app name]" to "Opens the app",
            "pop [app name]" to "In a floating window",
            "wrong app" to "Lets you pick again",
            "screenshot" to "Saves the screen",
            "scroll down" to "Swipes, then waits for more",
            "scroll up" to "Swipes, then waits for more",
            "double tap" to "Taps the middle twice",
            "set timer for five minutes" to "Hours and seconds work too",
            "timer stop" to "Silences it, or opens the clock",
            "cursor" to "Move with your head",
            "lock" to "Locks the screen",
            "go back" to "Or just \"back\"",
            "go home" to "Or just \"home\"",
        )
    }
}
