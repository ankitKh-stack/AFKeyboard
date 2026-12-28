@file:OptIn(ExperimentalCoroutinesApi::class)

package com.afkeyboard.dictation

import android.text.InputType
import com.afkeyboard.FakeHttp
import com.afkeyboard.diagnostics.ProblemLog
import com.afkeyboard.dictation.Look.BAD_API_KEY
import com.afkeyboard.dictation.Look.COPIED
import com.afkeyboard.dictation.Look.COPIED_FIELD_CHANGED
import com.afkeyboard.dictation.Look.LISTENING
import com.afkeyboard.dictation.Look.NOT_CLEANED
import com.afkeyboard.dictation.Look.NOTHING_HEARD
import com.afkeyboard.dictation.Look.NO_CONNECTION
import com.afkeyboard.dictation.Look.NO_SOUND
import com.afkeyboard.dictation.Look.READY
import com.afkeyboard.dictation.Look.SERVICE_ERROR
import com.afkeyboard.dictation.Look.STARTING
import com.afkeyboard.dictation.Look.THINKING
import com.afkeyboard.pipeline.DictationPipeline
import com.afkeyboard.pipeline.HttpAnswer
import com.afkeyboard.settings.ApiKeys
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 200 ms of audio: it reaches the app late, so this much after release is still the last word. */
private const val LAST_WORD = 3_200
private const val TEXT = InputType.TYPE_CLASS_TEXT

/** Whole Dictations, with only the microphone, focused field, clock and providers' HTTP faked. */
class DictationTest {
    private inner class Phone(test: TestScope) {
        val audio = Channel<ShortArray>(Channel.UNLIMITED)
        var micOpen = false
        var micOpened = 0
        val http = FakeHttp().apply {
            deepgram = { HttpAnswer(200, transcript("um the build is failing")) }
            groq = { HttpAnswer(200, cleaned("  The build is failing.\n")) }
        }
        var keys: ApiKeys? = ApiKeys("dg-key", "gsk-key")
        var vocabulary: List<String> = emptyList()
        var fieldTakesText = true
        val inserted = mutableListOf<String>()
        val copied = mutableListOf<String>()
        val shown = mutableListOf<Bubble>()
        val levels = mutableListOf<Float>()
        val problems = ProblemLog()
        var recovery = RecoveryState()
        val bubble get() = shown.lastOrNull() ?: Bubble(false, READY)
        val looks get() = shown.map { it.look }.fold(listOf<Look>()) { all, look -> if (all.lastOrNull() == look) all else all + look }

        val dictation = Dictation(
            test.backgroundScope,
            {
                flow {
                    micOpen = true
                    micOpened++
                    try { for (chunk in audio) emit(chunk) } finally { micOpen = false }
                }
            },
            DictationPipeline(http, { keys }, { vocabulary }, problems),
            { text -> fieldTakesText.also { if (it) inserted += text } },
            { copied += it },
            { shown += it },
            now = { test.currentTime },
            problems = problems,
            onRecovery = { recovery = it },
            onLevel = { levels += it },
        )
    }

    private fun transcript(text: String) =
        JSONObject().put("results", JSONObject().put("channels", listOf(mapOf("alternatives" to listOf(mapOf("transcript" to text)))))).toString()

    private fun cleaned(text: String) =
        JSONObject().put("choices", listOf(mapOf("message" to mapOf("content" to text)))).toString()

    private fun phone(test: suspend TestScope.(Phone) -> Unit) = runTest {
        val phone = Phone(this)
        phone.dictation.onField(TEXT, keyboardOpen = true)
        runCurrent()
        test(phone)
    }

    /** Press, first audio after the 450 ms the A54 takes, a second of speech, release, last word. */
    private fun TestScope.holdAndSpeak(phone: Phone) {
        phone.dictation.press()
        advanceTimeBy(450)
        phone.audio.trySend(shortArrayOf(1, -2))
        runCurrent()
        advanceTimeBy(1_000)
        phone.dictation.release()
        phone.audio.trySend(shortArrayOf(300))
        phone.audio.trySend(ShortArray(LAST_WORD - 1))
        phone.audio.trySend(shortArrayOf(9)) // too late to be part of it
        runCurrent()
    }

    @Test
    fun `hold, speak, release inserts the Cleaned Text`() = phone { phone ->
        holdAndSpeak(phone)

        assertEquals(listOf("The build is failing. "), phone.inserted)
        assertEquals(listOf(READY, STARTING, LISTENING, THINKING, READY), phone.looks)
        assertFalse(phone.micOpen)
    }

    @Test
    fun `two Dictations in a row have a space between them`() = phone { phone ->
        phone.http.groq = { HttpAnswer(200, cleaned("First one.")) }
        holdAndSpeak(phone)
        phone.http.groq = { HttpAnswer(200, cleaned("Second one.")) }
        holdAndSpeak(phone)

        assertEquals("First one. Second one. ", phone.inserted.joinToString(""))
    }

    @Test
    fun `line breaks are inserted as spaces`() = phone { phone ->
        phone.http.groq = { HttpAnswer(200, cleaned("One.\nTwo.\r\n\r\nThree.")) }

        holdAndSpeak(phone)

        assertEquals(listOf("One. Two. Three. "), phone.inserted)
    }

