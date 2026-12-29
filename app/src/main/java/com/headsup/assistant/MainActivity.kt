package com.headsup.assistant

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
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Setup steps, Start and Stop, and the learned names. */
class MainActivity : Activity() {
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
        page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 48, 48, 48) }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(page) })
    }

    override fun onResume() {
        super.onResume()
        draw()
        main.postDelayed(refresh, 1000)
    }

    override fun onPause() {
        main.removeCallbacks(refresh)
        super.onPause()
    }

    private fun state() = listOf(micGranted(), ActionService.instance != null, ListenService.status)

    override fun onRequestPermissionsResult(code: Int, permissions: Array<String>, results: IntArray) {
        // After two refusals Android stops asking, so the only way left is the app's settings page.
        if (permissions.isNotEmpty() && !micGranted() && !shouldShowRequestPermissionRationale(RECORD_AUDIO)) openAppSettings()
        draw()
    }

    private fun draw() {
        page.removeAllViews()
        drawn = state()
        val actionsOn = ActionService.instance != null
        text("Heads Up", 28f)
        text("Say \"heads up\", wait for the beep, then say a command. Everything stays on this phone.")

        text("1. Microphone: ${if (micGranted()) "on" else "needed"}", 20f)
        if (!micGranted()) button("Allow microphone and notifications") { askPermissions() }

        text("2. Accessibility access: ${if (actionsOn) "on" else "needed"}", 20f)
        if (!actionsOn) {
            text("Lets the app take screenshots, go back, go home, scroll and open apps for you. It cannot read your screen.")
            text("If the switch is grey, tap it once and close the message. Then open App settings below, tap the three dots, " +
                "and choose \"Allow restricted settings\". Then come back and turn the switch on.")
            button("Open Accessibility settings") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            button("App settings") { openAppSettings() }
        }

        val status = ListenService.status
        text("3. Status: ${status ?: "off"}", 20f)
        if (status != null) button("Stop") { ListenService.stop(this) }
        else button("Start", enabled = micGranted() && actionsOn) { ListenService.start(this) }

        text("Commands", 20f)
        text("screenshot\nopen [app name]\ngo back\ngo home\nscroll down\nscroll up\nwrong app")

        text("Learned names", 20f)
        val learned = learnedNames(this)
        if (learned.all().isEmpty()) text("Nothing yet. Your picks appear here.")
        for ((words, component) in learned.all().toSortedMap()) {
            text("\"$words\" opens ${labelOf(component)}")
            button("Delete \"$words\"") { learned.forget(words); draw() }
        }
    }

    private fun micGranted() = checkSelfPermission(RECORD_AUDIO) == PERMISSION_GRANTED

    private fun askPermissions() = requestPermissions(
        if (Build.VERSION.SDK_INT >= 33) arrayOf(RECORD_AUDIO, POST_NOTIFICATIONS) else arrayOf(RECORD_AUDIO), 0)

    private fun openAppSettings() =
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))

    private fun labelOf(component: String): String = try {
        packageManager.getActivityInfo(ComponentName.unflattenFromString(component)!!, 0).loadLabel(packageManager).toString()
    } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
        "an app that was removed"
    }

    private fun text(words: String, size: Float = 16f) =
        page.addView(TextView(this).apply { text = words; textSize = size; setPadding(0, 24, 0, 8) })

    private fun button(label: String, enabled: Boolean = true, onClick: () -> Unit) = page.addView(Button(this).apply {
        text = label
        isAllCaps = false
        isEnabled = enabled
        setOnClickListener { onClick() }
    })
}
