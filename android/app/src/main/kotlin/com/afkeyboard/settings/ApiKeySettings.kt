package com.afkeyboard.settings

import com.afkeyboard.pipeline.ApiKeyCheckResult
import com.afkeyboard.pipeline.ApiKeyChecker
import com.afkeyboard.pipeline.KeyCheckStatus.ACCEPTED
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Checks API keys before saving them, keeping previously working keys when a check fails. */
class ApiKeySettings(private val store: ApiKeyStore, private val checker: ApiKeyChecker) {
    suspend fun load(): ApiKeys? = withContext(Dispatchers.IO) { store.load() }

    suspend fun checkAndSave(deepgram: String, groq: String): ApiKeyCheckResult {
        val candidate = ApiKeys(deepgram.trim(), groq.trim())
        val result = checker.check(candidate)
        if (result == ApiKeyCheckResult(ACCEPTED, ACCEPTED)) withContext(Dispatchers.IO) { store.save(candidate) }
        return result
    }
}
