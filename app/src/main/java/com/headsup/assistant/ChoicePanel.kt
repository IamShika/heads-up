package com.headsup.assistant

import android.accessibilityservice.AccessibilityService
import android.content.res.ColorStateList
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView

/** What is drawn over other apps: a message at the top, or a sheet with choices at the bottom. Main thread only. */
class ChoicePanel(private val service: AccessibilityService) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val ui = Ui(service)
    private var shown: View? = null

    fun showMessage(message: String, details: String? = null) {
        val pill = ui.row().apply {
            background = ui.shape(R.color.state, 28)
            setPadding(ui.dp(16), ui.dp(12), ui.dp(24), ui.dp(12))
            addView(ImageView(service).apply {
                setImageResource(R.drawable.ic_mic)
                imageTintList = ColorStateList.valueOf(service.getColor(R.color.on_state))
            }, LinearLayout.LayoutParams(ui.dp(24), ui.dp(24)).apply { marginEnd = ui.dp(12) })
            addView(ui.column().apply {
                addView(ui.text(message, 16f, R.color.on_state, medium = true))
                if (details != null) addView(ui.text(details, 14f, R.color.on_state))
            })
        }
        show(pill, WindowManager.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            flags = WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            windowAnimations = android.R.style.Animation_Toast
        })
    }

    fun showChoices(heard: String, choices: List<AppEntry>, onOther: () -> Unit, onPick: (AppEntry?) -> Unit) {
        val sheet = sheet("Which app?", "I heard \"$heard\". Say the number, or tap.")
        choices.forEachIndexed { i, app -> sheet.add(appButton("${i + 1}. ${app.label}", app, onPick), above = if (i == 0) 8 else 0) }
        sheet.add(ui.row().apply {
            gravity = Gravity.END
            setPadding(ui.dp(12), 0, ui.dp(12), 0)
            addView(ui.textButton("Other app") { onOther() })
            addView(ui.textButton("None") { onPick(null) }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { marginStart = ui.dp(8) })
        }, above = 8)
        showSheet(sheet, WRAP_CONTENT)
    }

    fun showAllApps(apps: List<AppEntry>, onPick: (AppEntry?) -> Unit) {
        val sorted = apps.sortedBy { it.label.lowercase() }
        val sheet = sheet("All apps", "Tap the right one. It will be remembered.")
        // A list builds only the rows on screen, because loading every icon at once would freeze the phone.
        val list = ListView(service).apply {
            divider = null
            adapter = object : ArrayAdapter<AppEntry>(service, 0, sorted) {
                override fun getView(position: Int, old: View?, parent: ViewGroup): View =
                    appButton(sorted[position].label, sorted[position], onPick)
            }
        }
        sheet.addView(list, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = ui.dp(8) })
        sheet.add(ui.row().apply {
            gravity = Gravity.END
            setPadding(ui.dp(12), 0, ui.dp(12), 0)
            addView(ui.textButton("Close") { onPick(null) })
        }, above = 8)
        showSheet(sheet, service.resources.displayMetrics.heightPixels * 7 / 10)
    }

    fun hide() {
        shown?.let { windows.removeView(it) }
        shown = null
    }

    private fun sheet(title: String, hint: String) = ui.column().apply {
        background = ui.shape(R.color.group, 28)
        setPadding(0, ui.dp(24), 0, ui.dp(12))
        for (words in listOf(ui.title(title), ui.small(hint))) {
            words.setPadding(ui.dp(24), 0, ui.dp(24), ui.dp(4))
            addView(words)
        }
    }

    private fun appButton(name: String, app: AppEntry, onPick: (AppEntry?) -> Unit) =
        ui.appRow(name, app.packageName, ui.iconOf(app.component)).apply {
            setPadding(ui.dp(24), 0, ui.dp(24), 0)
            background = ui.ripple(R.color.on_surface, null, 0)
            setOnClickListener { onPick(app) }
        }

    private fun showSheet(sheet: View, height: Int) =
        show(sheet, WindowManager.LayoutParams(minOf(service.resources.displayMetrics.widthPixels - ui.dp(24), ui.dp(480)), height).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            windowAnimations = android.R.style.Animation_InputMethod
        })

    private fun show(view: View, params: WindowManager.LayoutParams) {
        hide()
        params.type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        params.flags = params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        params.format = PixelFormat.TRANSLUCENT
        params.y = ui.dp(12)
        windows.addView(view, params)
        shown = view
    }
}