    @Test
    fun `the microphone opens on press and Listening shows when the first audio arrives`() = phone { phone ->
        advanceTimeBy(60_000)
        assertEquals(0, phone.micOpened)

        phone.dictation.press()
        advanceTimeBy(450)
        assertTrue(phone.micOpen)
        assertEquals(STARTING, phone.bubble.look)

        phone.audio.trySend(shortArrayOf(1))
        runCurrent()
        assertEquals(LISTENING, phone.bubble.look)
    }

    @Test
    fun `letting go before the microphone is listening makes no provider call`() = phone { phone ->
        phone.dictation.press()
        advanceTimeBy(400)
        phone.dictation.release()
        phone.audio.trySend(shortArrayOf(1))
        advanceTimeBy(10_000)

        assertEquals(Bubble(true, READY), phone.bubble)
        assertFalse(LISTENING in phone.looks)
        assertFalse(phone.micOpen)
        assertEquals(0, phone.http.calls.size)
        assertEquals(emptyList<String>(), phone.inserted)
    }

    @Test
    fun `Deepgram gets everything that was said as a 16 kHz mono 16-bit WAV`() = phone { phone ->
        holdAndSpeak(phone)

        val request = phone.http.calls[0]
        assertEquals("https://api.deepgram.com/v1/listen?model=nova-3&smart_format=true&language=en", request.url)
        assertEquals("Token dg-key", request.authorization)
        assertEquals("audio/wav", request.contentType)
        val wav = ByteBuffer.wrap(request.body!!).order(ByteOrder.LITTLE_ENDIAN)
        fun tag() = ByteArray(4).also { wav.get(it) }.decodeToString()
        assertEquals("RIFF", tag())
        assertEquals(36 + 2 * (2 + LAST_WORD), wav.int)
        assertEquals("WAVE", tag())
        assertEquals("fmt ", tag())
        assertEquals(16, wav.int)
        assertEquals(listOf<Short>(1, 1), listOf(wav.short, wav.short)) // PCM, mono
        assertEquals(listOf(16_000, 32_000), listOf(wav.int, wav.int)) // samples and bytes a second
        assertEquals(listOf<Short>(2, 16), listOf(wav.short, wav.short)) // bytes and bits a sample
        assertEquals("data", tag())
        assertEquals(2 * (2 + LAST_WORD), wav.int)
        assertArrayEquals(shortArrayOf(1, -2, 300), ShortArray(3) { wav.short })
        assertArrayEquals(ShortArray(LAST_WORD - 1), ShortArray(wav.remaining() / 2) { wav.short })
    }

    @Test
    fun `Groq gets the Raw Transcript with the cleanup prompt file Windows uses`() = phone { phone ->
        holdAndSpeak(phone)

        assertEquals(2, phone.http.calls.size)
        val request = phone.http.calls[1]
        assertEquals("https://api.groq.com/openai/v1/chat/completions", request.url)
        assertEquals("Bearer gsk-key", request.authorization)
        assertEquals("application/json; charset=utf-8", request.contentType)
        val json = JSONObject(request.body!!.decodeToString())
        assertEquals(setOf("model", "temperature", "reasoning_effort", "messages"), json.keys().asSequence().toSet())
        assertEquals("openai/gpt-oss-120b", json.getString("model"))
        assertEquals(0, json.getInt("temperature"))
        assertEquals("low", json.getString("reasoning_effort"))
        val messages = json.getJSONArray("messages")
        assertEquals(2, messages.length())
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertEquals(File("../../AFKeyboard/Pipeline/cleanup-prompt.txt").readText(), messages.getJSONObject(0).getString("content"))
        assertEquals("user", messages.getJSONObject(1).getString("role"))
        assertEquals("<transcript>um the build is failing</transcript>", messages.getJSONObject(1).getString("content"))
    }

    @Test
    fun `speech-to-text failures show the same short reason as Windows and insert nothing`() {
        val cases = listOf<Triple<String, Look, Phone.() -> Unit>>(
            Triple("no keys", BAD_API_KEY) { keys = null },
            Triple("wrong Deepgram key (401)", BAD_API_KEY) { http.deepgram = { HttpAnswer(401, "") } },
            Triple("no connection", NO_CONNECTION) { http.deepgram = { throw IOException("offline") } },
            Triple("Deepgram 500", SERVICE_ERROR) { http.deepgram = { HttpAnswer(500, "") } },
            Triple("Deepgram 503", SERVICE_ERROR) { http.deepgram = { HttpAnswer(503, "") } },
            Triple("Deepgram 429", SERVICE_ERROR) { http.deepgram = { HttpAnswer(429, "") } },
            Triple("Deepgram 403", SERVICE_ERROR) { http.deepgram = { HttpAnswer(403, "") } },
            Triple("unreadable speech JSON", SERVICE_ERROR) { http.deepgram = { HttpAnswer(200, "not json") } },
            Triple("missing transcript field", SERVICE_ERROR) { http.deepgram = { HttpAnswer(200, "{}") } },
        )
        for ((name, expected, arrange) in cases) phone { phone ->
            phone.arrange()
            holdAndSpeak(phone)

            assertEquals(name, emptyList<String>(), phone.inserted)
            assertEquals(name, expected, phone.bubble.look)

            advanceTimeBy(5_001)
            assertEquals(name, READY, phone.bubble.look)
        }
    }

    @Test
    fun `a provider that doesn't answer within 5 s fails with No connection and is not retried`() = phone { phone ->
        phone.http.deepgram = { awaitCancellation() }
        holdAndSpeak(phone)
        val released = currentTime

        while (phone.bubble.look == THINKING) delay(100)

        assertEquals(NO_CONNECTION, phone.bubble.look)
        assertEquals(1, phone.http.calls.size)
        assertEquals(5_000.0, (currentTime - released).toDouble(), 100.0)
    }

