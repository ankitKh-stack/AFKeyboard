package com.afkeyboard.bubble

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import com.afkeyboard.dictation.Microphone
import com.afkeyboard.dictation.SAMPLE_RATE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

object PhoneMicrophone : Microphone {
    private const val CHUNK = SAMPLE_RATE / 50 // 20 ms
    private const val STALLED_MS = 2_000 // first audio takes about half a second

    @Volatile
    var audioSessionId: Int = AudioManager.AUDIO_SESSION_ID_GENERATE
        private set

    @SuppressLint("MissingPermission") // without it startRecording throws, which shows as "No sound"
    override fun listen() = flow {
        val recorder = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION, SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
            SAMPLE_RATE * 2, // bytes: a second of slack, so a busy phone loses no audio
        )
        audioSessionId = recorder.audioSessionId
        try {
            recorder.startRecording()
            var lastAudio = SystemClock.elapsedRealtime()
            while (true) {
                val chunk = ShortArray(CHUNK)
                // Not a blocking read: that couldn't be cancelled if the microphone stalls.
                val read = recorder.read(chunk, 0, CHUNK, AudioRecord.READ_NON_BLOCKING)
                check(read >= 0) { "microphone error $read" }
                if (read > 0) {
                    lastAudio = SystemClock.elapsedRealtime()
                    emit(chunk.copyOf(read))
                } else {
                    check(SystemClock.elapsedRealtime() - lastAudio < STALLED_MS) { "microphone stalled" }
                    delay(10)
                }
            }
        } finally {
            audioSessionId = AudioManager.AUDIO_SESSION_ID_GENERATE
            recorder.release()
        }
    }.flowOn(Dispatchers.IO)
}
