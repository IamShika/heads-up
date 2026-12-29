package com.headsup.assistant

import android.animation.ValueAnimator
import android.annotation.TargetApi
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.view.View

/** What the orb should show right now. */
data class OrbLook(val dawn: Float, val heard: Boolean, val loudness: Float)

/** A small planet that shows if the app listens and what it hears. It asks [look] before every picture. */
class OrbView(context: Context, private val look: () -> OrbLook) : View(context) {
    private val motion = OrbMotion()
    private var drawnAt = 0L
    private val shaded = if (Build.VERSION.SDK_INT >= 33) ShadedOrb.make(context) else null
    private val simple by lazy { SimpleOrb(context) }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO // The words next to it say the same.
        if (Build.VERSION.SDK_INT >= 35) requestedFrameRate = 60f // More would only cost battery.
    }

    fun poke() {
        motion.poke()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        val dt = ((now - drawnAt) / 1000f).coerceIn(0f, LONGEST_STEP)
        drawnAt = now
        val look = look()
        if (ValueAnimator.areAnimatorsEnabled()) motion.step(look.dawn, look.heard, look.loudness, dt)
        else motion.jump(look.dawn, look.heard)
        // Some screenshot tools draw without the graphics chip, and shaders cannot do that.
        if (Build.VERSION.SDK_INT >= 33 && shaded != null && canvas.isHardwareAccelerated) shaded.draw(canvas, width, motion)
        else simple.draw(canvas, width, motion)
        if (!motion.resting) postInvalidateOnAnimation()
    }

    companion object {
        /** The size of the planet inside the view. The rest is room for its glow and the wave. */
        const val PLANET = 0.56f
        private const val LONGEST_STEP = 0.05f
    }
}

/** Draws res/raw/orb.agsl. */
@TargetApi(33)
private class ShadedOrb(private val shader: RuntimeShader, context: Context) {
    private val paint = Paint().apply { shader = this@ShadedOrb.shader }

    init {
        shader.setColorUniform("tint", context.getColor(R.color.orb))
        shader.setColorUniform("deep", context.getColor(R.color.orb_night))
        shader.setColorUniform("sun", context.getColor(R.color.dot))
    }

    fun draw(canvas: Canvas, size: Int, motion: OrbMotion) {
        shader.setFloatUniform("size", size.toFloat(), size.toFloat())
        shader.setFloatUniform("time", motion.time)
        shader.setFloatUniform("dawn", motion.dawn)
        shader.setFloatUniform("heat", motion.heat)
        shader.setFloatUniform("voice", motion.voice)
        shader.setFloatUniform("burst", motion.burst)
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
    }

    companion object {
        /** Null if this phone's graphics chip refuses it. The simple orb takes over. */
        fun make(context: Context): ShadedOrb? = try {
            ShadedOrb(RuntimeShader(context.resources.openRawResource(R.raw.orb).bufferedReader().use { it.readText() }), context)
        } catch (e: IllegalArgumentException) {
            android.util.Log.w("HeadsUp", "Orb shader refused", e)
            null
        }
    }
}

/** The same planet from plain gradients, for Android 12 and older. Measured in planets: its edge is at 1. */
private class SimpleOrb(context: Context) {
    private val night = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.orb_night) }
    private val day = ball(context.getColor(R.color.orb))
    private val sun = ball(context.getColor(R.color.dot))
    private val dayGlow = glow(context.getColor(R.color.orb))
    private val sunGlow = glow(context.getColor(R.color.dot))
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.orb)
        style = Paint.Style.STROKE
        strokeWidth = 0.02f
    }
    private val wave = Paint(edge).apply { color = context.getColor(R.color.dot) }

    fun draw(canvas: Canvas, size: Int, motion: OrbMotion) {
        val save = canvas.save()
        canvas.translate(size / 2f, size / 2f)
        val radius = size / 2f * OrbView.PLANET * (1 + 0.1f * motion.voice)
        canvas.scale(radius, radius)
        val shine = 0.15f + 0.5f * motion.dawn + 0.35f * motion.voice
        canvas.drawCircle(0f, 0f, GLOW, dayGlow.at(shine * (1 - motion.heat)))
        canvas.drawCircle(0f, 0f, GLOW, sunGlow.at(shine * motion.heat))
        canvas.drawCircle(0f, 0f, 1f, night)
        canvas.drawCircle(0f, 0f, 1f, day.at(motion.dawn))
        canvas.drawCircle(0f, 0f, 0.99f, edge.at(0.5f * (1 - motion.dawn)))
        val rising = canvas.save()
        canvas.clipRect(-1.1f, 1.1f - 2.2f * motion.heat, 1.1f, 1.1f)
        canvas.drawCircle(0f, 0f, 1f, sun)
        canvas.restoreToCount(rising)
        canvas.drawCircle(0f, 0f, 1f + 0.72f * motion.burst, wave.at(1 - motion.burst))
        canvas.restoreToCount(save)
    }

    private fun Paint.at(strength: Float) = apply { alpha = (255 * strength.coerceIn(0f, 1f)).toInt() }

    private fun glow(color: Int) = gradient(0f, 0f, GLOW, intArrayOf(color, color and 0xFFFFFF or 0x40000000, color and 0xFFFFFF), floatArrayOf(0.5f, 0.68f, 1f))

    private companion object { const val GLOW = 1.7f }
}

/** A planet with radius 1, lit from the upper left. */
fun ball(color: Int) = gradient(-0.35f, -0.4f, 1.5f,
    intArrayOf(mix(color, Color.WHITE, 0.6f), color, mix(color, Color.BLACK, 0.6f)), floatArrayOf(0f, 0.45f, 1f))

private fun gradient(x: Float, y: Float, radius: Float, colors: IntArray, places: FloatArray) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    shader = RadialGradient(x, y, radius, colors, places, Shader.TileMode.CLAMP)
}

private fun mix(a: Int, b: Int, share: Float): Int {
    fun part(of: (Int) -> Int) = (of(a) + (of(b) - of(a)) * share).toInt()
    return Color.rgb(part(Color::red), part(Color::green), part(Color::blue))
}
