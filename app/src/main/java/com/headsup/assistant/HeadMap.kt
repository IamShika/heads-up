package com.headsup.assistant

import kotlin.math.PI
import kotlin.math.hypot

/** A direction of the head, or a place on the screen from 0 to 1. */
data class Point(val x: Float, val y: Float)

/** The middle and four corners, a little inside the edges. */
val CALIBRATION_DOTS = listOf(Point(0.5f, 0.5f), Point(0.12f, 0.1f), Point(0.88f, 0.1f), Point(0.88f, 0.9f), Point(0.12f, 0.9f))

/** Turns the direction of the head into a place on the screen: x = a*headX + b*headY + c, and the same for y. */
class HeadMap private constructor(private val n: FloatArray) {
    fun toScreen(head: Point) = Point(n[0] * head.x + n[1] * head.y + n[2], n[3] * head.x + n[4] * head.y + n[5])

    /** The same movement, but with the way the head is held now as the middle of the screen. */
    fun centredAt(head: Point): HeadMap {
        val now = toScreen(head)
        return HeadMap(n.copyOf().also { it[2] += 0.5f - now.x; it[5] += 0.5f - now.y })
    }

    fun toText() = n.joinToString(" ")

    companion object {
        private const val LEAST_TURN = 0.0004f // About 1 degree of head movement. Less is only camera noise.
        private const val WORST_MISS = 0.15f // Of the screen, on average.

        /** The best fit through all dots, or null if the head did not follow them. */
        fun fit(samples: List<Pair<Point, Point>>): HeadMap? {
            val headX = samples.map { it.first.x }.average().toFloat()
            val headY = samples.map { it.first.y }.average().toFloat()
            var xx = 0f; var xy = 0f; var yy = 0f
            for ((head, _) in samples) {
                xx += (head.x - headX) * (head.x - headX)
                xy += (head.x - headX) * (head.y - headY)
                yy += (head.y - headY) * (head.y - headY)
            }
            val det = xx * yy - xy * xy
            if (xx / samples.size < LEAST_TURN || yy / samples.size < LEAST_TURN || det < 0.1f * xx * yy) return null

            fun line(of: (Point) -> Float): List<Float> {
                val middle = samples.map { of(it.second) }.average().toFloat()
                val sx = samples.sumOf { ((it.first.x - headX) * (of(it.second) - middle)).toDouble() }.toFloat()
                val sy = samples.sumOf { ((it.first.y - headY) * (of(it.second) - middle)).toDouble() }.toFloat()
                val a = (sx * yy - sy * xy) / det
                val b = (sy * xx - sx * xy) / det
                return listOf(a, b, middle - a * headX - b * headY)
            }
            val map = HeadMap((line { it.x } + line { it.y }).toFloatArray())
            val miss = samples.map { (head, dot) -> map.toScreen(head).let { hypot(it.x - dot.x, it.y - dot.y) } }.average()
            return map.takeIf { miss < WORST_MISS }
        }

        fun fromText(text: String?): HeadMap? {
            val numbers = text?.split(" ")?.mapNotNull { it.toFloatOrNull() } ?: return null
            return if (numbers.size == 6) HeadMap(numbers.toFloatArray()) else null
        }
    }
}

/** Shows each dot in turn: a moment to turn the head, then a moment to measure it. */
class Calibration {
    private val measured = mutableListOf<Pair<Point, Point>>()
    private val heads = mutableListOf<Point>()
    private var dotSince: Long? = null

    /** The dot to look at now, or null when finished. */
    val dot: Point? get() = CALIBRATION_DOTS.getOrNull(measured.size)

    /** A null head means the face was not seen, so this dot starts again. */
    fun add(head: Point?, timeMs: Long) {
        val target = dot ?: return
        val since = dotSince
        if (head == null || since == null) {
            dotSince = if (head == null) null else timeMs
            heads.clear()
            return
        }
        if (timeMs - since > TURN_MS) heads += head
        if (timeMs - since > TURN_MS + MEASURE_MS && heads.isNotEmpty()) {
            measured += Point(heads.map { it.x }.average().toFloat(), heads.map { it.y }.average().toFloat()) to target
            dotSince = null
        }
    }

    /** Null until all dots are done, and also if the head did not follow them. */
    fun result(): HeadMap? = if (dot == null) HeadMap.fit(measured) else null

    private companion object {
        const val TURN_MS = 1100
        const val MEASURE_MS = 700
    }
}

/** The "One Euro" filter: very calm while the head is still, quick when it really moves. */
class Smoother {
    private var last: Point? = null
    private var speed = Point(0f, 0f)
    private var lastTime = 0L

    fun next(at: Point, timeMs: Long): Point {
        val before = last
        val seconds = ((timeMs - lastTime) / 1000f).coerceIn(0.005f, 0.5f)
        lastTime = timeMs
        if (before == null) return at.also { last = it }
        val s = share(SPEED_CUTOFF, seconds)
        speed = Point(mix(speed.x, (at.x - before.x) / seconds, s), mix(speed.y, (at.y - before.y) / seconds, s))
        val share = share(STILL_CUTOFF + QUICKNESS * hypot(speed.x, speed.y), seconds)
        return Point(mix(before.x, at.x, share), mix(before.y, at.y, share)).also { last = it }
    }

    private fun mix(old: Float, new: Float, share: Float) = old + share * (new - old)
    private fun share(cutoff: Float, seconds: Float) = 1f / (1f + 1f / (2f * PI.toFloat() * cutoff * seconds))

    private companion object {
        // shortcut: values chosen by calculation, adjust after trying on a real phone.
        const val STILL_CUTOFF = 0.7f
        const val QUICKNESS = 3f
        const val SPEED_CUTOFF = 1f
    }
}

/** Where the cursor was during the last seconds. */
class Trail {
    private val places = ArrayDeque<Pair<Long, Point>>()

    fun add(place: Point, timeMs: Long) {
        places.addLast(timeMs to place)
        while (timeMs - places.first().first > KEEP_MS) places.removeFirst()
    }

    /** The place at that time, or the oldest one still known. Null if there is none. */
    fun at(timeMs: Long): Point? = (places.lastOrNull { it.first <= timeMs } ?: places.firstOrNull())?.second

    private companion object { const val KEEP_MS = 3000 }
}

/** Turns a black and white camera picture upright. Each result is one opaque gray pixel. */
fun uprightGray(gray: ByteArray, rowStride: Int, width: Int, height: Int, degrees: Int): IntArray {
    // Where the first pixel goes, and how far to move for the next column and the next row.
    val (first, column, row) = when (degrees) {
        90 -> Triple(height - 1, height, -1)
        180 -> Triple(width * height - 1, -1, -width)
        270 -> Triple((width - 1) * height, -height, 1)
        else -> Triple(0, 1, width)
    }
    val out = IntArray(width * height)
    for (y in 0 until height) for (x in 0 until width) {
        val shade = gray[y * rowStride + x].toInt() and 0xFF
        out[first + x * column + y * row] = 0xFF shl 24 or (shade shl 16) or (shade shl 8) or shade
    }
    return out
}
