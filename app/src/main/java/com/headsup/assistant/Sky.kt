package com.headsup.assistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/** Measures how fast the page moves, in pixels per second, without the shaking of single pictures. */
class Flight {
    private var last = 0f
    var speed = 0f
        private set
    var time = 0f
        private set

    fun step(y: Float, dt: Float) {
        if (dt <= 0f) return // The movement counts in the next picture.
        speed += ((y - last) / dt - speed) * (1 - exp(-14 * dt))
        last = y
        time += dt
    }
}

/** Puts a star that left the sky on one side back in on the other. */
fun wrap(place: Float, size: Float) = place - size * floor(place / size)

/**
 * Space behind the page: clouds, three depths of stars, and the edge of a planet at the very bottom.
 * Scrolling flies through it, and the stars stretch with the speed.
 */
class SkyView(context: Context) : View(context) {
    private class Star(val x: Float, val y: Float, val near: Float, val size: Float, val blink: Float)
    private val stars = Random(7).let { dice -> List(170) {
        val near = dice.nextFloat().let { it * it * it } // Most stars are far away, small and slow.
        Star(dice.nextFloat(), dice.nextFloat(), near, 0.5f + 1.0f * near, dice.nextFloat() * 6)
    } }
    private val dp = resources.displayMetrics.density
    private val white = context.getColor(R.color.on_surface)
    private val tint = context.getColor(R.color.orb)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val soft = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val clouds by lazy { clouds(context.getColor(R.color.cloud), context.getColor(R.color.cloud_warm)) }
    private val place = RectF()
    private val flight = Flight()
    private val moving = moves(context)
    private val plain = simpleLook(context)
    private var horizon: Paint? = null
    private var drawnAt = 0L
    private var y = 0
    private var end = 0

    /** [y] is how far the page is scrolled, [end] how far it can go. */
    fun flyTo(y: Int, end: Int) {
        if (y == this.y && end == this.end) return
        this.y = y
        this.end = end
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) {
        val radius = w * HORIZON
        horizon = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
            val clear = tint and 0xFFFFFF
            shader = RadialGradient(0f, 0f, radius * 1.16f,
                intArrayOf(DARK, DARK, mix(DARK, tint, 0.28f), mix(tint, Color.WHITE, 0.4f), clear or 0x59000000, clear or 0x1A000000, clear),
                floatArrayOf(0f, 0.70f, 0.845f, 0.862f, 0.872f, 0.92f, 1f), Shader.TileMode.CLAMP)
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (plain) return
        val now = SystemClock.uptimeMillis()
        if (moving) flight.step(y.toFloat(), ((now - drawnAt) / 1000f).coerceIn(0f, 0.1f))
        drawnAt = now
        drawClouds(canvas)
        for (star in stars) drawStar(canvas, star)
        if (moving) drawShootingStar(canvas)
        drawHorizon(canvas)
        // Smooth while it flies. Slow drifting needs fewer pictures, which saves battery.
        if (moving) if (abs(flight.speed) > 30 * dp) postInvalidateOnAnimation() else postInvalidateDelayed(33)
    }

    private fun drawClouds(canvas: Canvas) {
        val sway = sin(flight.time * 0.11f) * 0.05f * width
        val top = -minOf(y * 0.24f, height * (CLOUDS_TALL - 1))
        place.set(-0.1f * width + sway, top, 1.1f * width + sway, top + height * CLOUDS_TALL)
        canvas.drawBitmap(clouds, null, place, soft)
    }

    private fun drawStar(canvas: Canvas, star: Star) {
        val depth = 0.05f + 0.45f * star.near
        val room = height + 2 * STRETCH_MOST * dp
        val at = wrap(star.y * room - y * depth - flight.time * depth * 14 * dp, room) - STRETCH_MOST * dp
        val x = star.x * width
        val stretch = (flight.speed * depth * 0.09f).coerceIn(-STRETCH_MOST * dp, STRETCH_MOST * dp)
        val rush = (abs(stretch) / (30 * dp)).coerceAtMost(1f)
        // Behind words, a bright round star looks like a full stop. In flight they may shine.
        val calm = (if (y > 0 || at > height * 0.42f) 0.45f else 1f) * (0.8f + 0.2f * sin(flight.time * 1.7f + star.blink))
        paint.color = mix(white, tint, rush * 0.6f)
        paint.alpha = ((55 + 170 * star.near) * (calm + (0.9f - calm) * rush)).toInt()
        if (abs(stretch) < dp) return canvas.drawCircle(x, at, star.size * dp, paint)
        paint.strokeWidth = star.size * 1.7f * dp
        canvas.drawLine(x, at, x, at + stretch, paint)
    }

    /** One every nine seconds, each time somewhere else. */
    private fun drawShootingStar(canvas: Canvas) {
        val turn = (flight.time / 9).toInt()
        val part = (flight.time - turn * 9f - 5) / 0.8f
        if (part !in 0f..1f) return
        val dice = Random(turn)
        val x = width * (0.15f + 0.5f * dice.nextFloat()) + part * 170 * dp
        val y = height * (0.04f + 0.3f * dice.nextFloat()) + part * 80 * dp
        paint.strokeWidth = 1.6f * dp
        paint.color = white
        for (i in 0 until 10) {
            paint.alpha = (230 * (1 - i / 10f) * sin(part * Math.PI.toFloat())).toInt()
            canvas.drawLine(x - i * 7 * dp, y - i * 3.3f * dp, x - (i + 1) * 7 * dp, y - (i + 1) * 3.3f * dp, paint)
        }
    }