    @Test
    fun `a connection error, 5xx, or 429 is retried once and the Dictation carries on`() {
        val transient: List<Pair<String, () -> HttpAnswer>> = listOf(
            "connection error" to { throw IOException("reset") },
            "500" to { HttpAnswer(500, "err") },
            "503" to { HttpAnswer(503, "err") },
            "429" to { HttpAnswer(429, "err") },
        )
        for ((name, failOnce) in transient) phone { phone ->
            var dgTries = 0
            var groqTries = 0
            phone.http.deepgram = {
                if (dgTries++ == 0) failOnce() else HttpAnswer(200, transcript("um the build is failing"))
            }
            phone.http.groq = {
                if (groqTries++ == 0) failOnce() else HttpAnswer(200, cleaned("The build is failing."))
            }

            holdAndSpeak(phone)

            assertEquals(name, listOf("The build is failing. "), phone.inserted)
            assertEquals(name, 2, dgTries)
            assertEquals(name, 2, groqTries)
        }
    }

    @Test
    fun `a 401 is not retried`() = phone { phone ->
        phone.http.deepgram = { HttpAnswer(401, "") }
        holdAndSpeak(phone)

        assertEquals(BAD_API_KEY, phone.bubble.look)
        assertEquals(1, phone.http.calls.size)
    }

    @Test
    fun `if only cleanup fails, the Raw Transcript is inserted and the bubble says Not cleaned`() {
        val cleanupFailures = mapOf<String, Phone.() -> Unit>(
            "no connection" to { http.groq = { throw IOException("offline") } },
            "401" to { http.groq = { HttpAnswer(401, "") } },
            "500" to { http.groq = { HttpAnswer(500, "") } },
            "null content" to { http.groq = { HttpAnswer(200, """{"choices":[{"message":{"content":null}}]}""") } },
            "unreadable cleanup answer" to { http.groq = { HttpAnswer(200, "not json") } },
        )
        for ((name, arrange) in cleanupFailures) phone { phone ->
            phone.arrange()
            holdAndSpeak(phone)

            assertEquals(name, listOf("um the build is failing "), phone.inserted)
            assertEquals(name, NOT_CLEANED, phone.bubble.look)
            assertFalse(name, phone.recovery.canRetry)
            assertTrue(name, phone.recovery.canCopy)

            advanceTimeBy(2_001)
            assertEquals(name, READY, phone.bubble.look)
        }
    }

    /** Everything the microphone gives between press and release peaks at [peak], of 32768. */
    private fun TestScope.holdWithPeak(phone: Phone, peak: Short) {
        phone.dictation.press()
        phone.audio.trySend(shortArrayOf(0, peak, 0))
        runCurrent()
        advanceTimeBy(300)
        phone.dictation.release()
        phone.audio.trySend(ShortArray(LAST_WORD))
        runCurrent()
    }

    @Test
    fun `a muted or blocked microphone shows No sound and makes no provider call`() {
        for (peak in listOf<Short>(0, 3, -3)) phone { phone ->
            holdWithPeak(phone, peak)

            assertEquals(Bubble(true, NO_SOUND), phone.bubble)
            assertEquals(0, phone.http.calls.size)
            assertEquals(emptyList<String>(), phone.inserted)

            advanceTimeBy(2_001)
            assertEquals(READY, phone.bubble.look)
        }
    }

    @Test
    fun `the quietest speech measured on the A54 is sent`() {
        for (peak in listOf<Short>(197, -197)) phone { phone -> // 0.006 of full scale
            holdWithPeak(phone, peak)

            assertEquals(listOf("The build is failing. "), phone.inserted)
        }
    }

    @Test
    fun `an empty Raw Transcript shows Nothing heard, and isn't sent for cleanup`() = phone { phone ->
        phone.http.deepgram = { HttpAnswer(200, transcript(" \n")) }
        holdAndSpeak(phone)

        assertEquals(Bubble(true, NOTHING_HEARD), phone.bubble)
        assertEquals(1, phone.http.calls.size)
        assertEquals(emptyList<String>(), phone.inserted)
    }

    @Test
    fun `an empty Cleaned Text shows Nothing heard`() = phone { phone ->
        phone.http.groq = { HttpAnswer(200, cleaned(" \n")) }
        holdAndSpeak(phone)

        assertEquals(Bubble(true, NOTHING_HEARD), phone.bubble)
        assertEquals(emptyList<String>(), phone.inserted)
    }

    @Test
    fun `a microphone that won't start shows No sound and makes no provider call`() = phone { phone ->
        phone.dictation.press()
        runCurrent()
        phone.audio.close(IllegalStateException("no microphone"))
        runCurrent()
        assertEquals(NO_SOUND, phone.bubble.look)

        phone.dictation.release()
        runCurrent()
        assertEquals(NO_SOUND, phone.bubble.look)
        assertEquals(0, phone.http.calls.size)
    }

    @Test
    fun `a press right after a failure starts a new Dictation that the old message can't end`() = phone { phone ->
        phone.http.deepgram = { throw IOException("offline") }
        holdAndSpeak(phone)
        phone.http.deepgram = { HttpAnswer(200, transcript("um the build is failing")) }

        holdAndSpeakFor(phone, 5_000)

        assertEquals(listOf("The build is failing. "), phone.inserted)
        assertEquals(listOf(NO_CONNECTION, STARTING, LISTENING, THINKING, READY), phone.looks.takeLast(5))
    }

