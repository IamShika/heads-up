package com.headsup.assistant

import android.Manifest.permission.CAMERA
import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.roundToInt

/** The cursor that follows the nose, snaps to buttons, and its calibration. Main thread only. */
class HeadCursor(private val service: AccessibilityService, private val say: (String) -> Unit) {
    private val saved = service.getSharedPreferences("head_cursor", Context.MODE_PRIVATE)
    private val reach = REACH_DP * service.resources.displayMetrics.density
    private var tracker: FaceTracker? = null
    private var buttons: ButtonFinder? = null
    private var view: CursorView? = null
    private var map: HeadMap? = null
    private var calibration: Calibration? = null
    /** After calibrating: the dots not touched yet, so the user can see that it is right. */
    private var toCheck = emptySet<Point>()
    private var checkUntil = 0L
    private var smoother = Smoother()
    private var speed = saved.getFloat("speed", 0.6f)
    private var mover = Mover(speed)
    private var head: Point? = null
    private var held: Box? = null
    private var trail = Trail()
    private var faceSeenAt = 0L

    val isOn get() = tracker != null

    /** Starts the cursor. The first time, it calibrates. */
    fun start(): Boolean {
        if (isOn) return true
        if (service.checkSelfPermission(CAMERA) != PERMISSION_GRANTED) return false
        map = HeadMap.fromText(saved.getString("map", null))
        if (map == null) calibrate()
        smoother = Smoother()
        mover = Mover(speed)
        trail = Trail()
        held = null
        faceSeenAt = SystemClock.uptimeMillis()
        view = CursorView(service).also { service.getSystemService(WindowManager::class.java).addView(it, fullScreen()) }
        buttons = ButtonFinder(service, TITLE).also { it.start() }
        tracker = FaceTracker(service, ::follow) { stop(); say("Head tracking stopped") }.also { it.start() }
        return true
    }

    fun stop() {
        tracker?.stop()
        tracker = null
        buttons?.stop()
        buttons = null
        calibration = null
        toCheck = emptySet()
        head = null
        view?.let { service.getSystemService(WindowManager::class.java).removeView(it) }
        view = null
    }

    fun calibrate() {
        toCheck = emptySet()
        calibration = Calibration()
    }

    /** Puts the cursor back in the middle of the screen. */
    fun reset() {
        mover = Mover(speed)
        held = null
    }

    fun changeSpeed(times: Float) {
        speed = (speed * times).coerceIn(0.2f, 2f)
        saved.edit().putFloat("speed", speed).apply()
        mover = Mover(speed, mover.place)
        say("Speed ${(speed * 100).roundToInt()}%")
    }

    /**
     * Where to click, in screen pixels, or null while calibrating. The head moves while saying "click", and
     * understanding the word takes time, so this is the place from just before the word.
     */
    fun target(): Point? {
        if (calibration != null) return null
        if (toCheck.isNotEmpty()) { // The first "click" ends the check.
            toCheck = emptySet()
            return null
        }
        view?.flash()
        return trail.at(SystemClock.uptimeMillis() - WORD_TIME)
    }

    private fun follow(now: Point?) {
        val screen = view ?: return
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
            if (dots.dot == null) return finish(dots, time)
            screen.show(Scene.Calibrating(dots.dot!!, dots.number, dots.progress, now?.let(dots::pointer)?.let { onScreen(smoother.next(it, time)) }, now != null))
            return
        }
        val pointsAt = now?.let { map?.toScreen(it) }?.let { smoother.next(it, time) }
        if (toCheck.isNotEmpty()) return check(screen, pointsAt?.let(::onScreen), time)

