package com.headsup.assistant

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/** The small window drawn over other apps: "Listening", the 3 choices, and the full app list. Main thread only. */
class ChoicePanel(private val service: AccessibilityService) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private var shown: View? = null

    fun showMessage(message: String) = show(column(message), touchable = false)

    fun showChoices(heard: String, choices: List<AppEntry>, onOther: () -> Unit, onPick: (AppEntry?) -> Unit) {
        val panel = column("I heard: \"$heard\"")
        choices.forEachIndexed { i, app -> panel.addView(appRow("${i + 1}. ${app.label}", app) { onPick(app) }) }
        panel.addButton("Other app") { onOther() }
        panel.addButton("None") { onPick(null) }
        show(panel, touchable = true)
    }

    fun showAllApps(apps: List<AppEntry>, onPick: (AppEntry?) -> Unit) {
        val panel = column("Pick the app")
        panel.addButton("Close") { onPick(null) }
        val sorted = apps.sortedBy { it.label.lowercase() }
        // A list builds only the rows on screen, because loading every icon at once would freeze the phone.
        val list = ListView(service).apply {
            adapter = object : ArrayAdapter<AppEntry>(service, 0, sorted) {
                override fun getView(position: Int, old: View?, parent: ViewGroup) =
                    sorted[position].let { app -> appRow(app.label, app) { onPick(app) } }
            }
        }
        panel.addView(list, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        show(panel, touchable = true, tall = true)
    }

    fun hide() {
        shown?.let { windows.removeView(it) }
        shown = null
    }

    private fun show(view: View, touchable: Boolean, tall: Boolean = false) {
        hide()
        val touch = if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        val size = service.resources.displayMetrics
        val params = WindowManager.LayoutParams(
            minOf(size.widthPixels * 9 / 10, dp(420)),
            if (tall) size.heightPixels * 7 / 10 else WRAP_CONTENT,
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

    /** Icon, name and package name, so apps with the same name can be told apart. */
    private fun appRow(title: String, app: AppEntry, onClick: () -> Unit) = LinearLayout(service).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(64)
        setPadding(0, dp(8), 0, dp(8))
        addView(ImageView(service).apply { setImageDrawable(iconOf(app)) }, LinearLayout.LayoutParams(dp(44), dp(44)))
        addView(TextView(service).apply {
            text = SpannableStringBuilder(title).append('\n')
                .append(app.packageName, RelativeSizeSpan(0.72f), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            textSize = 18f
            setTextColor(Color.WHITE)
            setPadding(dp(14), 0, 0, 0)
        })
        setOnClickListener { onClick() }
    }

    private fun iconOf(app: AppEntry) = try {
        service.packageManager.getActivityIcon(ComponentName.unflattenFromString(app.component)!!)
    } catch (e: PackageManager.NameNotFoundException) {
        service.packageManager.defaultActivityIcon // Removed a moment ago.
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
