package com.headsup.assistant

import kotlin.math.sqrt

data class MicState(val screenOn: Boolean, val inCall: Boolean, val otherAppRecording: Boolean, val bankOpen: Boolean = false)

enum class Gate { LISTEN, PAUSED_OTHER_APP, PAUSED_BANK, OFF_SCREEN }

fun gate(state: MicState): Gate = when {
    !state.screenOn -> Gate.OFF_SCREEN
    state.bankOpen -> Gate.PAUSED_BANK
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
        val level = loudness(chunk)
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

    private fun loudness(chunk: ShortArray) = sqrt(chunk.sumOf { it.toDouble() * it } / chunk.size)

    private companion object {
        const val MIN_FLOOR = 60.0
        const val LOUD_RATIO = 2.5
        const val FLOOR_RISE = 1.05
        const val CHUNKS_BEFORE = 5
        const val CHUNKS_AFTER = 10
    }
}
