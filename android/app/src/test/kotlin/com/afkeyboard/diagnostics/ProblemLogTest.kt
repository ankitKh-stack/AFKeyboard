package com.afkeyboard.diagnostics

import com.afkeyboard.FakeHttp
import com.afkeyboard.pipeline.ApiKeyChecker
import com.afkeyboard.pipeline.DictationPipeline
import com.afkeyboard.pipeline.HttpAnswer
import com.afkeyboard.settings.ApiKeys
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.Instant

class ProblemLogTest {
    @Test
    fun `report includes app version, Android version, phone model, and recent errors`() {
        var now = Instant.parse("2026-12-21T07:30:00Z")
        val log = ProblemLog(maxEntries = 10, clock = { now })

        log.record(ProblemStep.SPEECH_TO_TEXT, ProblemKind.BAD_API_KEY, httpStatus = 401)
        now = now.plusSeconds(15)
        log.record(ProblemStep.CLEANUP, ProblemKind.TIMEOUT)

        val report = log.formatReport(
            appVersion = "0.1",
            androidVersion = "15 (API 35)",
            deviceModel = "samsung SM-A546U",
        )

        assertTrue(report.contains("AFKeyboard 0.1"))
        assertTrue(report.contains("Android: 15 (API 35)"))
        assertTrue(report.contains("Device: samsung SM-A546U"))
        assertTrue(report.contains("2026-12-21T07:30:00Z | speech-to-text | bad-api-key | HTTP 401"))
        assertTrue(report.contains("2026-12-21T07:30:15Z | cleanup | timeout"))
    }

    @Test
    fun `report says none when no errors have been recorded`() {
        val log = ProblemLog()

        val report = log.formatReport("0.1", "15 (API 35)", "Pixel 8")

        assertTrue(report.contains("AFKeyboard 0.1"))
        assertTrue(report.contains("Android: 15 (API 35)"))
        assertTrue(report.contains("Device: Pixel 8"))
        assertTrue(report.contains("Recent errors: none"))
    }

    @Test
    fun `keeps only the most recent errors in memory`() {
        var now = Instant.parse("2026-12-21T07:00:00Z")
        val log = ProblemLog(maxEntries = 3, clock = { now })

        for (i in 1..5) {
            now = now.plusSeconds(60)
            log.record(ProblemStep.SPEECH_TO_TEXT, ProblemKind.SERVICE_ERROR, httpStatus = 500 + i)
        }

        val report = log.formatReport("0.1", "15 (API 35)", "Pixel 8")

        assertFalse(report.contains("HTTP 501"))
        assertFalse(report.contains("HTTP 502"))
        assertTrue(report.contains("HTTP 503"))
        assertTrue(report.contains("HTTP 504"))
        assertTrue(report.contains("HTTP 505"))
    }

    @Test
    fun `pipeline and key check failures never leak speech, text, Vocabulary, keys, or provider responses`() = runTest {
        val transcript = "my private medical note about acme"
        val vocabTerm = "SiobhanSecretTerm"
        val dgKey = "dg_live_secret_987654"
        val groqKey = "gsk_live_secret_123456"
        val dgBodyLeak = "rejected $dgKey for $vocabTerm"
        val groqBodyLeak = "upstream failed for $groqKey while cleaning $transcript"
        val badJsonLeak = "not-json $transcript $vocabTerm"

        var now = Instant.parse("2026-12-21T07:00:00Z")
        val log = ProblemLog(maxEntries = 20, clock = { now })
        val keys = ApiKeys(dgKey, groqKey)
        val wav = byteArrayOf(1, 2, 3, 4)

        // 1. Speech-to-text 401 whose response body contains the Deepgram key and Vocabulary term
        val stt401Http = FakeHttp().apply { deepgram = { HttpAnswer(401, dgBodyLeak) } }
        DictationPipeline(stt401Http, { keys }, { listOf(vocabTerm) }, log).run(wav)

        // 2. Cleanup 503 whose response body echoes the Raw Transcript and Groq key
        now = now.plusSeconds(10)
        val okTranscript = JSONObject()
            .put("results", JSONObject().put("channels", listOf(mapOf("alternatives" to listOf(mapOf("transcript" to transcript))))))
            .toString()
        val cleanup503Http = FakeHttp().apply {
            deepgram = { HttpAnswer(200, okTranscript) }
            groq = { HttpAnswer(503, groqBodyLeak) }
        }
        DictationPipeline(cleanup503Http, { keys }, { listOf(vocabTerm) }, log).run(wav)

        // 3. Speech-to-text malformed JSON containing transcript and vocab
        now = now.plusSeconds(10)
        val badJsonHttp = FakeHttp().apply { deepgram = { HttpAnswer(200, badJsonLeak) } }
        DictationPipeline(badJsonHttp, { keys }, { listOf(vocabTerm) }, log).run(wav)

        // 4. Key check: Deepgram 401 with body leak, Groq connection drop with key in message
        now = now.plusSeconds(10)
        val keyCheckHttp = FakeHttp().apply {
            deepgram = { HttpAnswer(401, dgBodyLeak) }
            groq = { throw IOException("failed sending $groqKey") }
        }
        ApiKeyChecker(keyCheckHttp, log).check(keys)

        val report = log.formatReport("0.1", "15 (API 35)", "samsung SM-A546U")

        assertTrue(report.contains("speech-to-text | bad-api-key | HTTP 401"))
        assertTrue(report.contains("cleanup | service-error | HTTP 503"))
        assertTrue(report.contains("speech-to-text | invalid-response"))
        assertTrue(report.contains("key-check-deepgram | bad-api-key | HTTP 401"))
        assertTrue(report.contains("key-check-groq | no-connection"))

        for (secret in listOf(transcript, vocabTerm, dgKey, groqKey, dgBodyLeak, groqBodyLeak, badJsonLeak)) {
            assertFalse("Report must not contain secret: $secret", report.contains(secret, ignoreCase = true))
        }
    }
}
