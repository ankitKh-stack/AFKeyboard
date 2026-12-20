package com.afkeyboard.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import javax.crypto.KeyGenerator

class ApiKeyStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val keystoreKey = newKey()
    private val keys = ApiKeys("dg-secret-123", "gsk_secret-456")

    private fun newKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun store() = ApiKeyStore(folder.root) { keystoreKey }

    @Test
    fun `an empty store has no keys`() = assertNull(store().load())

    @Test
    fun `saved keys load back from a new store without plain text on disk`() {
        store().save(keys)

        assertEquals(keys, store().load())
        for (file in folder.root.walk().filter(File::isFile)) {
            val onDisk = file.readBytes().toString(Charsets.ISO_8859_1)
            assertFalse("dg-secret-123" in onDisk)
            assertFalse("gsk_secret-456" in onDisk)
        }
    }

    @Test
    fun `saving again replaces the keys`() {
        store().save(ApiKeys("dg-old", "gsk-old"))
        store().save(keys)

        assertEquals(keys, store().load())
    }

    @Test
    fun `an unreadable file counts as no keys`() {
        store().save(keys)
        val file = folder.root.walk().single(File::isFile)
        for (content in listOf("", "x", "not an encrypted file, but long enough")) {
            file.writeText(content)
            assertNull(store().load())
        }
    }

    @Test
    fun `keys encrypted with another Keystore key count as no keys`() {
        store().save(keys)

        assertNull(ApiKeyStore(folder.root, ::newKey).load())
    }

    @Test
    fun `keys don't show when printed`() = assertFalse("secret" in keys.toString())
}