    private fun TestScope.holdAndSpeakFor(phone: Phone, ms: Long) {
        phone.dictation.press()
        runCurrent()
        phone.audio.trySend(shortArrayOf(300))
        advanceTimeBy(ms)
        phone.dictation.release()
        phone.audio.trySend(ShortArray(LAST_WORD))
        runCurrent()
    }

    @Test
    fun `a press while thinking is ignored`() = phone { phone ->
        phone.http.groq = { delay(1_000); HttpAnswer(200, cleaned("The build is failing.")) }
        holdAndSpeak(phone)

        phone.dictation.press()
        phone.dictation.release()
        advanceTimeBy(1_001)

        assertEquals(1, phone.micOpened)
        assertEquals(listOf("The build is failing. "), phone.inserted)
    }

    @Test
    fun `the bubble shows only while the keyboard is open in a text field`() = phone { phone ->
        fun visible(inputType: Int, keyboardOpen: Boolean = true): Boolean {
            phone.dictation.onField(inputType, keyboardOpen)
            return phone.bubble.visible
        }

        assertTrue(visible(TEXT))
        assertFalse(visible(TEXT, keyboardOpen = false))
        assertTrue(visible(TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE))
        assertFalse(visible(InputType.TYPE_NULL))
        assertFalse(visible(InputType.TYPE_CLASS_NUMBER))
        assertFalse(visible(InputType.TYPE_CLASS_PHONE))
    }

    @Test
    fun `the bubble never shows on a password field`() = phone { phone ->
        for (password in listOf(
            TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
        )) {
            phone.dictation.onField(TEXT, keyboardOpen = true)
            phone.dictation.onField(password, keyboardOpen = true)
            assertFalse(phone.bubble.visible)
        }
    }

    @Test
    fun `the bubble stays until an active Dictation ends, then goes with the keyboard`() = phone { phone ->
        phone.http.groq = { delay(1_000); HttpAnswer(200, cleaned("The build is failing.")) }
        phone.dictation.press()
        phone.dictation.onField(TEXT, keyboardOpen = false)
        assertTrue(phone.bubble.visible)

        phone.audio.trySend(shortArrayOf(300))
        runCurrent()
        assertTrue(phone.bubble.visible)

        advanceTimeBy(300)
        phone.dictation.release()
        phone.audio.trySend(ShortArray(LAST_WORD))
        runCurrent()
        assertEquals(Bubble(true, THINKING), phone.bubble)

        advanceTimeBy(1_001)
        assertEquals(Bubble(true, COPIED_FIELD_CHANGED), phone.bubble)

        advanceTimeBy(2_001)
        assertFalse(phone.bubble.visible)
    }

    @Test
    fun `a failure still shows when the keyboard has closed, then the bubble goes`() = phone { phone ->
        phone.http.deepgram = { delay(1_000); throw IOException("offline") }
        holdAndSpeak(phone)
        phone.dictation.onField(InputType.TYPE_NULL, keyboardOpen = false)
        advanceTimeBy(2_001) // two attempts (initial + 1 retry)
        assertEquals(Bubble(true, NO_CONNECTION), phone.bubble)

        phone.dictation.onField(TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, keyboardOpen = true)
        assertFalse(phone.bubble.visible)

        advanceTimeBy(5_001)
        assertEquals(Bubble(false, READY), phone.bubble)
    }

    @Test
    fun `nothing is inserted if the cursor has moved to a password field`() = phone { phone ->
        phone.http.groq = { delay(1_000); HttpAnswer(200, cleaned("The build is failing.")) }
        holdAndSpeak(phone)
        phone.dictation.onField(TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, keyboardOpen = true, field = "password")
        advanceTimeBy(1_001)

        assertEquals(Bubble(false, COPIED_FIELD_CHANGED), phone.bubble)
        assertEquals(emptyList<String>(), phone.inserted)
        assertEquals(listOf("The build is failing. "), phone.copied)
    }

    @Test
    fun `letting go before 300 ms locks Hands-free and the next tap finishes`() = phone { phone ->
        phone.dictation.press()
        advanceTimeBy(299)
        phone.dictation.release()
        advanceTimeBy(151) // 450 ms after press: first audio arrives while already released
        phone.audio.trySend(shortArrayOf(300))
        runCurrent()

        assertEquals(LISTENING, phone.bubble.look)
        assertTrue(phone.micOpen)
        assertEquals(0, phone.http.calls.size)

        advanceTimeBy(5_000)
        phone.dictation.press()
        phone.dictation.release()
        phone.audio.trySend(ShortArray(LAST_WORD))
        runCurrent()

        assertEquals(listOf("The build is failing. "), phone.inserted)
        assertEquals(listOf(READY, STARTING, LISTENING, THINKING, READY), phone.looks)
        assertFalse(phone.micOpen)
    }

    @Test
    fun `letting go at 300 ms while still starting discards without locking Hands-free`() = phone { phone ->
        phone.dictation.press()
        advanceTimeBy(300)
        phone.dictation.release()
        phone.audio.trySend(shortArrayOf(300))
        advanceTimeBy(1_000)

        assertEquals(Bubble(true, READY), phone.bubble)
        assertFalse(phone.micOpen)
        assertEquals(0, phone.http.calls.size)
    }

