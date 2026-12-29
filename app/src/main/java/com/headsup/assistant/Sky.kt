package com.headsup.assistant

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import kotlin.random.Random

/** Stars behind the page. They stand still, so they cost nothing. The page moves them a little while it scrolls. */
class StarsView(context: Context) : View(context) {
    private class Star(val x: Float, val y: Float, val size: Float, val alpha: Int)
    private val stars = Random(7).let { dice -> List(110) {
        val near = dice.nextFloat().let { it * it * it } // Most stars are far away, small and faint.
        val y = dice.nextFloat()
        val dim = if (y > 0.36f) 0.4f else 1f // Behind the words, a bright star looks like a full stop.
        Star(dice.nextFloat(), y, (0.5f + 1.1f * near) * (0.6f + 0.4f * dim), ((50 + 170 * near) * dim).toInt())
    } }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.on_surface) }
    private val dp = resources.displayMetrics.density

    override fun onDraw(canvas: Canvas) {
        for (star in stars) {
            paint.alpha = star.alpha
            canvas.drawCircle(star.x * width, star.y * height, star.size * dp, paint)
        }
    }
}

/** The setup steps as planets on one orbit. Finished ones are lit, the current one has a ring. */
class PlanetsView(context: Context, private val step: Int, private val count: Int) : View(context) {
    private val dp = resources.displayMetrics.density
    private val lit = context.getColor(R.color.orb)
    private val day = ball(lit)
    private val night = ball(context.getColor(R.color.outline))
    private val line = context.getColor(R.color.outline)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    init { contentDescription = "Step ${step + 1} of $count" }

    override fun onMeasure(width: Int, height: Int) = setMeasuredDimension(MeasureSpec.getSize(width), (32 * dp).toInt())

    override fun onDraw(canvas: Canvas) {
        val gap = 56 * dp
        val left = width / 2f - gap * (count - 1) / 2
        val y = height / 2f
        paint.strokeWidth = dp
        stroke(line)
        canvas.drawLine(left, y, left + gap * (count - 1), y, paint)
        for (i in 0 until count) {
            val x = left + gap * i
            if (i == step) {
                fill(context.getColor(R.color.surface))
                canvas.drawCircle(x, y, 12 * dp, paint)
                paint.strokeWidth = 2 * dp
                stroke(lit)
                canvas.drawCircle(x, y, 12 * dp, paint)
            }
            canvas.save()
            canvas.translate(x, y)
            canvas.scale(7 * dp, 7 * dp)
            canvas.drawCircle(0f, 0f, 1f, if (i <= step) day else night)
            canvas.restore()
        }
    }

    private fun fill(color: Int) { paint.style = Paint.Style.FILL; paint.color = color }
    private fun stroke(color: Int) { paint.style = Paint.Style.STROKE; paint.color = color }
}
