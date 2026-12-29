package com.headsup.assistant

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.InsetDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import kotlin.math.hypot

/** What is drawn over other apps: a message at the top, or a sheet with choices at the bottom. Main thread only. */
class ChoicePanel(private val service: AccessibilityService) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val ui = Ui(service)
    private var shown: View? = null

    /** A small see-through bubble. Touches go through it to the app below. */
    fun showMessage(message: String) {
        val bubble = ui.row().apply {
            background = ui.shape(R.color.bubble, 18).apply { setStroke(ui.dp(1), service.getColor(R.color.bubble_edge)) }
            setPadding(ui.dp(10), ui.dp(6), ui.dp(14), ui.dp(6))
            addView(ImageView(service).apply {
                setImageResource(R.drawable.ic_mic)
                imageTintList = ColorStateList.valueOf(service.getColor(R.color.on_bubble))
            }, LinearLayout.LayoutParams(ui.dp(18), ui.dp(18)).apply { marginEnd = ui.dp(6) })
            addView(ui.text(message, 14f, R.color.on_bubble, medium = true))
        }
        show(bubble, WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP, android.R.style.Animation_Toast,
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
    }

    /** A tiny orange sun: "heads up" was heard, say the command now. It ripples with the voice. */
    fun showDot() {
        val sun = sun().apply {
            background = InsetDrawable(ui.shape(R.color.dot_edge, 13), ui.dp(7)) // Keeps it visible on light and orange screens.
            scaleX = 0.4f
            scaleY = 0.4f
            animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(OvershootInterpolator(2f)).start()
        }
        show(sun, ui.dp(40), ui.dp(40), Gravity.TOP, animation = 0, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
    }

    private fun sun() = OrbView(service, tint = R.color.dot, night = R.color.sun_shade) { OrbLook(1f, true, ListenService.loudness) }
        .apply { startLit() }

    /** Fades out what is shown now, unless something else replaces it first. */
    fun fadeOut(afterMillis: Long = 0) {
        val view = shown ?: return
        // Not setStartDelay: phones with animations turned off would skip that wait.
        view.postDelayed({ view.animate().alpha(0f).scaleX(0.5f).scaleY(0.5f).setDuration(400).withEndAction { if (shown === view) hide() } }, afterMillis)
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

    /** The sun moves into the sheet and still shows the voice, because the answer can be spoken. */
    private fun sheet(title: String, hint: String) = Sheet(service, ui.dp(12 + SUN / 2).toFloat(), ui.dp(16 + SUN / 2).toFloat()).apply {
        background = StarrySheet(service.getColor(R.color.group), service.getColor(R.color.on_surface), ui.dp(28).toFloat(), ui.dp(1).toFloat())
        clipToOutline = true
        setPadding(0, ui.dp(16), 0, ui.dp(12))
        addView(ui.row().apply {
            setPadding(ui.dp(12), 0, ui.dp(24), 0)
            addView(sun(), LinearLayout.LayoutParams(ui.dp(SUN), ui.dp(SUN)))
            addView(ui.column().apply {
                setPadding(ui.dp(4), 0, 0, 0)
                addView(ui.title(title))
                addView(ui.small(hint))
            }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        })
    }

    private fun appButton(name: String, app: AppEntry, onPick: (AppEntry?) -> Unit) =
        ui.appRow(name, app.packageName, ui.iconOf(app.component)).apply {
            setPadding(ui.dp(24), 0, ui.dp(24), 0)
            background = ui.ripple(R.color.on_surface, null, 0)
            setOnClickListener { onPick(app) }
        }

    private fun showSheet(sheet: Sheet, height: Int) {
        show(sheet, minOf(service.resources.displayMetrics.widthPixels - ui.dp(24), ui.dp(480)), height, Gravity.BOTTOM, animation = 0)
        if (!ValueAnimator.areAnimatorsEnabled()) return
        sheet.open()
        for (i in 1 until sheet.childCount) sheet.getChildAt(i).run {
            translationY = ui.dp(28).toFloat()
            alpha = 0f
            animate().translationY(0f).alpha(1f).setStartDelay(60L * i).setDuration(320).setInterpolator(DecelerateInterpolator(2f)).start()
        }
    }

    private fun show(view: View, width: Int, height: Int, edge: Int, animation: Int, extraFlags: Int = 0) {
        hide()
        val params = WindowManager.LayoutParams(width, height, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or extraFlags, PixelFormat.TRANSLUCENT).apply {
            gravity = edge or Gravity.CENTER_HORIZONTAL
            windowAnimations = animation
            y = ui.dp(12)
        }
        windows.addView(view, params)
        shown = view
    }

    private companion object { const val SUN = 64 }
}

/** Opens as a circle around its sun. */
private class Sheet(context: Context, private val sunX: Float, private val sunY: Float) : LinearLayout(context) {
    private val circle = Path()
    private var opened = 1f

    init { orientation = VERTICAL }

    fun open() = ValueAnimator.ofFloat(0.08f, 1f).setDuration(420).apply {
        interpolator = DecelerateInterpolator(1.6f)
        addUpdateListener { opened = it.animatedValue as Float; invalidate() }
    }.start()

    override fun draw(canvas: Canvas) {
        if (opened < 1f) {
            circle.rewind()
            circle.addCircle(sunX, sunY, opened * hypot(width.toFloat(), height.toFloat()), Path.Direction.CW)
            canvas.clipPath(circle)
        }
        super.draw(canvas)
    }
}