    @Test
    fun `tapping again while Hands-free is still starting discards cleanly`() = phone { phone ->
        phone.dictation.press()
        advanceTimeBy(100)
        phone.dictation.release()
        advanceTimeBy(100)
        phone.dictation.press()
        phone.dictation.release()
        advanceTimeBy(1_000)

        assertEquals(Bubble(true, READY), phone.bubble)
        assertFalse(phone.micOpen)
        assertEquals(0, phone.http.calls.size)
    }

    @Test
    fun `cancelling while holding discards the recording and releasing afterwards does nothing`() = phone { phone ->
        phone.dictation.press()
        advanceTimeBy(450)
        phone.audio.trySend(shortArrayOf(300))
        runCurrent()
        advanceTimeBy(1_000)

        phone.dictation.cancel()
        phone.dictation.release()
        advanceTimeBy(1_000)

        assertEquals(Bubble(true, READY), phone.bubble)
        assertFalse(phone.micOpen)
        assertEquals(0, phone.http.calls.size)
        assertEquals(emptyList<String>(), phone.inserted)
    }

    @Test
    fun `cancelling while in Hands-free discards the recording`() = phone { phone ->
        phone.dictation.press()
        advanceTimeBy(100)
        phone.dictation.release()
        advanceTimeBy(350)
        phone.audio.trySend(shortArrayOf(300))
        runCurrent()

        phone.dictation.cancel()
        advanceTimeBy(1_000)

        assertEquals(Bubble(true, READY), phone.bubble)
        assertFalse(phone.micOpen)
        assertEquals(0, phone.http.calls.size)
        assertEquals(emptyList<String>(), phone.inserted)
    }

    @Test
    fun `cancelling while thinking inserts nothing`() = phone { phone ->
        phone.http.groq = { delay(1_000); HttpAnswer(200, cleaned("The build is failing.")) }
        holdAndSpeak(phone)
        assertEquals(THINKING, phone.bubble.look)

        phone.dictation.cancel()
        advanceTimeBy(2_000)

        assertEquals(Bubble(true, READY), phone.bubble)
        assertEquals(emptyList<String>(), phone.inserted)
    }

    @Test
    fun `moving past the drag distance within 300 ms drags and discards the recording`() = phone { phone ->
        phone.dictation.press()
        advanceTimeBy(150)
        phone.audio.trySend(shortArrayOf(300))
        runCurrent()

        assertFalse(phone.dictation.move(24f)) // at the threshold, not past it
        assertEquals(LISTENING, phone.bubble.look)

        advanceTimeBy(149) // 299 ms since press
        assertTrue(phone.dictation.move(25f))
        runCurrent()
        assertEquals(Bubble(true, READY), phone.bubble)
        assertFalse(phone.micOpen)

        advanceTimeBy(500)
        assertTrue(phone.dictation.move(100f)) // stays dragging past 300 ms until release
        phone.dictation.release()
        advanceTimeBy(1_000)

        assertEquals(Bubble(true, READY), phone.bubble)
        assertEquals(0, phone.http.calls.size)
        assertEquals(emptyList<String>(), phone.inserted)
    }

    @Test
    fun `moving past the drag distance at or after 300 ms does not drag`() = phone { phone ->
        phone.dictation.press()
        advanceTimeBy(300)
        assertFalse(phone.dictation.move(100f))
        advanceTimeBy(150)
        phone.audio.trySend(shortArrayOf(300))
        runCurrent()
        assertFalse(phone.dictation.move(200f))
        assertEquals(LISTENING, phone.bubble.look)

        phone.dictation.release()
        phone.audio.trySend(ShortArray(LAST_WORD))
        runCurrent()

        assertEquals(listOf("The build is failing. "), phone.inserted)
    }

    @Test
    fun `recording stops and is processed 2 minutes after listening began, with a 10-second countdown`() = phone { phone ->
        phone.dictation.press()
        advanceTimeBy(100)
        phone.dictation.release() // Hands-free
        advanceTimeBy(350) // 450 ms after press: listening begins here
        phone.audio.trySend(shortArrayOf(300))
        runCurrent()

        advanceTimeBy(109_999)
        runCurrent()
        assertEquals(Bubble(true, LISTENING, countdown = null, handsFree = true), phone.bubble)

        advanceTimeBy(1) // 110 s after listening began
        runCurrent()
        assertEquals(Bubble(true, LISTENING, countdown = 10, handsFree = true), phone.bubble)

        for (second in 9 downTo 1) {
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(Bubble(true, LISTENING, countdown = second, handsFree = true), phone.bubble)
        }

        advanceTimeBy(999)
        runCurrent()
        assertEquals(LISTENING, phone.bubble.look)
        assertEquals(0, phone.http.calls.size)

        advanceTimeBy(1) // 120 s after listening began
        runCurrent()
        assertFalse(phone.micOpen)
        assertEquals(listOf("The build is failing. "), phone.inserted)
        assertEquals(Bubble(true, READY, countdown = null), phone.bubble)
    }

    @Test
    fun `a held Trigger also stops and processes at 2 minutes`() = phone { phone ->
        phone.dictation.press()
        advanceTimeBy(450)
        phone.audio.trySend(shortArrayOf(300))
        runCurrent()

        advanceTimeBy(120_000)
        runCurrent()
        assertFalse(phone.micOpen)
        assertEquals(listOf("The build is failing. "), phone.inserted)

        phone.dictation.release()
        runCurrent()
        assertEquals(2, phone.http.calls.size)
    }

