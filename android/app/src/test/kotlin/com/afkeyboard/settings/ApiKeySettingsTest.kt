package com.afkeyboard.settings

import com.afkeyboard.FakeHttp
import com.afkeyboard.pipeline.ApiKeyCheckResult
import com.afkeyboard.pipeline.ApiKeyChecker
import com.afkeyboard.pipeline.HttpAnswer
import com.afkeyboard.pipeline.KeyCheckStatus.ACCEPTED
import com.afkeyboard.pipeline.KeyCheckStatus.REJECTED
import com.afkeyboard.pipeline.KeyCheckStatus.UNREACHABLE
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import javax.crypto.KeyGenerator

class ApiKeySettingsTest {
    @get:Rule val folder = TemporaryFolder()
    private val keystoreKey = KeyGenerator.getInstance("AES").generateKey()
    private val store by lazy { ApiKeyStore(folder.root) { keystoreKey } }
    private val http = FakeHttp()
    private val settings by lazy { ApiKeySettings(store, ApiKeyChecker(http)) }
    private val old = ApiKeys("dg-old", "gsk-old")

    @Test
    fun `saves trimmed keys when both are accepted`() = runTest {
        assertEquals(ApiKeyCheckResult(ACCEPTED, ACCEPTED), settings.checkAndSave("  dg-good  ", "  gsk-good \n"))

        assertEquals(ApiKeys("dg-good", "gsk-good"), store.load())
    }

    @Test
    fun `a rejected key is not saved and the previously working keys are kept`() = runTest {
        store.save(old)
        http.groq = { HttpAnswer(401, "") }

        assertEquals(ApiKeyCheckResult(ACCEPTED, REJECTED), settings.checkAndSave("dg-new", "gsk-wrong"))

        assertEquals(old, store.load())
    }

    @Test
    fun `a key that couldn't be checked is not saved and can be retried`() = runTest {
        store.save(old)
        http.deepgram = { throw IOException("offline") }

        assertEquals(ApiKeyCheckResult(UNREACHABLE, ACCEPTED), settings.checkAndSave("dg-new", "gsk-new"))
        assertEquals(old, store.load())

        http.deepgram = { HttpAnswer(200, "") }
        settings.checkAndSave("dg-new", "gsk-new")
        assertEquals(ApiKeys("dg-new", "gsk-new"), store.load())
    }
}
