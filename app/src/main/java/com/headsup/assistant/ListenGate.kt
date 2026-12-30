package com.headsup.assistant

data class MicState(val screenOn: Boolean, val inCall: Boolean, val otherAppRecording: Boolean)

enum class Gate { LISTEN, PAUSED_OTHER_APP, OFF_SCREEN }

fun gate(state: MicState): Gate = when {
    !state.screenOn -> Gate.OFF_SCREEN
    state.inCall || state.otherAppRecording -> Gate.PAUSED_OTHER_APP
    else -> Gate.LISTEN
}

/** Android lists our own recording too, so it must not count as another app. */
fun othersRecording(activeSessions: List<Int>, ownSession: Int?): Boolean = activeSessions.any { it != ownSession }

/** Lets sound through and drops silence, so speech recognition can rest. One chunk is 100 ms. */
class SoundDetector {
    private val before = ArrayDeque<ShortArray>()
    private var noiseFloor = MIN_FLOOR
    private var chunksLeft = 0

    /** Returns the chunks to recognise. Keeps the chunk, so pass a new array each time. */
    fun accept(chunk: ShortArray): List<ShortArray> {
        val level = rms(chunk)
        val loud = level > noiseFloor * LOUD_RATIO
        // The floor drops at once and rises slowly, so speech stands out but a steady hum fades away.
        noiseFloor = minOf(level, noiseFloor * FLOOR_RISE).coerceAtLeast(MIN_FLOOR)

        if (loud) chunksLeft = CHUNKS_AFTER + 1
        if (chunksLeft == 0) {
            before.addLast(chunk)
            if (before.size > CHUNKS_BEFORE) before.removeFirst()
            return emptyList()
        }
        chunksLeft--
        return (before + chunk).also { before.clear() }
    }

    private companion object {
        const val MIN_FLOOR = 25.0
        const val LOUD_RATIO = 2.5
        const val FLOOR_RISE = 1.08
        const val CHUNKS_BEFORE = 5
        const val CHUNKS_AFTER = 10
    }
}

/**
 * Brings quiet and loud voices to about the same volume, because the speech model misses quiet ones.
 * It follows the loudest recent sound, and slides between volumes so nothing clicks.
 */
class Volume {
    private var loudest = 0.0
    private var last: Double? = null

    fun even(chunk: ShortArray): ShortArray {
        loudest = maxOf(rms(chunk), loudest * FADE)
        val next = minOf(MOST, WANTED / loudest.coerceAtLeast(1.0))
        val from = last ?: next
        last = next
        return ShortArray(chunk.size) { i ->
            (chunk[i] * (from + (next - from) * i / chunk.size)).coerceIn(Short.MIN_VALUE.toDouble(), Short.MAX_VALUE.toDouble()).toInt().toShort()
        }
    }

    private companion object {
        const val WANTED = 3000.0
        const val MOST = 16.0
        const val FADE = 0.97
    }
}