        if (pointsAt == null) {
            mover.lift()
            smoother = Smoother() // Or it would slide from the old place to the new one.
        }
        val place = pointsAt?.let { mover.next(it, time) }
        if (place != null) {
            val corner = IntArray(2).also(screen::getLocationOnScreen)
            val at = Point(corner[0] + place.x * (screen.width - 1), corner[1] + place.y * (screen.height - 1))
            held = snapTo(at, buttons?.boxes.orEmpty(), held, reach)
            trail.add(held?.middle ?: at, time)
        }
        screen.show(Scene.Pointing(place, held))
    }

    private fun onScreen(at: Point) = Point(at.x.coerceIn(0f, 1f), at.y.coerceIn(0f, 1f))

    private fun finish(dots: Calibration, time: Long) {
        val result = dots.result()
        smoother = Smoother()
        if (result == null) {
            say("Let's try again. Turn your head to each dot.")
            calibrate()
            return
        }
        map = result
        saved.edit().putString("map", result.toText()).apply()
        calibration = null
        held = null
        trail = Trail()
        toCheck = CALIBRATION_DOTS.toSet()
        checkUntil = time + CHECK_TIME
    }

    private fun check(screen: CursorView, place: Point?, time: Long) {
        if (place != null) {
            toCheck = toCheck.filterNot { hypot(it.x - place.x, (it.y - place.y) * 2) < TOUCH }.toSet()
            mover = Mover(speed, place) // The cursor goes on from here.
        }
        if (time > checkUntil) toCheck = emptySet()
        screen.show(Scene.Checking(toCheck, place, map!!.quality))
    }

    /** Covers the whole screen but lets every touch through. */
    private fun fullScreen() = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON, // Moving the head does not count as using the phone.
        PixelFormat.TRANSLUCENT,
    ).apply {
        title = TITLE
        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
    }

    private companion object {
        const val TITLE = "Heads Up cursor"
        // shortcut: "click" was understood 1.0 to 1.3 seconds after it began in tests. Adjust after trying on a real phone.
        const val WORD_TIME = 1200L
        const val GIVE_UP_AFTER = 30_000L // The camera and a lit screen use a lot of battery.
        const val CHECK_TIME = 20_000L
        const val TOUCH = 0.12f // Of the screen width. Half as much of the height, because screens are tall.
        const val REACH_DP = 40
    }
}

/** What the cursor window shows. Places are from 0 to 1, boxes in screen pixels. */
sealed interface Scene {
    data class Calibrating(val dot: Point, val number: Int, val progress: Float, val pointer: Point?, val faceSeen: Boolean) : Scene
    data class Checking(val left: Set<Point>, val pointer: Point?, val quality: String) : Scene
    data class Pointing(val pointer: Point?, val held: Box?) : Scene
}