    @Test
    fun `an interruption while listening processes what was said so far`() = phone { phone ->
        phone.dictation.press()
        advanceTimeBy(450)
        phone.audio.trySend(shortArrayOf(300))
        runCurrent()

        phone.dictation.interrupt()
        runCurrent()

        assertFalse(phone.micOpen)
        assertEquals(listOf("The build is failing. "), phone.inserted)
        assertEquals(listOf(READY, STARTING, LISTENING, THINKING, READY), phone.looks)

        phone.dictation.release()
        runCurrent()
        assertEquals(2, phone.http.calls.size)
    }

    @Test
    fun `an interruption before listening begins discards cleanly`() = phone { phone ->
        phone.dictation.press()
        advanceTimeBy(200)

        phone.dictation.interrupt()
        runCurrent()

        assertEquals(Bubble(true, READY), phone.bubble)
        assertFalse(phone.micOpen)
        assertEquals(0, phone.http.calls.size)
    }

    @Test
    fun `an interruption while thinking does not cancel processing`() = phone { phone ->
        phone.http.groq = { delay(1_000); HttpAnswer(200, cleaned("The build is failing.")) }
        holdAndSpeak(phone)

        phone.dictation.interrupt()
        advanceTimeBy(1_001)

        assertEquals(listOf("The build is failing. "), phone.inserted)
    }

    @Test
    fun `the target is the field that had the cursor when recording ended`() = phone { phone ->
        phone.dictation.onField(TEXT, keyboardOpen = true, field = "chat-a")
        phone.dictation.press()
        advanceTimeBy(100)
        phone.dictation.release() // Hands-free
        advanceTimeBy(350)
        phone.audio.trySend(shortArrayOf(300))
        runCurrent()

        phone.dictation.onField(TEXT, keyboardOpen = true, field = "chat-b")
        phone.dictation.press()
        phone.dictation.release()
        phone.audio.trySend(ShortArray(LAST_WORD))
        runCurrent()

        assertEquals(listOf("The build is failing. "), phone.inserted)
        assertEquals(emptyList<String>(), phone.copied)
        assertEquals(READY, phone.bubble.look)
    }

    @Test
    fun `moving to another field, closing the keyboard, or leaving all fields copies instead of inserting`() {
        val changes = mapOf<String, Phone.() -> Unit>(
            "another field" to { dictation.onField(TEXT, keyboardOpen = true, field = "chat-b") },
            "closed keyboard" to { dictation.onField(TEXT, keyboardOpen = false, field = "chat-a") },
            "no field" to { dictation.onField(InputType.TYPE_NULL, keyboardOpen = false, field = null) },
        )
        for ((name, changeField) in changes) phone { phone ->
            phone.dictation.onField(TEXT, keyboardOpen = true, field = "chat-a")
            phone.http.groq = { delay(1_000); HttpAnswer(200, cleaned("The build is failing.")) }
            holdAndSpeak(phone)
            phone.changeField()
            advanceTimeBy(1_001)

            assertEquals(name, emptyList<String>(), phone.inserted)
            assertEquals(name, listOf("The build is failing. "), phone.copied)
            assertEquals(name, Bubble(true, COPIED_FIELD_CHANGED), phone.bubble)

            advanceTimeBy(2_001)
            assertEquals(name, READY, phone.bubble.look)
        }
    }

    @Test
    fun `a field that restarts its input still counts as the same field`() = phone { phone ->
        phone.dictation.onField(TEXT, keyboardOpen = true, field = "chat-a")
        phone.http.groq = { delay(1_000); HttpAnswer(200, cleaned("The build is failing.")) }
        holdAndSpeak(phone)
        phone.dictation.onField(TEXT, keyboardOpen = true, field = "chat-a")
        advanceTimeBy(1_001)

        assertEquals(listOf("The build is failing. "), phone.inserted)
        assertEquals(emptyList<String>(), phone.copied)
        assertEquals(READY, phone.bubble.look)
    }

    @Test
    fun `letting go before 300 ms while already listening also locks Hands-free`() = phone { phone ->
        phone.dictation.press()
        advanceTimeBy(100)
        phone.audio.trySend(shortArrayOf(300))
        runCurrent()
        assertEquals(LISTENING, phone.bubble.look)

        advanceTimeBy(199) // 299 ms after press
        phone.dictation.release()
        runCurrent()

        assertEquals(LISTENING, phone.bubble.look)
        assertTrue(phone.micOpen)
        assertEquals(0, phone.http.calls.size)

        phone.dictation.press()
        phone.dictation.release()
        phone.audio.trySend(ShortArray(LAST_WORD))
        runCurrent()

        assertEquals(listOf("The build is failing. "), phone.inserted)
    }

    @Test
    fun `cancelling while starting discards before audio arrives`() = phone { phone ->
        phone.dictation.press()
        advanceTimeBy(150)

        phone.dictation.cancel()
        phone.audio.trySend(shortArrayOf(300))
        advanceTimeBy(1_000)

        assertEquals(Bubble(true, READY), phone.bubble)
        assertFalse(phone.micOpen)
        assertEquals(0, phone.http.calls.size)
    }

    @Test
    fun `if inserting fails, the text is copied and the bubble says so`() = phone { phone ->
        phone.fieldTakesText = false
        holdAndSpeak(phone)

        assertEquals(emptyList<String>(), phone.inserted)
        assertEquals(listOf("The build is failing. "), phone.copied)
        assertEquals(Bubble(true, COPIED), phone.bubble)

        advanceTimeBy(2_001)
        assertEquals(READY, phone.bubble.look)
    }

