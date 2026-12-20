package com.afkeyboard.pipeline

import com.afkeyboard.settings.ApiKeys
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.io.IOException

enum class KeyCheckStatus { ACCEPTED, REJECTED, UNREACHABLE }

data class ApiKeyCheckResult(val deepgram: KeyCheckStatus, val groq: KeyCheckStatus) {
    val accepted get() = deepgram == KeyCheckStatus.ACCEPTED && groq == KeyCheckStatus.ACCEPTED
}

/** Checks Deepgram and Groq API keys without spending credit. */
class ApiKeyChecker(private val http: Http) {
    suspend fun check(keys: ApiKeys): ApiKeyCheckResult = coroutineScope {
        val deepgram = async { checkProvider("https://api.deepgram.com/v1/projects", "Token", keys.deepgram) }
        val groq = async { checkProvider("https://api.groq.com/openai/v1/models", "Bearer", keys.groq) }
        ApiKeyCheckResult(deepgram.await(), groq.await())
    }

    private suspend fun checkProvider(url: String, scheme: String, key: String): KeyCheckStatus {
        val trimmed = key.trim()
        if (trimmed.isEmpty() || trimmed.any { it !in '!'..'~' }) return KeyCheckStatus.REJECTED
        return try {
            when (http.sendInTime(HttpRequest(url, "$scheme $trimmed")).status) {
                in 200..299 -> KeyCheckStatus.ACCEPTED
                401, 403 -> KeyCheckStatus.REJECTED
                else -> KeyCheckStatus.UNREACHABLE
            }
        } catch (_: IOException) {
            KeyCheckStatus.UNREACHABLE
        }
    }
}
