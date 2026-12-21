package com.afkeyboard.settings

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VocabularyStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val file get() = File(folder.root, "vocabulary.txt")

    private fun store() = VocabularyStore(folder.root)

    @Test
    fun `starts empty when nothing is saved`() {
        val store = store()

        assertEquals(emptyList<String>(), store.load())
        assertEquals(emptyList<String>(), store.read())
    }

    @Test
    fun `saved terms load back from a new store`() {
        assertEquals(0, store().save("Groq\r\nSiobhán O'Neill"))

        assertEquals(listOf("Groq", "Siobhán O'Neill"), store().load())
    }

    @Test
    fun `every term can be removed`() {
        store().save("Groq\nPriya")

        assertEquals(0, store().save(""))

        assertEquals(emptyList<String>(), store().load())
    }

    @Test
    fun `blank lines and duplicates are dropped`() {
        store().save("Groq\r\n\r\n  Priya \n   \nGroq\ngroq\nPriya")

        assertEquals(listOf("Groq", "Priya"), store().load())
    }

    @Test
    fun `a list at the limit is saved and one character more is not`() {
        val store = store()
        val atLimit = (10 until 60).joinToString("\n") { "Priyank$it" } // 50 terms of 9 letters, plus 1 each = 500

        assertEquals(0, store.save(atLimit))
        assertEquals(1, store.save(atLimit + "a"))

        assertEquals("Priyank59", store.load().last())
    }

    @Test
    fun `accents and punctuation count for more because Deepgram splits them up`() {
        // 100 terms of 4 characters would be exactly 500 if each counted as 1; Deepgram rejects such a list of symbols.
        val symbols = (0 until 100).joinToString("\n") { "~${it / 10}^${it % 10}" }

        assertTrue(store().save(symbols) > 0)
    }

    @Test
    fun `a file that is not text gives an empty list without losing the file`() {
        val bytes = byteArrayOf(0x47, 0xC3.toByte(), 0x28, 0xFF.toByte())
        file.writeBytes(bytes)

        assertEquals(emptyList<String>(), store().load())
        assertNull(store().read()) // so the page can warn without losing the file
        assertArrayEquals(bytes, file.readBytes())
    }

    @Test
    fun `a file hand-edited past the limit gives Dictation an empty list but can still be read to fix`() {
        val overLong = "a".repeat(500)
        file.writeText(overLong)

        assertEquals(emptyList<String>(), store().load())
        assertEquals(listOf(overLong), store().read())
        assertEquals(overLong, file.readText())
    }

    @Test
    fun `a file that cannot be opened gives an empty list`() {
        file.mkdirs()

        assertEquals(emptyList<String>(), store().load())
        assertNull(store().read())
    }
}
