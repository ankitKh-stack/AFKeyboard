package com.afkeyboard.bubble

import android.content.Context
import android.content.pm.ApplicationInfo
import com.afkeyboard.pipeline.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val RECORDING_MS = 15 * 60_000L

/**
 * For the silence test: a debug build keeps the WAVs it sends, for 15 minutes after `android/record-silence.ps1` starts it
 * over USB. The script stops it sooner; the limit is for when the cable comes out first. Audio is otherwise never saved.
 */
fun keepingRecordings(context: Context, http: Http) = Http { request ->
    val debuggable = context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    if (debuggable && request.contentType == "audio/wav") withContext(Dispatchers.IO) {
        val started = File(context.filesDir, "recording-started").lastModified() // 0 if it isn't there
        val now = System.currentTimeMillis()
        if (now - started in 0..RECORDING_MS) File(context.filesDir, "recordings/$now.wav").writeBytes(request.body!!)
    }
    http.send(request)
}
