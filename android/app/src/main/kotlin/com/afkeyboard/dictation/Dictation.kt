package com.afkeyboard.dictation

import android.text.InputType
import com.afkeyboard.diagnostics.ProblemKind
import com.afkeyboard.diagnostics.ProblemLog
import com.afkeyboard.diagnostics.ProblemStep
import com.afkeyboard.pipeline.DictationPipeline
import com.afkeyboard.pipeline.PipelineFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.log10

/** STARTING is a press whose first audio hasn't arrived yet, so nothing is heard. */
enum class Look(val active: Boolean, val capturing: Boolean = false, val retryable: Boolean = false) {
    READY(false),
    STARTING(true, capturing = true),
    LISTENING(true, capturing = true),
    THINKING(true),
    COPIED(false),
    COPIED_FIELD_CHANGED(false),
    NOT_CLEANED(false),
    NO_SOUND(false),
    NOTHING_HEARD(false),
    NO_CONNECTION(false, retryable = true),
    BAD_API_KEY(false, retryable = true),
    SERVICE_ERROR(false, retryable = true),
}

data class Bubble(
    val visible: Boolean,
    val look: Look,
    val countdown: Int? = null,
    val handsFree: Boolean = false,
)

/** What Home can currently do to recover the last Dictation. */
data class RecoveryState(
    val canRetry: Boolean = false,
    val canCopy: Boolean = false,
    val retrying: Boolean = false,
)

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
    private val problems: ProblemLog? = null,
    private val onRecovery: (RecoveryState) -> Unit = {},
    private val onLevel: (Float) -> Unit = {},
) {
    private var bubble = Bubble(visible = false, Look.READY)
    private var recovery = RecoveryState()
    private var fieldTakesText = false
    private var onPassword = false
    private var activeField: Any? = null
    private var targetField: Any? = null
    private var failedAudio: ByteArray? = null
    private var failedTargetField: Any? = null
    private var lastText: String? = null
    private var retryingFromHome = false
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
        if (handsFree && bubble.look.capturing) {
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
        if (handsFree || !bubble.look.capturing) return false
        if (distance <= dragDistance || now() - pressedAt >= SHORT_TAP_MS) return false
        dragging = true
        discard()
        return true
    }

    fun release() {
        if (dragging) {
            dragging = false
            return
        }
        if (handsFree || !bubble.look.capturing) return
        if (now() - pressedAt < SHORT_TAP_MS) {
            handsFree = true
            become(bubble.look, bubble.countdown)
            return
        }
        finishOrDiscard()
    }

    fun cancel() {
        if (!bubble.look.active) return
        discard()
    }

    /** Single click / TalkBack activation: starts Hands-free when idle, or finishes when capturing. */
    fun tap() {
        if (bubble.look.capturing) {
            handsFree = false
            finishOrDiscard()
            return
        }
        if (bubble.look.active) return
        job?.cancel()
        pressedAt = now()
        handsFree = true
        dragging = false
        released = false
        samplesLeft = LAST_WORD_SAMPLES
        become(Look.STARTING)
        job = scope.launch { run() }
    }

    /** Screen turned off, or a call or another app took the microphone: process what was said so far. */
    fun interrupt() {
        when (bubble.look) {
            Look.STARTING -> discard()
            Look.LISTENING -> {
                beginThinking()
                stopRecording?.invoke()
            }
            else -> {}
        }
    }

    /**
     * Retries the last failed Dictation. From the bubble ([copyOnly] = false), inserts if the original field
     * still has the cursor and copies otherwise; from Home ([copyOnly] = true), always copies.
     * [onResult] receives null if the retry was cancelled before finishing.
     */
    fun retry(copyOnly: Boolean = false, onResult: ((Look?) -> Unit)? = null) {
        val wav = failedAudio ?: return
        if (bubble.look.active) return
        val target = failedTargetField
        job?.cancel()
        retryingFromHome = copyOnly
        become(Look.THINKING)
        job = scope.launch {
            var outcome: Look? = null
            val result = try {
                process(wav, target, copyOnly).also { outcome = it }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                problems?.record(ProblemStep.INSERTION, ProblemKind.UNEXPECTED_ERROR)
                Look.SERVICE_ERROR.also { outcome = it }
            } finally {
                retryingFromHome = false
                onResult?.invoke(outcome)
            }
            finishMessage(result)
        }
    }

    /** Copies the last produced text to the clipboard. Returns true if there was text to copy. */
    fun copyLast(): Boolean {
        val text = lastText ?: return false
        if (bubble.look.active) return false
        clipboard.copy(text)
        return true
    }

    private fun finishOrDiscard() {
        when (bubble.look) {
            Look.STARTING -> discard()
            Look.LISTENING -> {
                released = true
                beginThinking()
            }
            else -> {}
        }
    }

    private fun discard() {
        job?.cancel()
        handsFree = false
        retryingFromHome = false
        become(Look.READY)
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
            problems?.record(ProblemStep.INSERTION, ProblemKind.UNEXPECTED_ERROR)
            Look.SERVICE_ERROR
        }
        finishMessage(result)
    }

    private suspend fun finishMessage(result: Look) {
        if (result != Look.READY) {
            become(result)
            delay(if (result.retryable) RETRY_MESSAGE_MS else MESSAGE_MS)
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
            problems?.record(ProblemStep.MICROPHONE, ProblemKind.MIC_FAILED)
            return Look.NO_SOUND
        }
        if (audio.all { chunk -> chunk.all { it in -NO_SIGNAL_PEAK..NO_SIGNAL_PEAK } }) {
            failedAudio = null
            failedTargetField = null
            lastText = null
            problems?.record(ProblemStep.MICROPHONE, ProblemKind.NO_SOUND)
            return Look.NO_SOUND
        }
        return process(wav(audio), targetField, copyOnly = false)
    }

    private suspend fun process(wav: ByteArray, target: Any?, copyOnly: Boolean): Look {
        val result = pipeline.run(wav)
        if (result.failure != null) {
            lastText = null
            return when (result.failure) {
                PipelineFailure.NOTHING_HEARD -> {
                    failedAudio = null
                    failedTargetField = null
                    Look.NOTHING_HEARD
                }
                PipelineFailure.NO_CONNECTION -> {
                    failedAudio = wav
                    failedTargetField = target
                    Look.NO_CONNECTION
                }
                PipelineFailure.BAD_API_KEY -> {
                    failedAudio = wav
                    failedTargetField = target
                    Look.BAD_API_KEY
                }
                PipelineFailure.SERVICE_ERROR -> {
                    failedAudio = wav
                    failedTargetField = target
                    Look.SERVICE_ERROR
                }
            }
        }
        val text = result.cleanedText ?: result.rawTranscript
        val clean = text.replace(LINE_BREAKS, " ") // a line break could act as Enter
        failedAudio = null
        failedTargetField = null
        lastText = clean
        val notCleaned = result.cleanedText == null
        if (copyOnly) {
            clipboard.copy(clean)
            return Look.COPIED
        }
        if (target == null || activeField != target) {
            clipboard.copy(clean)
            return Look.COPIED_FIELD_CHANGED
        }
        if (!inserter.insert(clean)) {
            problems?.record(ProblemStep.INSERTION, ProblemKind.UNEXPECTED_ERROR)
            clipboard.copy(clean)
            return Look.COPIED
        }
        return if (notCleaned) Look.NOT_CLEANED else Look.READY
    }

    /** Goes on for a moment after release, so the last word isn't cut off. */
    private suspend fun record(): List<ShortArray> {
        val chunks = mutableListOf<ShortArray>()
        try {
            coroutineScope {
                val captureScope = this
                var capJob: Job? = null
                var collector: Job? = null
                collector = launch {
                    microphone.listen().transformWhile {
                        if (bubble.look == Look.STARTING) {
                            become(Look.LISTENING)
                            capJob = captureScope.launch { countDownToCap { collector?.cancel() } }
                        }
                        if (bubble.look == Look.LISTENING) onLevel(chunkLevel(it))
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
            onLevel(0f)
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
        val next = Bubble(visible, look, countdown, handsFree = handsFree && look.capturing)
        if (next != bubble) {
            bubble = next
            show(next)
        }
        notifyRecovery()
    }

    private fun notifyRecovery() {
        val next = RecoveryState(
            canRetry = failedAudio != null && !bubble.look.active,
            canCopy = lastText != null && !bubble.look.active,
            retrying = retryingFromHome,
        )
        if (next == recovery) return
        recovery = next
        onRecovery(next)
    }

    private companion object {
        const val SHORT_TAP_MS = 300L
        const val MAX_RECORDING_MS = 120_000L
        const val COUNTDOWN_SECONDS = 10
        const val MESSAGE_MS = 2_000L
        const val RETRY_MESSAGE_MS = 5_000L

        // About -64 dBFS, a tenth of the quietest speech on the A54. Silence there can be as loud as speech, so this only
        // catches a muted or blocked microphone; silence is sent, and comes back as an empty transcript.
        const val NO_SIGNAL_PEAK = 20

        // 200 ms. On the A54 audio arrives 38-45 ms after it was spoken, and people let go as the word ends.
        const val LAST_WORD_SAMPLES = SAMPLE_RATE / 5
        val LINE_BREAKS = Regex("[\\r\\n]+")

        // Peak on a -50..0 dB scale, matching Windows Pill.LevelToBar so speech fills the bars.
        fun chunkLevel(chunk: ShortArray): Float {
            var peak = 0
            for (sample in chunk) {
                val level = abs(sample.toInt())
                if (level > peak) peak = level
            }
            if (peak <= 0) return 0f
            return ((20f * log10(peak / 32768f) + 50f) / 50f).coerceIn(0f, 1f)
        }

        fun isPassword(inputType: Int) = inputType and (InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION) in setOf(
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
        )
    }
}
