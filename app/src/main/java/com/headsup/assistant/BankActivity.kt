package com.headsup.assistant

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Switch
import kotlin.concurrent.thread

/** Choose the apps for which Heads Up turns itself off. Marked apps come first. */
class BankActivity : Activity() {
    private val ui by lazy { Ui(this) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val page = ui.column().apply { fitsSystemWindows = true }
        val list = ListView(this).apply { divider = null }
        for ((words, above) in listOf(ui.headline("Bank apps") to 24,
            ui.body("When you open an app that is turned on here, Heads Up turns itself off completely. You turn it on again.") to 8)) {
            words.setPadding(ui.dp(20), 0, ui.dp(20), 0)
            page.add(words, above)
        }
        page.addView(list, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f).apply { topMargin = ui.dp(12) })
        setContentView(page)
        // Loading every app name can take a second, so not on the main thread.
        thread {
            val choices = BankChoices(this).all()
            val apps = installedApps(this).distinctBy { it.packageName }.filter { it.packageName != packageName }
                .sortedWith(compareBy({ !isBank(it, choices) }, { it.label.lowercase() }))
            runOnUiThread { if (!isDestroyed) list.adapter = Rows(apps) }
        }
    }

    private inner class Rows(private val apps: List<AppEntry>) : ArrayAdapter<AppEntry>(this, 0, apps) {
        override fun getView(position: Int, old: View?, parent: ViewGroup): View {
            val app = apps[position]
            val switch = Switch(context).apply {
                isChecked = isBank(app, BankChoices(context).all())
                isClickable = false // The whole row is the button.
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            return ui.appRow(app.label, app.packageName, ui.iconOf(app.component)).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(ui.dp(20), 0, ui.dp(20), 0)
                addView(switch, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
                background = ui.ripple(R.color.on_surface, null, 0)
                fun describe() { stateDescriptionCompat(if (switch.isChecked) "on" else "off") }
                describe()
                setOnClickListener {
                    switch.isChecked = !switch.isChecked
                    BankChoices(context).set(app.packageName, switch.isChecked)
                    describe()
                }
            }
        }
    }

    private fun View.stateDescriptionCompat(state: String) {
        if (android.os.Build.VERSION.SDK_INT >= 30) stateDescription = state
    }
}