    @Test
    fun `Vocabulary terms are sent to Deepgram and updates apply from the next Dictation`() = phone { phone ->
        phone.vocabulary = listOf("Groq", "Siobhán O'Neill")
        holdAndSpeak(phone)

        assertEquals(
            "https://api.deepgram.com/v1/listen?model=nova-3&smart_format=true&language=en&keyterm=Groq&keyterm=Siobh%C3%A1n%20O%27Neill",
            phone.http.calls[0].url,
        )

        phone.vocabulary = listOf("Priya")
        holdAndSpeak(phone)

        assertEquals(
            "https://api.deepgram.com/v1/listen?model=nova-3&smart_format=true&language=en&keyterm=Priya",
            phone.http.calls[2].url,
        )
    }

    @Test
    fun `retry from the bubble inserts if the original field still has the cursor`() = phone { phone ->
        phone.dictation.onField(TEXT, keyboardOpen = true, field = "chat-a")
        phone.http.deepgram = { throw IOException("offline") }
        holdAndSpeak(phone)

        assertEquals(NO_CONNECTION, phone.bubble.look)
        assertTrue(phone.recovery.canRetry)
        assertFalse(phone.recovery.canCopy)

        phone.http.deepgram = { HttpAnswer(200, transcript("um the build is failing")) }
        phone.dictation.retry(copyOnly = false)
        runCurrent()

        assertEquals(listOf("The build is failing. "), phone.inserted)
        assertEquals(emptyList<String>(), phone.copied)
        assertEquals(READY, phone.bubble.look)
        assertFalse(phone.recovery.canRetry)
        assertTrue(phone.recovery.canCopy)
    }

    @Test
    fun `retry from the bubble copies if the original field no longer has the cursor`() = phone { phone ->
        phone.dictation.onField(TEXT, keyboardOpen = true, field = "chat-a")
        phone.http.deepgram = { throw IOException("offline") }
        holdAndSpeak(phone)

        phone.dictation.onField(TEXT, keyboardOpen = true, field = "chat-b")
        phone.http.deepgram = { HttpAnswer(200, transcript("um the build is failing")) }
        phone.dictation.retry(copyOnly = false)
        runCurrent()

        assertEquals(emptyList<String>(), phone.inserted)
        assertEquals(listOf("The build is failing. "), phone.copied)
        assertEquals(COPIED_FIELD_CHANGED, phone.bubble.look)
        assertFalse(phone.recovery.canRetry)
        assertTrue(phone.recovery.canCopy)
    }

    @Test
    fun `retry from Home always copies even if the original field still has the cursor`() = phone { phone ->
        phone.dictation.onField(TEXT, keyboardOpen = true, field = "chat-a")
        phone.http.deepgram = { throw IOException("offline") }
        holdAndSpeak(phone)

        phone.http.deepgram = { HttpAnswer(200, transcript("um the build is failing")) }
        var callbackResult: Look? = null
        phone.dictation.retry(copyOnly = true) { callbackResult = it }
        runCurrent()

        assertEquals(emptyList<String>(), phone.inserted)
        assertEquals(listOf("The build is failing. "), phone.copied)
        assertEquals(COPIED, callbackResult)
        assertFalse(phone.recovery.canRetry)
        assertTrue(phone.recovery.canCopy)
    }

    @Test
    fun `copyLast copies the last text and is only available once text has been produced`() = phone { phone ->
        assertFalse(phone.recovery.canCopy)
        assertFalse(phone.dictation.copyLast())
        assertEquals(emptyList<String>(), phone.copied)

        holdAndSpeak(phone)
        assertTrue(phone.recovery.canCopy)
        assertTrue(phone.dictation.copyLast())
        assertEquals(listOf("The build is failing. "), phone.copied)
    }

    @Test
    fun `a drag or cancel does not lose failed audio or last text, but the next processed Dictation clears them`() = phone { phone ->
        // Produce last text
        holdAndSpeak(phone)
        assertTrue(phone.recovery.canCopy)
        assertFalse(phone.recovery.canRetry)

        // Drag and cancel while listening do not lose lastText
        phone.dictation.press()
        advanceTimeBy(100)
        assertTrue(phone.dictation.move(50f))
        phone.dictation.release()
        runCurrent()
        assertTrue(phone.recovery.canCopy)

        phone.dictation.press()
        advanceTimeBy(450)
        phone.audio.trySend(shortArrayOf(300))
        runCurrent()
        phone.dictation.cancel()
        phone.dictation.release()
        runCurrent()
        assertTrue(phone.recovery.canCopy)

        // Processing a new Dictation that fails clears lastText and stores failedAudio
        phone.http.deepgram = { throw IOException("offline") }
        holdAndSpeak(phone)
        assertTrue(phone.recovery.canRetry)
        assertFalse(phone.recovery.canCopy)

        // Drag and cancel while listening or thinking do not lose failedAudio
        phone.dictation.press()
        advanceTimeBy(100)
        assertTrue(phone.dictation.move(50f))
        phone.dictation.release()
        runCurrent()
        assertTrue(phone.recovery.canRetry)

        phone.http.deepgram = { delay(1_000); HttpAnswer(200, transcript("cancelled")) }
        holdAndSpeak(phone)
        phone.dictation.cancel()
        runCurrent()
        assertTrue(phone.recovery.canRetry)

        // Retry still recovers the earlier failed audio
        phone.http.deepgram = { HttpAnswer(200, transcript("recovered")) }
        phone.http.groq = { HttpAnswer(200, cleaned("Recovered.")) }
        phone.dictation.retry(copyOnly = false)
        runCurrent()
        assertEquals(listOf("The build is failing. ", "Recovered. "), phone.inserted)
        assertFalse(phone.recovery.canRetry)
        assertTrue(phone.recovery.canCopy)

        // Processing a muted Dictation clears lastText
        holdWithPeak(phone, 0)
        assertFalse(phone.recovery.canCopy)
        assertFalse(phone.recovery.canRetry)
    }

