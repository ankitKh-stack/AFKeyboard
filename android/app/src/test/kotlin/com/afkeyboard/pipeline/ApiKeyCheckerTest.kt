package com.afkeyboard.pipeline

import com.afkeyboard.FakeHttp
import com.afkeyboard.pipeline.KeyCheckStatus.ACCEPTED
import com.afkeyboard.pipeline.KeyCheckStatus.REJECTED
import com.afkeyboard.pipeline.KeyCheckStatus.UNREACHABLE
import com.afkeyboard.settings.ApiKeys
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class) // currentTime
class ApiKeyCheckerTest {
    private val http = FakeHttp()
    private val checker = ApiKeyChecker(http)

    @Test
    fun `accepted when both providers return 200, using zero-credit endpoints`() = runTest {
        assertEquals(ApiKeyCheckResult(ACCEPTED, ACCEPTED), checker.check(ApiKeys("dg-good", "gsk-good")))

        assertEquals(
            setOf(
                Triple("https://api.deepgram.com/v1/projects", "Token dg-good", null),
                Triple("https://api.groq.com/openai/v1/models", "Bearer gsk-good", null),
            ),
            http.calls.map { Triple(it.url, it.authorization, it.body) }.toSet(),
        )
        assertEquals(2, http.calls.size)
    }

    @Test
    fun `a 401 or 403 is rejected, and the other key is still checked`() = runTest {
        for (status in listOf(401, 403)) {
            http.deepgram = { HttpAnswer(200, "") }
            http.groq = { HttpAnswer(status, "") }
            assertEquals(ApiKeyCheckResult(ACCEPTED, REJECTED), checker.check(ApiKeys("dg-good", "gsk-bad")))

            http.deepgram = { HttpAnswer(status, "") }
            http.groq = { HttpAnswer(200, "") }
            assertEquals(ApiKeyCheckResult(REJECTED, ACCEPTED), checker.check(ApiKeys("dg-bad", "gsk-good")))
        }
    }

    @Test
    fun `unreachable when the connection fails or the server errors`() = runTest {
        http.deepgram = { throw IOException("offline") }
        http.groq = { HttpAnswer(503, "") }

        assertEquals(ApiKeyCheckResult(UNREACHABLE, UNREACHABLE), checker.check(ApiKeys("dg-key", "gsk-key")))
    }

    @Test
    fun `unreachable when a provider doesn't answer within 5 s`() = runTest {
        http.deepgram = { awaitCancellation() }

        assertEquals(ApiKeyCheckResult(UNREACHABLE, ACCEPTED), checker.check(ApiKeys("dg-key", "gsk-good")))
        assertEquals(5_000, currentTime)
    }

    @Test
    fun `a blank or malformed key is rejected without a request`() = runTest {
        for (bad in listOf("", "   ", "bad\r\nkey", "bad key", "gsk-é"))
            assertEquals(ApiKeyCheckResult(REJECTED, REJECTED), checker.check(ApiKeys(bad, bad)))

        assertEquals(0, http.calls.size)
    }
}
