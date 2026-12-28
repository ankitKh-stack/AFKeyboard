package com.afkeyboard.dictation

import kotlin.math.log10
import kotlin.math.sqrt

/**
 * How far one recording's sound rises above the room's noise, 0 to 1, for the waveform. A fixed threshold can't do this:
 * on the A54 a noisy room peaks as loud as quiet speech. Speech dips to the room's noise between syllables, so the
 * quietest recent chunk is that noise.
 */
internal class SpeechMeter {
    private val recent = ArrayDeque<Float>()

    fun level(chunk: ShortArray): Float {
        val power = chunk.sumOf { it.toDouble() * it } / chunk.size
        if (power < 1.0) return 0f // empty audio, not the room
        val db = 20f * log10(sqrt(power) / 32768).toFloat()
        recent.addLast(db)
        if (recent.size > NOISE_CHUNKS) recent.removeFirst()
        return ((db - recent.min() - ABOVE_NOISE_DB) / SPEECH_RANGE_DB).coerceIn(0f, 1f)
    }

    private companion object {
        const val NOISE_CHUNKS = 100 // 2 s of 20 ms chunks
        const val ABOVE_NOISE_DB = 10f // steady noise wavers by less than this
        const val SPEECH_RANGE_DB = 20f
    }
}
