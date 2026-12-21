@file:OptIn(ExperimentalCoroutinesApi::class)

package com.afkeyboard.dictation

import android.text.InputType
import com.afkeyboard.FakeHttp
import com.afkeyboard.dictation.Look.COPIED
import com.afkeyboard.dictation.Look.COPIED_FIELD_CHANGED
import com.afkeyboard.dictation.Look.FAILED
import com.afkeyboard.dictation.Look.LISTENING
import com.afkeyboard.dictation.Look.NOTHING_HEARD
import com.afkeyboard.dictation.Look.NO_SOUND
import com.afkeyboard.dictation.Look.READY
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
            DictationPipeline(http, { keys }, { vocabulary }),
            { text -> fieldTakesText.also { if (it) inserted += text } },
            { copied += it },
            { shown += it },
            now = { test.currentTime },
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

        assertEquals(listOf("The build is failing."), phone.inserted)
        assertEquals(listOf(READY, STARTING, LISTENING, THINKING, READY), phone.looks)
        assertFalse(phone.micOpen)
    }

    @Test
    fun `line breaks are inserted as spaces`() = phone { phone ->
        phone.http.groq = { HttpAnswer(200, cleaned("One.\nTwo.\r\n\r\nThree.")) }

        holdAndSpeak(phone)

        assertEquals(listOf("One. Two. Three."), phone.inserted)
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
    fun `any failure inserts nothing and shows as failed`() {
        val failures = mapOf<String, Phone.() -> Unit>(
            "no keys" to { keys = null },
            "no connection" to { http.deepgram = { throw IOException("offline") } },
            "wrong Deepgram key" to { http.deepgram = { HttpAnswer(401, "") } },
            "unreadable speech answer" to { http.deepgram = { HttpAnswer(200, "{}") } },
            "a null for the cleaned text" to { http.groq = { HttpAnswer(200, """{"choices":[{"message":{"content":null}}]}""") } },
            "cleanup failed" to { http.groq = { HttpAnswer(500, "") } },
            "unreadable cleanup answer" to { http.groq = { HttpAnswer(200, "not json") } },
        )
        for ((name, arrange) in failures) phone { phone ->
            phone.arrange()
            holdAndSpeak(phone)

            assertEquals(name, emptyList<String>(), phone.inserted)
            assertEquals(name, FAILED, phone.bubble.look)

            advanceTimeBy(2_001)
            assertEquals(name, READY, phone.bubble.look)
        }
    }

    @Test
    fun `a provider that doesn't answer within 5 s is a failure`() = phone { phone ->
        phone.http.deepgram = { awaitCancellation() }
        holdAndSpeak(phone)
        val released = currentTime

        while (phone.bubble.look == THINKING) delay(100)

        assertEquals(FAILED, phone.bubble.look)
        assertEquals(5_000.0, (currentTime - released).toDouble(), 100.0)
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

            assertEquals(listOf("The build is failing."), phone.inserted)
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

        assertEquals(listOf("The build is failing."), phone.inserted)
        assertEquals(listOf(FAILED, STARTING, LISTENING, THINKING, READY), phone.looks.takeLast(5))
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
        assertEquals(listOf("The build is failing."), phone.inserted)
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
        advanceTimeBy(1_001)
        assertEquals(Bubble(true, FAILED), phone.bubble)

        phone.dictation.onField(TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, keyboardOpen = true)
        assertFalse(phone.bubble.visible)

        advanceTimeBy(2_001)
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
        assertEquals(listOf("The build is failing."), phone.copied)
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

        assertEquals(listOf("The build is failing."), phone.inserted)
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

        assertEquals(listOf("The build is failing."), phone.inserted)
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
        assertEquals(Bubble(true, LISTENING, countdown = null), phone.bubble)

        advanceTimeBy(1) // 110 s after listening began
        runCurrent()
        assertEquals(Bubble(true, LISTENING, countdown = 10), phone.bubble)

        for (second in 9 downTo 1) {
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(Bubble(true, LISTENING, countdown = second), phone.bubble)
        }

        advanceTimeBy(999)
        runCurrent()
        assertEquals(LISTENING, phone.bubble.look)
        assertEquals(0, phone.http.calls.size)

        advanceTimeBy(1) // 120 s after listening began
        runCurrent()
        assertFalse(phone.micOpen)
        assertEquals(listOf("The build is failing."), phone.inserted)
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
        assertEquals(listOf("The build is failing."), phone.inserted)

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
        assertEquals(listOf("The build is failing."), phone.inserted)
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

        assertEquals(listOf("The build is failing."), phone.inserted)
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

        assertEquals(listOf("The build is failing."), phone.inserted)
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
            assertEquals(name, listOf("The build is failing."), phone.copied)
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

        assertEquals(listOf("The build is failing."), phone.inserted)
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

        assertEquals(listOf("The build is failing."), phone.inserted)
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
        assertEquals(listOf("The build is failing."), phone.copied)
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
}