/** Draws one [Scene] over everything else. */
class CursorView(context: Context) : View(context) {
    private val ui = Ui(context)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textAlign = Paint.Align.CENTER
    }
    private val textSize = 20f * resources.displayMetrics.scaledDensity
    private val orange = context.getColor(R.color.dot)
    private val sky = StarrySheet(SHADE, Color.WHITE, 0f, resources.displayMetrics.density)
    private val sun = ball(orange)
    private val green = ball(GREEN)
    private val dark = ball(context.getColor(R.color.outline))
    private var scene: Scene? = null
    private var lastPointer = Point(0.5f, 0.5f)
    private var flashUntil = 0L

    fun show(scene: Scene) {
        this.scene = scene
        invalidate()
    }

    fun flash() {
        flashUntil = SystemClock.uptimeMillis() + FLASH
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        when (val now = scene) {
            is Scene.Calibrating -> drawCalibrating(canvas, now)
            is Scene.Checking -> drawChecking(canvas, now)
            is Scene.Pointing -> drawPointing(canvas, now)
            null -> Unit
        }
        if (SystemClock.uptimeMillis() < flashUntil) postInvalidateOnAnimation()
    }

    private fun drawSky(canvas: Canvas) {
        sky.setBounds(0, 0, width, height)
        sky.draw(canvas)
    }

    private fun drawCalibrating(canvas: Canvas, now: Scene.Calibrating) {
        drawSky(canvas)
        val x = now.dot.x * width
        val y = now.dot.y * height
        ring(canvas, x, y, 26, Color.argb(77, 255, 255, 255), 360f)
        ring(canvas, x, y, 26, GREEN, 360 * now.progress)
        // A moon goes around the sun while you hold still.
        val turn = Math.toRadians(360.0 * now.progress - 90)
        canvas.drawPlanet(x + ui.dp(26) * cos(turn).toFloat(), y + ui.dp(26) * sin(turn).toFloat(), ui.dp(6).toFloat(), green)
        canvas.drawPlanet(x, y, ui.dp(14).toFloat(), sun)
        circle(canvas, now.dot, 3, Color.WHITE)
        now.pointer?.let { pointer(canvas, it) }
        write(canvas, "Dot ${now.number} of ${CALIBRATION_DOTS.size}", 0.60f)
        write(canvas, when {
            !now.faceSeen -> "I can't see your face"
            now.progress > 0.05f -> "Hold still…"
            else -> "Point your nose at the dot"
        }, 0.65f)
        write(canvas, "Say \"exit\" to stop", 0.70f)
    }

    private fun drawChecking(canvas: Canvas, now: Scene.Checking) {
        drawSky(canvas)
        for (dot in CALIBRATION_DOTS) {
            val done = dot !in now.left
            canvas.drawPlanet(dot.x * width, dot.y * height, ui.dp(22).toFloat(), if (done) green else dark)
            if (done) tick(canvas, dot)
        }
        now.pointer?.let { pointer(canvas, it) }
        write(canvas, "${now.quality}. Touch each dot to check", 0.62f)
        write(canvas, "Say \"calibrate\" to try again", 0.67f)
        write(canvas, "Say \"click\" to start using it", 0.72f)
    }

    private fun drawPointing(canvas: Canvas, now: Scene.Pointing) {
        now.pointer?.let { lastPointer = it } ?: write(canvas, "I can't see your face", 0.12f)
        val pressed = SystemClock.uptimeMillis() < flashUntil
        val held = now.held
        val wave = 1 - (flashUntil - SystemClock.uptimeMillis()).coerceAtLeast(0) / FLASH.toFloat() // 0 at the click, 1 when it is over.
        if (held == null) {
            pointer(canvas, lastPointer, pressed)
            if (pressed) wave(canvas, RectF(lastPointer.x * width, lastPointer.y * height, lastPointer.x * width, lastPointer.y * height), 14, wave)
            return
        }
        // Snapped: mark the button itself, and show the head only as a small dot.
        val corner = IntArray(2).also(::getLocationOnScreen)
        val area = RectF(held.left - corner[0].toFloat(), held.top - corner[1].toFloat(), held.right - corner[0].toFloat(), held.bottom - corner[1].toFloat())
        val round = ui.dp(14).toFloat()
        paint.color = if (pressed) Color.argb(140, 255, 149, 0) else Color.argb(51, 255, 255, 255)
        canvas.drawRoundRect(area, round, round, paint)
        paint.style = Paint.Style.STROKE
        paint.color = Color.argb(115, 0, 0, 0)
        paint.strokeWidth = ui.dp(5).toFloat()
        canvas.drawRoundRect(area, round, round, paint)
        paint.color = orange
        paint.strokeWidth = ui.dp(3).toFloat()
        canvas.drawRoundRect(area, round, round, paint)
        paint.style = Paint.Style.FILL
        if (pressed) wave(canvas, area, 0, wave)
        circle(canvas, lastPointer, 6, Color.argb(115, 0, 0, 0))
        circle(canvas, lastPointer, 5, Color.WHITE)
    }

    /** A click sends out a ring in the shape of what was clicked. */
    private fun wave(canvas: Canvas, from: RectF, start: Int, part: Float) {
        val far = ui.dp(start) + ui.dp(26) * (1 - (1 - part) * (1 - part))
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = ui.dp(3).toFloat()
        paint.color = orange
        paint.alpha = (255 * (1 - part)).toInt()
        val round = ui.dp(14) + far
        canvas.drawRoundRect(from.left - far, from.top - far, from.right + far, from.bottom + far, round, round, paint)
        paint.style = Paint.Style.FILL
    }

    private fun pointer(canvas: Canvas, at: Point, pressed: Boolean = false) {
        circle(canvas, at, 15, Color.argb(115, 0, 0, 0))
        circle(canvas, at, 13, if (pressed) orange else Color.argb(153, 255, 255, 255))
        circle(canvas, at, 3, if (pressed) Color.WHITE else orange)
    }

    private fun ring(canvas: Canvas, x: Float, y: Float, radius: Int, color: Int, degrees: Float) {
        val r = ui.dp(radius).toFloat()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = ui.dp(5).toFloat()
        paint.color = color
        canvas.drawArc(x - r, y - r, x + r, y + r, -90f, degrees, false, paint)
        paint.style = Paint.Style.FILL
    }

    private fun tick(canvas: Canvas, at: Point) {
        val x = at.x * width
        val y = at.y * height
        val u = ui.dp(1).toFloat()
        paint.color = Color.WHITE
        paint.strokeWidth = 3 * u
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(x - 8 * u, y, x - 2 * u, y + 6 * u, paint)
        canvas.drawLine(x - 2 * u, y + 6 * u, x + 8 * u, y - 6 * u, paint)
    }

    private fun circle(canvas: Canvas, at: Point, radius: Int, color: Int) {
        paint.color = color
        canvas.drawCircle(at.x * width, at.y * height, ui.dp(radius).toFloat(), paint)
    }

    /** White words on a dark plate, readable over any app. */
    private fun write(canvas: Canvas, text: String, height: Float) {
        // Smaller if the line would not fit, for example with a large text setting.
        words.textSize = textSize
        words.textSize *= minOf(1f, (width - ui.dp(48)) / words.measureText(text))
        val baseline = this.height * height
        val half = words.measureText(text) / 2 + ui.dp(14)
        val round = ui.dp(18).toFloat()
        paint.color = Color.argb(191, 0, 0, 0)
        canvas.drawRoundRect(width / 2f - half, baseline + words.ascent() - ui.dp(6), width / 2f + half, baseline + words.descent() + ui.dp(6),
            round, round, paint)
        canvas.drawText(text, width / 2f, baseline, words)
    }

    private companion object {
        const val FLASH = 320L
        val SHADE = Color.argb(224, 4, 6, 12)
        val GREEN = Color.rgb(52, 199, 89)
    }
}
