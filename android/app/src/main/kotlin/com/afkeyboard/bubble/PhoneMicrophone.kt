package com.afkeyboard.bubble

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.afkeyboard.dictation.Microphone
import com.afkeyboard.dictation.SAMPLE_RATE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

object PhoneMicrophone : Microphone {
    private const val CHUNK = SAMPLE_RATE / 50 // 20 ms

    @SuppressLint("MissingPermission") // without it startRecording throws, which is a failed Dictation
    override fun listen() = flow {
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            SAMPLE_RATE * 2, // bytes: a second of slack, so a busy phone loses no audio
        )
        try {
            recorder.startRecording()
            while (true) {
                val chunk = ShortArray(CHUNK)
                val read = recorder.read(chunk, 0, CHUNK)
                check(read > 0) { "microphone error $read" }
                emit(chunk.copyOf(read))
            }
        } finally {
            recorder.release()
        }
    }.flowOn(Dispatchers.IO)
}
