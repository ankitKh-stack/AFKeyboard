package com.afkeyboard.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private fun store() = SettingsStore(folder.root)

    @Test
    fun `missing settings file gives defaults`() {
        val settings = store().load()

        assertTrue(settings.vibrationEnabled)
        assertEquals(AppSettings.DEFAULT, settings)
    }

    @Test
    fun `saved settings load back from a new store`() {
        val saved = AppSettings(vibrationEnabled = false, setupCompleted = true)

        store().save(saved)

        assertEquals(saved, store().load())
        assertFalse(store().load().vibrationEnabled)
        assertTrue(store().load().setupCompleted)
    }

    @Test
    fun `older settings file without setupCompleted keeps vibration and defaults setupCompleted to false`() {
        File(folder.root, "settings.json").writeText("""{"vibrationEnabled": false}""")

        assertEquals(AppSettings(vibrationEnabled = false, setupCompleted = false), store().load())
    }

    @Test
    fun `corrupt settings file gives defaults`() {
        File(folder.root, "settings.json").writeText("{ not valid json")

        assertEquals(AppSettings.DEFAULT, store().load())
    }

    @Test
    fun `wrong type for vibration setting gives defaults`() {
        File(folder.root, "settings.json").writeText("""{"vibrationEnabled": "no"}""")

        assertEquals(AppSettings.DEFAULT, store().load())
    }

    @Test
    fun `unreadable settings path gives defaults`() {
        File(folder.root, "settings.json").mkdirs()

        assertEquals(AppSettings.DEFAULT, store().load())
    }
}
