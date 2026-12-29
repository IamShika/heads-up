package com.headsup.assistant

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout

/** The size of the whole screen in pixels, with the bars at the top and bottom. Touches are counted from its corner. */
fun wholeScreen(context: Context): Point {
    val size = DisplayMetrics()
    @Suppress("DEPRECATION") // The new way does not exist on Android 10.
    context.getSystemService(WindowManager::class.java).defaultDisplay.getRealMetrics(size)
    return Point(size.widthPixels.toFloat(), size.heightPixels.toFloat())
}

/** A target over other apps. The user opens the right screen, drags the target to the place, and presses Save. */
class PlacePicker(private val service: AccessibilityService) {
    private val windows = service.getSystemService(WindowManager::class.java)
    private val ui = Ui(service)
    private var shown = emptyList<View>()

    /** [done] gets the place from 0 to 1, or null if the user cancelled. */
    fun show(done: (Point?) -> Unit) {
        hide()
        val target = TargetView(service)
        val size = ui.dp(88)
        val screen = wholeScreen(service)
        val at = params(size, size, Gravity.TOP or Gravity.START).apply {
            x = (screen.x.toInt() - size) / 2
            y = (screen.y.toInt() - size) / 2
        }
        letDrag(target, at)
        val bar = ui.column().apply {
            background = StarrySheet(service.getColor(R.color.group), service.getColor(R.color.on_surface), ui.dp(24).toFloat(), ui.dp(1).toFloat())
            setPadding(ui.dp(20), ui.dp(14), ui.dp(12), ui.dp(6))
            add(ui.body("Open the screen you want, then drag the planet to the place."))
            add(ui.row().apply {
                gravity = Gravity.END
                addView(ui.textButton("Cancel") { hide(); done(null) })
                addView(ui.textButton("Save") {
                    val corner = IntArray(2).also(target::getLocationOnScreen)
                    val now = wholeScreen(service) // The phone may have been turned.
                    hide()
                    done(Point(((corner[0] + size / 2) / now.x).coerceIn(0f, 1f), ((corner[1] + size / 2) / now.y).coerceIn(0f, 1f)))
                })
            })
        }
        windows.addView(bar, params(minOf(screen.x.toInt() - ui.dp(24), ui.dp(480)), WindowManager.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { y = ui.dp(48) })
        windows.addView(target, at)
        shown = listOf(bar, target)
    }

    fun hide() {
        shown.forEach(windows::removeView)
        shown = emptyList()
    }

    @SuppressLint("ClickableViewAccessibility") // It is only dragged, never clicked.
    private fun letDrag(target: View, at: WindowManager.LayoutParams) {
        var fromX = 0f
        var fromY = 0f
        target.setOnTouchListener { _, touch ->
            if (touch.action == MotionEvent.ACTION_DOWN) {
                fromX = at.x - touch.rawX
                fromY = at.y - touch.rawY
            } else if (touch.action == MotionEvent.ACTION_MOVE) {
                at.x = (fromX + touch.rawX).toInt()
                at.y = (fromY + touch.rawY).toInt()
                windows.updateViewLayout(target, at)
            }
            true
        }
    }

    private fun params(width: Int, height: Int, place: Int) = WindowManager.LayoutParams(width, height,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT).apply { gravity = place }
}

/** A small planet with a cross through its exact middle. */
private class TargetView(context: Context) : View(context) {
    private val planet = ball(context.getColor(R.color.dot))
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val dp = resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        val middle = width / 2f
        for ((color, thick) in listOf(Color.argb(140, 0, 0, 0) to 5f, Color.WHITE to 2f)) {
            line.color = color
            line.strokeWidth = thick * dp
            canvas.drawCircle(middle, middle, 30 * dp, line)
            for ((x, y) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1))
                canvas.drawLine(middle + x * 12 * dp, middle + y * 12 * dp, middle + x * 42 * dp, middle + y * 42 * dp, line)
        }
        canvas.drawPlanet(middle, middle, 6 * dp, planet)
    }
}
