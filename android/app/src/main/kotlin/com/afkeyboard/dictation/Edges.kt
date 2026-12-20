package com.afkeyboard.dictation

import kotlinx.coroutines.flow.Flow

/** 16 kHz mono 16-bit audio. The microphone is open only while the flow is collected; a broken microphone throws. */
fun interface Microphone {
    fun listen(): Flow<ShortArray>
}

/** Puts text at the cursor; false if there's no field to take it. */
fun interface Inserter {
    fun insert(text: String): Boolean
}
