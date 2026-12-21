package com.afkeyboard.settings

import android.content.Context
import com.afkeyboard.pipeline.Keyterms
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction

/** The user's names and words, sent to Deepgram with every Dictation. Plain text, one per line. */
class VocabularyStore(private val directory: File) {
    constructor(context: Context) : this(context.filesDir)

    val file = File(directory, "vocabulary.txt")

    /** The terms to send: the saved ones, or an empty list if none are saved, the file can't be read, or Deepgram would reject them. */
    fun load(): List<String> =
        read()?.takeIf { Keyterms.tokensOverLimit(it) == 0 } ?: emptyList()

    /** The terms to edit: the saved ones, an empty list if none were saved, or null if the file can't be read. */
    fun read(): List<String>? {
        if (!file.exists()) return emptyList()
        return try {
            val bytes = file.readBytes()
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val text = decoder.decode(ByteBuffer.wrap(bytes)).toString()
            Keyterms.parse(text)
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    /** Saves one term per line and returns 0; or saves nothing and returns how far over Deepgram's limit the list is. */
    fun save(text: String): Int {
        val terms = Keyterms.parse(text)
        val over = Keyterms.tokensOverLimit(terms)
        if (over > 0) return over
        directory.mkdirs()
        file.writeText(terms.joinToString("\n"), Charsets.UTF_8)
        return 0
    }
}
