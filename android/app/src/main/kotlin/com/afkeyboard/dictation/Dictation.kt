package com.afkeyboard.dictation

import android.text.InputType
import com.afkeyboard.pipeline.DictationPipeline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch

/** STARTING is a press whose first audio hasn't arrived yet, so nothing is heard. */
enum class Look(val active: Boolean) { READY(false), STARTING(true), LISTENING(true), THINKING(true), FAILED(false) }

data class Bubble(val visible: Boolean, val look: Look)

/** The rules of a Dictation, from pressing the bubble to Insertion. Call it, and run [scope], on one thread. */
class Dictation(
    private val scope: CoroutineScope,
    private val microphone: Microphone,
    private val pipeline: DictationPipeline,
    private val inserter: Inserter,
    private val show: (Bubble) -> Unit,
) {
    private var bubble = Bubble(visible = false, Look.READY)
    private var fieldTakesText = false
    private var onPassword = false
    private var released = false
    private var samplesLeft = 0
    private var job: Job? = null

    /** [inputType] is the [InputType] of the field with the cursor, or TYPE_NULL if there is none. */
    fun onField(inputType: Int, keyboardOpen: Boolean) {
        onPassword = isPassword(inputType)
        fieldTakesText = keyboardOpen && !onPassword && inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT
        become(bubble.look)
    }

    fun press() {
        if (bubble.look.active) return
        job?.cancel() // the last Dictation's failed state
        released = false
        samplesLeft = LAST_WORD_SAMPLES
        become(Look.STARTING)
        job = scope.launch { run() }
    }

    fun release() {
        when (bubble.look) {
            Look.STARTING -> {
                job?.cancel()
                become(Look.READY)
            }
            Look.LISTENING -> {
                released = true
                become(Look.THINKING)
            }
            else -> {}
        }
    }

    private suspend fun run() {
        val inserted = try {
            val text = pipeline.run(wav(record()))
            !onPassword && inserter.insert(text.replace(LINE_BREAKS, " ")) // a line break could act as Enter
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (!inserted) {
            become(Look.FAILED)
            delay(FAILED_MS)
        }
        become(Look.READY)
    }

    /** Goes on for a moment after release, so the last word isn't cut off. */
    private suspend fun record(): List<ShortArray> = microphone.listen().transformWhile {
        if (bubble.look == Look.STARTING) become(Look.LISTENING)
        emit(it)
        if (released) samplesLeft -= it.size
        samplesLeft > 0
    }.toList()

    private fun become(look: Look) {
        val visible = fieldTakesText || look.active || look == Look.FAILED && !onPassword
        val next = Bubble(visible, look)
        if (next == bubble) return
        bubble = next
        show(next)
    }

    private companion object {
        const val FAILED_MS = 2_000L

        // 200 ms. On the A54 audio arrives 38-45 ms after it was spoken, and people let go as the word ends.
        const val LAST_WORD_SAMPLES = SAMPLE_RATE / 5
        val LINE_BREAKS = Regex("[\\r\\n]+")

        fun isPassword(inputType: Int) = inputType and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION) in setOf(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
        )
    }
}
