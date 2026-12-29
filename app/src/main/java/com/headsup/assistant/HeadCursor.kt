package com.headsup.assistant

import android.Manifest.permission.CAMERA
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.WindowManager

/** The cursor that follows the nose, and its calibration. Main thread only. */
class HeadCursor(private val service: AccessibilityService, private val say: (String) -> Unit) {
    private val saved = service.getSharedPreferences("head_cursor", Context.MODE_PRIVATE)
    private var tracker: FaceTracker? = null
    private var view: CursorView? = null
    private var map: HeadMap? = null
    private var calibration: Calibration? = null
    private var smoother = Smoother()
    private var head: Point? = null
    private var place = Point(0.5f, 0.5f)
    private var trail = Trail()
    private var faceSeenAt = 0L

    val isOn get() = tracker != null

    /** Starts the cursor. The first time, it calibrates. */
    fun start(): Boolean {
        if (isOn) return true
        if (service.checkSelfPermission(CAMERA) != PERMISSION_GRANTED) return false
        map = HeadMap.fromText(saved.getString("map", null))
        if (map == null) calibrate()
        trail = Trail()
        faceSeenAt = SystemClock.uptimeMillis()
        view = CursorView(service).also { service.getSystemService(WindowManager::class.java).addView(it, fullScreen()) }
        tracker = FaceTracker(service, ::follow) { stop(); say("Head tracking stopped") }.also { it.start() }
        draw()
        return true
    }

    fun stop() {
        tracker?.stop()
        tracker = null
        calibration = null
        head = null
        view?.let { service.getSystemService(WindowManager::class.java).removeView(it) }
        view = null
    }

    fun calibrate() { calibration = Calibration() }

    /** Makes the way the head is held now the middle of the screen. */
    fun reset() {
        head?.let { map = map?.centredAt(it) }
        smoother = Smoother()
    }

    /**
     * Where to click, in screen pixels, or null while calibrating. The head moves while saying "click", and
     * understanding the word takes time, so this is the place from just before the word.
     */
    fun target(): Point? {
        val screen = view ?: return null
        if (calibration != null) return null
        val at = trail.at(SystemClock.uptimeMillis() - WORD_TIME) ?: return null
        val corner = IntArray(2).also(screen::getLocationOnScreen)
        screen.flash()
        return Point(corner[0] + at.x * (screen.width - 1), corner[1] + at.y * (screen.height - 1))
    }

    private fun follow(now: Point?) {
        head = now
        val time = SystemClock.uptimeMillis()
        if (now != null) faceSeenAt = time
        if (time - faceSeenAt > GIVE_UP_AFTER) {
            stop()
            say("Cursor off: no face seen")
            return
        }
        val dots = calibration
        if (dots != null) {
            dots.add(now, time)
            if (dots.dot == null) finish(dots)
        } else if (now != null) {
            map?.let { place = smoother.next(it.toScreen(now).run { Point(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f)) }, time) }
            trail.add(place, time)
        }
        draw()
    }

    private fun finish(dots: Calibration) {
        val result = dots.result()
        if (result == null) {
            say("Let's try again. Turn your head to each dot.")
            calibrate()
            return
        }
        map = result
        saved.edit().putString("map", result.toText()).apply()
        calibration = null
        smoother = Smoother()
    }

    private fun draw() { view?.show(place, calibration?.dot, faceSeen = head != null) }

    /** Covers the whole screen but lets every touch through. */
    private fun fullScreen() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON, // Moving the head does not count as using the phone.
        PixelFormat.TRANSLUCENT,
    ).apply {
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
    }

    private companion object {
        // shortcut: "click" was understood 1.0 to 1.3 seconds after it began in tests. Adjust after trying on a real phone.
        const val WORD_TIME = 1200L
        const val GIVE_UP_AFTER = 30_000L // The camera and a lit screen use a lot of battery.
    }
}

/** Draws the cursor, or the dot to look at. */
class CursorView(context: Context) : View(context) {
    private val ui = Ui(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
        textSize = 20f * resources.displayMetrics.scaledDensity
    }
    private var place = Point(0.5f, 0.5f)
    private var dot: Point? = null
    private var faceSeen = false
    private var flashUntil = 0L

    fun show(place: Point, dot: Point?, faceSeen: Boolean) {
        this.place = place
        this.dot = dot
        this.faceSeen = faceSeen
        invalidate()
    }

    fun flash() {
        flashUntil = SystemClock.uptimeMillis() + 250
        invalidate()
        postInvalidateDelayed(260)
    }

    override fun onDraw(canvas: Canvas) {
        val target = dot
        if (target != null) {
            canvas.drawColor(Color.argb(217, 0, 0, 0))
            circle(canvas, target, 14, context.getColor(R.color.dot))
            circle(canvas, target, 4, Color.WHITE)
            write(canvas, if (faceSeen) "Point your nose at the dot" else "I can't see your face", 0.62f)
            write(canvas, "Say \"exit\" to stop", 0.67f)
            return
        }
        if (!faceSeen) write(canvas, "I can't see your face", 0.12f)
        val pressed = SystemClock.uptimeMillis() < flashUntil
        circle(canvas, place, 15, Color.argb(115, 0, 0, 0))
        circle(canvas, place, 13, if (pressed) context.getColor(R.color.dot) else Color.argb(153, 255, 255, 255))
        circle(canvas, place, 3, if (pressed) Color.WHITE else context.getColor(R.color.dot))
    }

    private fun circle(canvas: Canvas, at: Point, radius: Int, color: Int) {
        paint.color = color
        canvas.drawCircle(at.x * width, at.y * height, ui.dp(radius).toFloat(), paint)
    }

    /** White words on a dark plate, readable over any app. */
    private fun write(canvas: Canvas, text: String, height: Float) {
        val baseline = this.height * height
        val half = words.measureText(text) / 2 + ui.dp(14)
        val round = ui.dp(18).toFloat()
        paint.color = Color.argb(191, 0, 0, 0)
        canvas.drawRoundRect(width / 2f - half, baseline + words.ascent() - ui.dp(6), width / 2f + half, baseline + words.descent() + ui.dp(6),
            round, round, paint)
        canvas.drawText(text, width / 2f, baseline, words)
    }
}
