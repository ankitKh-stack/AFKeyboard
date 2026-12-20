package com.afkeyboard.dictation

import java.nio.ByteBuffer
import java.nio.ByteOrder

const val SAMPLE_RATE = 16_000

/** A mono 16-bit WAV file, in memory. */
fun wav(audio: List<ShortArray>): ByteArray {
    val dataBytes = audio.sumOf { it.size } * 2
    val file = ByteBuffer.allocate(44 + dataBytes).order(ByteOrder.LITTLE_ENDIAN)
    file.put("RIFF".encodeToByteArray()).putInt(36 + dataBytes).put("WAVE".encodeToByteArray())
    file.put("fmt ".encodeToByteArray()).putInt(16)
    file.putShort(1).putShort(1) // PCM, mono
    file.putInt(SAMPLE_RATE).putInt(SAMPLE_RATE * 2) // samples and bytes a second
    file.putShort(2).putShort(16) // bytes and bits a sample
    file.put("data".encodeToByteArray()).putInt(dataBytes)
    for (chunk in audio) for (sample in chunk) file.putShort(sample)
    return file.array()
}
