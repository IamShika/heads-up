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
import android.view.View
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView

/** Setup steps, Start and Stop, and the learned names. */
class MainActivity : Activity() {
    private val ui by lazy { Ui(this) }
    private lateinit var page: LinearLayout
    private val main = Handler(Looper.getMainLooper())
    private var drawn: Any? = null
    // Android and the service report changes late, so the page checks once a second while it is open.
    private val refresh = object : Runnable {
        override fun run() {
            if (drawn != state()) draw()
            main.postDelayed(this, 1000)
        }
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // Side space grows on wide screens, so lines stay easy to read.
        val side = maxOf(ui.dp(20), (resources.displayMetrics.widthPixels - ui.dp(600)) / 2)
        page = ui.column().apply { setPadding(side, ui.dp(24), side, ui.dp(32)) }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(page) })
    }

    override fun onResume() {
        super.onResume()
        draw()
        allowCameraInService() // It may have been allowed in the phone's settings.
        main.postDelayed(refresh, 1000)
    }

    override fun onPause() {
        main.removeCallbacks(refresh)
        super.onPause()
    }

    private fun state() = listOf(micGranted(), cameraGranted(), ActionService.instance != null, ListenService.status, ListenService.lastCommand)

    override fun onRequestPermissionsResult(code: Int, permissions: Array<String>, results: IntArray) {
        // After two refusals Android stops asking, so the only way left is the app's settings page.
        val wanted = if (code == ASK_CAMERA) CAMERA else RECORD_AUDIO
        if (permissions.isNotEmpty() && !granted(wanted) && !shouldShowRequestPermissionRationale(wanted)) openAppSettings()
        allowCameraInService()
        draw()
    }

    private fun draw() {
        page.removeAllViews()
        drawn = state()
        val actionsOn = ActionService.instance != null
        page.add(ui.headline("Heads Up"))
        drawStatus(canStart = micGranted() && actionsOn)
        if (!micGranted()) drawStep("Allow the microphone", "Heads Up listens on this phone only. It has no internet access.") {
            add(ui.primaryButton("Allow microphone and notifications") { askPermissions() })
        }
        if (!actionsOn) drawStep("Turn on Accessibility access",
            "Lets the app take screenshots, go back, go home, scroll, tap, lock and open apps for you. While the head cursor is on, it looks for buttons on the screen to snap to them. It uses only where they are, and it has no internet access.\n\n" +
                "If the switch is grey, tap it once and close the message. Then open App settings, tap the three dots, " +
                "and choose \"Allow restricted settings\". Then come back and turn the switch on.") {
            add(ui.primaryButton("Open Accessibility settings") { startActivity(accessibilitySettings(this@MainActivity)) })
            add(ui.textButton("App settings") { openAppSettings() }, above = 4)
        }
        if (!cameraGranted()) drawCursor() // First, so "Allow camera" is easy to find.
        drawCommands()
        if (cameraGranted()) drawCursor()
        drawBanks()
        drawLearnedNames()
    }

    private fun drawStatus(canStart: Boolean) {
        val status = ListenService.status
        val listening = status == ListenService.READY
        val color = if (listening) R.color.on_state else R.color.on_surface
        page.add(ui.column().apply {
            background = ui.shape(if (listening) R.color.state else R.color.group, 28)
            setPadding(ui.dp(24), ui.dp(24), ui.dp(24), ui.dp(24))
            add(ui.text(status ?: "Off", 24f, color).apply { accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE })
            val hint = when {
                listening -> "Speak when you see the orange dot."
                status == null && canStart -> "Press Start to listen for \"heads up\"."
                status == null -> "Finish the setup below first."
                else -> null // The other statuses say it all.
            }
            if (hint != null) add(ui.text(hint, 16f, color), above = 4)
            ListenService.lastCommand?.let { add(ui.text("Last heard: $it", 14f, color), above = 12) }
            if (status != null) add(ui.primaryButton("Stop") { ListenService.stop(this@MainActivity) }, above = 20)
            else add(ui.primaryButton("Start") { ListenService.start(this@MainActivity) }.apply {
                isEnabled = canStart
                alpha = if (canStart) 1f else 0.38f
            }, above = 20)
        }, above = 20)
    }

    private fun drawStep(title: String, why: String, buttons: LinearLayout.() -> Unit) {
        page.add(ui.title(title), above = 32)
        page.add(ui.body(why), above = 4)
        page.add(ui.column().apply(buttons), above = 16)
    }

    private fun drawCommands() {
        page.add(ui.title("What you can say"), above = 32)
        page.add(ui.column().apply {
            background = ui.shape(R.color.group, 24)
            setPadding(ui.dp(20), ui.dp(8), ui.dp(20), ui.dp(8))
            for ((phrase, effect) in COMMANDS) add(ui.row().apply {
                setPadding(0, ui.dp(10), 0, ui.dp(10))
                addView(ui.strong(phrase), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = ui.dp(12) })
                addView(ui.small(effect), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1.3f))
            })
        }, above = 12)
        page.add(ui.small("After \"scroll down\" or \"scroll up\", keep saying scroll down, scroll up or double tap. " +
            "It ends with \"stop\" or \"heads up\"."), above = 12)
    }

    private fun drawCursor() {
        page.add(ui.title("Head cursor"), above = 32)
        page.add(ui.body("Say \"heads up\", then \"cursor\". Point your nose at the dots once, then move the cursor with your head. It snaps to buttons and app icons. " +
            "The camera is on only while the cursor is on, and no picture is saved."), above = 4)
        if (cameraGranted()) page.add(ui.small("While it is on, say: click, double tap, up, down, slower, faster, go back, go home, reset, calibrate or exit."), above = 8)
        else page.add(ui.primaryButton("Allow camera") { requestPermissions(arrayOf(CAMERA), ASK_CAMERA) }, above = 16)
    }

    private fun drawBanks() {
        page.add(ui.title("Bank apps"), above = 32)
        page.add(ui.body("Banks do not trust apps with Accessibility access. So when a bank app opens, Heads Up turns itself off completely.\n\n" +
            if (volumeShortcutIsSet(this)) "To turn it on again, hold both volume keys for 3 seconds. Your shortcut is set up."
            else "To turn it on again, tap the Heads Up notification.\n\nQuicker: set up a shortcut once. Open Accessibility settings, choose " +
                "Heads Up, then its shortcut, then the volume keys. After that, holding both volume keys for 3 seconds is enough."), above = 4)
        page.add(ui.textButton("Open Accessibility settings") { startActivity(accessibilitySettings(this)) }, above = 4)
        page.add(ui.textButton("Choose bank apps") { startActivity(Intent(this, BankActivity::class.java)) }, above = 4)
    }

    private fun drawLearnedNames() {
        page.add(ui.title("Learned names"), above = 32)
        val learned = learnedNames(this)
        if (learned.all().isEmpty()) page.add(ui.body("When you pick an app from the choices, the words you said are saved here."), above = 4)
        for ((words, component) in learned.all().toSortedMap())
            page.add(ui.appRow("\"$words\"", "opens ${labelOf(component)}\n${component.substringBefore('/')}", ui.iconOf(component)).apply {
                addView(ui.iconButton(R.drawable.ic_delete, "Forget \"$words\"") { learned.forget(words); draw() })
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
