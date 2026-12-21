package com.afkeyboard.dictation

import android.text.InputType
import com.afkeyboard.pipeline.DictationPipeline
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch

/** STARTING is a press whose first audio hasn't arrived yet, so nothing is heard. */
enum class Look(val active: Boolean) {
    READY(false), STARTING(true), LISTENING(true), THINKING(true),
    COPIED(false), COPIED_FIELD_CHANGED(false), NO_SOUND(false), NOTHING_HEARD(false), FAILED(false),
}

data class Bubble(val visible: Boolean, val look: Look, val countdown: Int? = null)

/** The rules of a Dictation, from pressing the bubble to Insertion. Call it, and run [scope], on one thread. */
class Dictation(
    private val scope: CoroutineScope,
    private val microphone: Microphone,
    private val pipeline: DictationPipeline,
    private val inserter: Inserter,
    private val clipboard: Clipboard,
    private val show: (Bubble) -> Unit,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
    private val dragDistance: Float = 24f,
) {
    private var bubble = Bubble(visible = false, Look.READY)
    private var fieldTakesText = false
    private var onPassword = false
    private var activeField: Any? = null
    private var targetField: Any? = null
    private var pressedAt = 0L
    private var handsFree = false
    private var dragging = false
    private var released = false
    private var samplesLeft = 0
    private var stopRecording: (() -> Unit)? = null
    private var job: Job? = null

    /**
     * [inputType] is the [InputType] of the field with the cursor, or TYPE_NULL if there is none.
     * [field] identifies the current input session: a new value when the cursor moves to another field or app,
     * unchanged when the same field restarts its input, and null when no field has input.
     */
    fun onField(inputType: Int, keyboardOpen: Boolean, field: Any? = if (inputType == InputType.TYPE_NULL) null else 1) {
        onPassword = isPassword(inputType)
        fieldTakesText = keyboardOpen && !onPassword && inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_TEXT
        activeField = if (fieldTakesText) field else null
        become(bubble.look, bubble.countdown)
    }

    fun press() {
        if (handsFree && bubble.look in setOf(Look.STARTING, Look.LISTENING)) {
            handsFree = false
            finishOrDiscard()
            return
        }
        if (bubble.look.active) return
        job?.cancel() // the last Dictation's message
        pressedAt = now()
        handsFree = false
        dragging = false
        released = false
        samplesLeft = LAST_WORD_SAMPLES
        become(Look.STARTING)
        job = scope.launch { run() }
    }

    /** True while this gesture is dragging the bubble. */
    fun move(distance: Float): Boolean {
        if (dragging) return true
        if (handsFree || bubble.look !in setOf(Look.STARTING, Look.LISTENING)) return false
        if (distance <= dragDistance || now() - pressedAt >= SHORT_TAP_MS) return false
        dragging = true
        job?.cancel()
        become(Look.READY)
        return true
    }

    fun release() {
        if (dragging) {
            dragging = false
            return
        }
        if (handsFree) return
        if (bubble.look !in setOf(Look.STARTING, Look.LISTENING)) return
        if (now() - pressedAt < SHORT_TAP_MS) {
            handsFree = true
            return
        }
        finishOrDiscard()
    }

    fun cancel() {
        if (!bubble.look.active) return
        job?.cancel()
        handsFree = false
        become(Look.READY)
    }

    /** Screen turned off, or a call or another app took the microphone: process what was said so far. */
    fun interrupt() {
        when (bubble.look) {
            Look.STARTING -> {
                job?.cancel()
                handsFree = false
                become(Look.READY)
            }
            Look.LISTENING -> {
                beginThinking()
                stopRecording?.invoke()
            }
            else -> {}
        }
    }

    private fun finishOrDiscard() {
        when (bubble.look) {
            Look.STARTING -> {
                job?.cancel()
                become(Look.READY)
            }
            Look.LISTENING -> {
                released = true
                beginThinking()
            }
            else -> {}
        }
    }

    private fun beginThinking() {
        targetField = activeField
        handsFree = false
        become(Look.THINKING)
    }

    private suspend fun run() {
        val result = try {
            dictate()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Look.FAILED
        }
        if (result != Look.READY) {
            become(result)
            delay(MESSAGE_MS)
        }
        become(Look.READY)
    }

    /** READY once the text is inserted, otherwise what went wrong. */
    private suspend fun dictate(): Look {
        val audio = try {
            record()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return Look.NO_SOUND
        }
        if (audio.all { chunk -> chunk.all { it in -NO_SIGNAL_PEAK..NO_SIGNAL_PEAK } }) return Look.NO_SOUND
        val text = pipeline.run(wav(audio))
        if (text.isEmpty()) return Look.NOTHING_HEARD
        val clean = text.replace(LINE_BREAKS, " ") // a line break could act as Enter
        if (targetField == null || activeField != targetField) {
            clipboard.copy(clean)
            return Look.COPIED_FIELD_CHANGED
        }
        if (!inserter.insert(clean)) {
            clipboard.copy(clean)
            return Look.COPIED
        }
        return Look.READY
    }

    /** Goes on for a moment after release, so the last word isn't cut off. */
    private suspend fun record(): List<ShortArray> {
        val chunks = mutableListOf<ShortArray>()
        try {
            coroutineScope {
                val recording = this
                var capJob: Job? = null
                var collector: Job? = null
                collector = launch {
                    microphone.listen().transformWhile {
                        if (bubble.look == Look.STARTING) {
                            become(Look.LISTENING)
                            capJob = recording.launch { countDownToCap { collector?.cancel() } }
                        }
                        emit(it)
                        if (released) samplesLeft -= it.size
                        samplesLeft > 0
                    }.collect { chunks += it }
                }
                stopRecording = { collector.cancel() }
                collector.join()
                capJob?.cancel()
            }
        } finally {
            stopRecording = null
        }
        return chunks
    }

    private suspend fun countDownToCap(stopRecording: () -> Unit) {
        delay(MAX_RECORDING_MS - COUNTDOWN_SECONDS * 1_000L)
        for (secondsLeft in COUNTDOWN_SECONDS downTo 1) {
            if (bubble.look != Look.LISTENING) return
            become(Look.LISTENING, countdown = secondsLeft)
            delay(1_000L)
        }
        if (bubble.look == Look.LISTENING) {
            beginThinking()
            stopRecording()
        }
    }

    private fun become(look: Look, countdown: Int? = null) {
        val visible = fieldTakesText || look.active || look != Look.READY && !onPassword
        val next = Bubble(visible, look, countdown)
        if (next == bubble) return
        bubble = next
        show(next)
    }

    private companion object {
        const val SHORT_TAP_MS = 300L
        const val MAX_RECORDING_MS = 120_000L
        const val COUNTDOWN_SECONDS = 10
        const val MESSAGE_MS = 2_000L

        // About -64 dBFS, a tenth of the quietest speech on the A54. Silence there can be as loud as speech, so this only
        // catches a muted or blocked microphone; silence is sent, and comes back as an empty transcript.
        const val NO_SIGNAL_PEAK = 20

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
