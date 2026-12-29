package com.headsup.assistant

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** The small window drawn over other apps: "Listening", the 3 choices, and the full app list. Main thread only. */
class ChoicePanel(private val service: AccessibilityService) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private var shown: View? = null

    fun showMessage(message: String) = show(column(message), touchable = false)

    fun showChoices(heard: String, choices: List<AppEntry>, onOther: () -> Unit, onPick: (AppEntry?) -> Unit) {
        val panel = column("I heard: \"$heard\"")
        choices.forEachIndexed { i, app -> panel.addButton("${i + 1}. ${app.label}") { onPick(app) } }
        panel.addButton("Other app") { onOther() }
        panel.addButton("None") { onPick(null) }
        show(panel, touchable = true)
    }

    fun showAllApps(apps: List<AppEntry>, onPick: (AppEntry?) -> Unit) {
        val panel = column("Pick the app")
        panel.addButton("Close") { onPick(null) }
        apps.sortedBy { it.label.lowercase() }.forEach { app -> panel.addButton(app.label) { onPick(app) } }
        show(ScrollView(service).apply { addView(panel) }, touchable = true)
    }

    fun hide() {
        shown?.let { windows.removeView(it) }
        shown = null
    }

    private fun show(view: View, touchable: Boolean) {
        hide()
        val touch = if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val size = service.resources.displayMetrics
        val params = WindowManager.LayoutParams(
            minOf(size.widthPixels * 9 / 10, dp(420)),
            if (view is ScrollView) size.heightPixels * 7 / 10 else WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or touch,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.CENTER }
        view.background = GradientDrawable().apply { setColor(Color.rgb(24, 28, 36)); cornerRadius = dp(20).toFloat() }
        windows.addView(view, params)
        shown = view
    }

    private fun column(title: String) = LinearLayout(service).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(16), dp(20), dp(16))
        addView(TextView(service).apply { text = title; textSize = 18f; setTextColor(Color.WHITE) })
    }

    private fun LinearLayout.addButton(label: String, onClick: () -> Unit) = addView(Button(service).apply {
        text = label
        textSize = 18f
        isAllCaps = false
        minHeight = dp(52)
        setOnClickListener { onClick() }
    })

    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).toInt()
}
