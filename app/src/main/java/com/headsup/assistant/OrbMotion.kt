package com.headsup.assistant

import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.sqrt

/** Glides to a target without swinging past it. Exact for any time step, so a slow phone cannot make it jump. */
private class Glide(var value: Float) {
    private var speed = 0f

    fun toward(target: Float, pull: Float, dt: Float) {
        val away = value - target
        val push = speed + pull * away
        val fade = exp(-pull * dt)
        value = target + (away + push * dt) * fade
        speed = (speed - pull * push * dt) * fade
    }

    fun jump(target: Float) {
        value = target
        speed = 0f
    }

    fun isAt(target: Float) = kotlin.math.abs(value - target) < 0.002f && kotlin.math.abs(speed) < 0.002f
}

/** How the orb moves. All values go from 0 to 1. */
class OrbMotion {
    private val light = Glide(0f)
    private val orange = Glide(0f)
    private val sound = Glide(0f)
    private var wasHeard = false

    /** 0 is night, 1 is full light. */
    val dawn get() = light.value.coerceIn(0f, 1f)
    /** How far the orange of "heads up" has risen. */
    val heat get() = orange.value.coerceIn(0f, 1f)
    val voice get() = sound.value.coerceIn(0f, 1f)
    /** The wave that leaves the orb: 0 at "heads up", 1 when it is gone. */
    var burst = 1f
        private set
    var time = 0f
        private set
    /** Off and still, so there is nothing new to draw. */
    var resting = false
        private set

    fun step(dawn: Float, heard: Boolean, loudness: Float, dt: Float) {
        time += dt
        if (heard && !wasHeard) burst = 0f
        wasHeard = heard
        burst = (burst + dt / WAVE_SECONDS).coerceAtMost(1f)
        light.toward(dawn, SUNRISE, dt)
        orange.toward(if (heard) 1f else 0f, if (heard) RISE else SINK, dt)
        sound.toward(loudness, if (loudness > sound.value) LOUDER else SOFTER, dt)
        resting = dawn == 0f && !heard && burst == 1f && light.isAt(0f) && orange.isAt(0f) && sound.isAt(0f)
    }

    /** A touch makes it ripple. */
    fun poke() = sound.jump(0.9f)

    /** For phones with animations switched off. */
    fun jump(dawn: Float, heard: Boolean) {
        light.jump(dawn)
        orange.jump(if (heard) 1f else 0f)
        sound.jump(0f)
        burst = 1f
        resting = true
    }

    private companion object {
        const val WAVE_SECONDS = 1.2f
        const val SUNRISE = 2.4f
        const val RISE = 7f
        const val SINK = 3f
        const val LOUDER = 26f
        const val SOFTER = 7f
    }
}

/** 0 in a quiet room, 1 for a loud voice close by. */
fun loudness(sound: ShortArray): Float =
    (log10(rms(sound).coerceAtLeast(1.0) / QUIET) / log10(LOUD / QUIET)).toFloat().coerceIn(0f, 1f)

/** The average strength of the sound. */
fun rms(sound: ShortArray) = sqrt(sound.sumOf { it.toDouble() * it } / sound.size)

private const val QUIET = 150.0
private const val LOUD = 8000.0

/** How light it is for what the service is doing. */
fun dawnFor(status: String?) = when (status) {
    null -> 0f
    ListenService.READY -> 1f
    else -> 0.35f // Getting ready, or resting.
}