    private fun drawHorizon(canvas: Canvas) {
        val radius = width * HORIZON
        val top = height * 0.87f + (end - y) * 0.6f
        if (top - radius * 0.16f > height) return
        canvas.save()
        canvas.translate(width / 2f, top + radius)
        canvas.drawCircle(0f, 0f, radius * 1.16f, horizon ?: return)
        canvas.restore()
    }

    private companion object {
        const val HORIZON = 1.35f
        const val CLOUDS_TALL = 1.7f
        const val STRETCH_MOST = 130
        val DARK = Color.rgb(5, 7, 13)
    }
}

/** Another planet, seen in passing. It is drawn once and kept as a picture, so moving it costs nothing. */
class PassingPlanet(context: Context, tint: Int, night: Int, private val rings: Boolean) : View(context) {
    private val planet = Planet(context, context.getColor(tint), context.getColor(night))
    private val motion = OrbMotion().apply { jump(0.22f, false) }
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(tint); style = Paint.Style.STROKE }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    override fun onDraw(canvas: Canvas) {
        if (rings) drawRings(canvas, from = 180f) // The half behind the planet.
        planet.draw(canvas, width, motion)
        if (rings) drawRings(canvas, from = 0f)
    }

    private fun drawRings(canvas: Canvas, from: Float) {
        val middle = width / 2f
        for ((size, thick, alpha) in RINGS) {
            ring.strokeWidth = width * thick
            ring.alpha = alpha
            canvas.drawArc(middle - width * size, middle - width * size * 0.24f, middle + width * size, middle + width * size * 0.24f, from, 180f, false, ring)
        }
    }

    private companion object { val RINGS = listOf(Triple(0.36f, 0.016f, 90), Triple(0.40f, 0.024f, 150), Triple(0.445f, 0.014f, 80)) }
}

/** Still stars on a rounded sheet, for the panel over other apps. */
class StarrySheet(private val color: Int, private val star: Int, private val round: Float, private val dp: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val area = RectF(bounds)
        paint.color = color
        canvas.drawRoundRect(area, round, round, paint)
        paint.color = star
        val dice = Random(3)
        repeat(46) {
            val near = dice.nextFloat().let { it * it }
            paint.alpha = (30 + 70 * near).toInt()
            canvas.drawCircle(area.left + round / 2 + dice.nextFloat() * (area.width() - round), area.top + round / 2 + dice.nextFloat() * (area.height() - round),
                (0.5f + 0.7f * near) * dp, paint)
        }
    }

    override fun getOutline(outline: android.graphics.Outline) = outline.setRoundRect(bounds, round)
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: ColorFilter?) = Unit
    @Deprecated("Android still asks for it", ReplaceWith("PixelFormat.TRANSLUCENT"))
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** The setup steps as planets on one orbit. Finished ones are lit, the current one has a ring. */
class PlanetsView(context: Context, private val step: Int, private val count: Int) : View(context) {
    private val dp = resources.displayMetrics.density
    private val lit = context.getColor(R.color.orb)
    private val day = ball(lit)
    private val night = ball(context.getColor(R.color.outline))
    private val line = context.getColor(R.color.outline)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    init { contentDescription = "Step ${step + 1} of $count" }

    override fun onMeasure(width: Int, height: Int) = setMeasuredDimension(MeasureSpec.getSize(width), (32 * dp).toInt())

    override fun onDraw(canvas: Canvas) {
        val gap = 56 * dp
        val left = width / 2f - gap * (count - 1) / 2
        val y = height / 2f
        paint.color = line
        paint.strokeWidth = dp
        for (i in 1 until count) canvas.drawLine(left + gap * (i - 1) + 13 * dp, y, left + gap * i - 13 * dp, y, paint)
        for (i in 0 until count) {
            canvas.drawPlanet(left + gap * i, y, 7 * dp, if (i <= step) day else night)
            if (i != step) continue
            paint.color = lit
            paint.strokeWidth = 2 * dp
            canvas.drawCircle(left + gap * i, y, 12 * dp, paint)
        }
    }
}

/** Soft clouds in two colors as a tiny picture. Drawn large, it gets smooth by itself. */
private fun clouds(cool: Int, warm: Int): Bitmap {
    val wide = 48
    val tall = 176
    val dice = Random(11)
    val grid = FloatArray(4096) { dice.nextFloat() }
    fun noise(x: Float, y: Float): Float {
        val left = floor(x).toInt()
        val top = floor(y).toInt()
        fun at(i: Int, j: Int) = grid[((left + i) * 57 + (top + j) * 131) and 4095]
        val u = (x - left).let { it * it * (3 - 2 * it) }
        val v = (y - top).let { it * it * (3 - 2 * it) }
        return (at(0, 0) * (1 - u) + at(1, 0) * u) * (1 - v) + (at(0, 1) * (1 - u) + at(1, 1) * u) * v
    }
    fun layers(x: Float, y: Float) = noise(x, y) * 0.55f + noise(x * 2.1f + 9, y * 2.1f) * 0.3f + noise(x * 4.3f, y * 4.3f + 5) * 0.15f
    val pixels = IntArray(wide * tall) { i ->
        val x = (i % wide) / 17f
        val y = (i / wide) / 17f
        val bend = layers(x + 40, y + 7) * 2.4f
        val thick = ((layers(x + bend, y + bend * 0.6f) - 0.44f) / 0.34f).coerceIn(0f, 1f)
        val warmth = ((layers(x * 0.7f + 80, y * 0.7f + 30) - 0.42f) / 0.2f).coerceIn(0f, 1f)
        mix(cool, warm, warmth) and 0xFFFFFF or ((thick * 150).toInt() shl 24)
    }
    return Bitmap.createBitmap(pixels, wide, tall, Bitmap.Config.ARGB_8888)
}
