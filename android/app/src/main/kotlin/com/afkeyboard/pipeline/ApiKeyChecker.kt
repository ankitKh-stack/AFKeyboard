package com.afkeyboard.pipeline

import com.afkeyboard.diagnostics.ProblemKind
import com.afkeyboard.diagnostics.ProblemLog
import com.afkeyboard.diagnostics.ProblemStep
import com.afkeyboard.settings.ApiKeys
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.io.IOException
import java.net.SocketTimeoutException

enum class KeyCheckStatus { ACCEPTED, REJECTED, UNREACHABLE }

data class ApiKeyCheckResult(val deepgram: KeyCheckStatus, val groq: KeyCheckStatus) {
    val accepted get() = deepgram == KeyCheckStatus.ACCEPTED && groq == KeyCheckStatus.ACCEPTED
}

/** Checks Deepgram and Groq API keys without spending credit. */
class ApiKeyChecker(
    private val http: Http,
    private val problems: ProblemLog? = null,
) {
    suspend fun check(keys: ApiKeys): ApiKeyCheckResult = coroutineScope {
        val deepgram = async {
            checkProvider(ProblemStep.KEY_CHECK_DEEPGRAM, "https://api.deepgram.com/v1/projects", "Token", keys.deepgram)
        }
        val groq = async {
            checkProvider(ProblemStep.KEY_CHECK_GROQ, "https://api.groq.com/openai/v1/models", "Bearer", keys.groq)
        }
        ApiKeyCheckResult(deepgram.await(), groq.await())
    }

    private suspend fun checkProvider(step: ProblemStep, url: String, scheme: String, key: String): KeyCheckStatus {
        val trimmed = key.trim()
        if (trimmed.isEmpty() || trimmed.any { it !in '!'..'~' }) {
            problems?.record(step, ProblemKind.BAD_API_KEY)
            return KeyCheckStatus.REJECTED
        }
        return try {
            val status = http.sendInTime(HttpRequest(url, "$scheme $trimmed")).status
            when (status) {
                in 200..299 -> KeyCheckStatus.ACCEPTED
                401, 403 -> {
                    problems?.record(step, ProblemKind.BAD_API_KEY, status)
                    KeyCheckStatus.REJECTED
                }
                else -> {
                    problems?.record(step, ProblemKind.SERVICE_ERROR, status)
                    KeyCheckStatus.UNREACHABLE
                }
            }
        } catch (_: SocketTimeoutException) {
            problems?.record(step, ProblemKind.TIMEOUT)
            KeyCheckStatus.UNREACHABLE
        } catch (_: IOException) {
            problems?.record(step, ProblemKind.NO_CONNECTION)
            KeyCheckStatus.UNREACHABLE
        }
    }
}