    @Test
    fun `cancelling a Home retry invokes the callback with null so Home clears Retrying`() = phone { phone ->
        phone.http.deepgram = { throw IOException("offline") }
        holdAndSpeak(phone)
        assertTrue(phone.recovery.canRetry)

        phone.http.deepgram = { delay(1_000); HttpAnswer(200, transcript("recovered")) }
        var callbackCalled = false
        var callbackResult: Look? = COPIED
        phone.dictation.retry(copyOnly = true) {
            callbackCalled = true
            callbackResult = it
        }
        runCurrent()
        phone.dictation.cancel()
        runCurrent()

        assertTrue(callbackCalled)
        assertEquals(null, callbackResult)
        assertTrue(phone.recovery.canRetry)
    }

    @Test
    fun `microphone and insertion issues are recorded in ProblemLog`() = phone { phone ->
        holdWithPeak(phone, 0)
        phone.fieldTakesText = false
        holdAndSpeak(phone)

        val report = phone.problems.formatReport("0.1", "15 (API 35)", "Pixel 8")
        assertTrue(report.contains("microphone | no-sound"))
        assertTrue(report.contains("insertion | unexpected-error"))
    }

    @Test
    fun `Bubble marks Hands-free distinctly from hold-to-talk, including during countdown`() = phone { phone ->
        // Hold-to-talk is not hands-free
        phone.dictation.press()
        advanceTimeBy(450)
        phone.audio.trySend(shortArrayOf(300))
        runCurrent()
        assertEquals(LISTENING, phone.bubble.look)
        assertFalse(phone.bubble.handsFree)
        phone.dictation.cancel()
        phone.dictation.release()
        runCurrent()

        // Short tap locks Hands-free even if released after audio starts
        phone.dictation.press()
        advanceTimeBy(100)
        phone.audio.trySend(shortArrayOf(300))
        runCurrent()
        assertFalse(phone.bubble.handsFree)
        phone.dictation.release()
        runCurrent()
        assertEquals(LISTENING, phone.bubble.look)
        assertTrue(phone.bubble.handsFree)

        // Still marked Hands-free during the 10-second countdown
        advanceTimeBy(110_000)
        runCurrent()
        assertEquals(10, phone.bubble.countdown)
        assertTrue(phone.bubble.handsFree)

        // Second tap ends Hands-free and clears the flag in THINKING
        phone.dictation.press()
        runCurrent()
        assertEquals(THINKING, phone.bubble.look)
        assertFalse(phone.bubble.handsFree)
    }

    @Test
    fun `microphone level ignores room noise, rises with speech and resets to zero when listening ends`() = phone { phone ->
        fun send(amplitude: Int) = phone.audio.trySend(ShortArray(320) { (if (it % 2 == 0) amplitude else -amplitude).toShort() })
        phone.dictation.press()
        advanceTimeBy(450)
        send(0) // a microphone can start with empty audio, which must not count as the room's noise
        repeat(100) { send(if (it % 3 == 0) 300 else 200) } // a noisy room, peaking as loud as quiet speech
        runCurrent()
        assertTrue("noise moved the bars: ${phone.levels.max()}", phone.levels.all { it == 0f })

        send(1_000)
        send(12_000)
        runCurrent()
        val (quiet, loud) = phone.levels.takeLast(2)
        assertTrue("expected quiet > 0, was $quiet", quiet > 0f && quiet < loud)
        assertTrue("expected loud <= 1, was $loud", loud in 0.5f..1f)

        send(200)
        runCurrent()
        assertEquals(0f, phone.levels.last(), 0.001f)

        repeat(200) { send(1_000) } // a fan starts: the bars settle again
        runCurrent()
        assertEquals(0f, phone.levels.last(), 0.001f)

        send(12_000)
        phone.dictation.cancel()
        phone.dictation.release()
        runCurrent()
        assertEquals(0f, phone.levels.last(), 0.001f)
    }

    @Test
    fun `tap starts Hands-free and a second tap finishes and inserts, for TalkBack`() = phone { phone ->
        phone.dictation.tap()
        advanceTimeBy(450)
        phone.audio.trySend(shortArrayOf(300))
        runCurrent()
        assertEquals(LISTENING, phone.bubble.look)
        assertTrue(phone.bubble.handsFree)

        // Second tap finishes and inserts
        phone.dictation.tap()
        phone.audio.trySend(ShortArray(LAST_WORD))
        runCurrent()
        assertEquals(listOf("The build is failing. "), phone.inserted)
        assertEquals(READY, phone.bubble.look)

        // Tap while starting discards cleanly
        phone.dictation.tap()
        runCurrent()
        assertEquals(STARTING, phone.bubble.look)
        phone.dictation.tap()
        runCurrent()
        assertEquals(READY, phone.bubble.look)
        assertFalse(phone.micOpen)
    }
}
