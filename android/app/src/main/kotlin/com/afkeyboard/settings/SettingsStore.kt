package com.afkeyboard.settings

import android.content.Context
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

data class AppSettings(
    val vibrationEnabled: Boolean = true,
    val setupCompleted: Boolean = false,
) {
    companion object {
        val DEFAULT = AppSettings()
    }
}

/** User preferences stored as plain JSON. Unreadable or invalid files fall back to [AppSettings.DEFAULT]. */
class SettingsStore(private val directory: File) {
    constructor(context: Context) : this(context.filesDir)

    private val file = File(directory, "settings.json")

    fun load(): AppSettings {
        if (!file.exists()) return AppSettings.DEFAULT
        return try {
            val json = JSONObject(file.readText(Charsets.UTF_8))
            val vibration = json.opt("vibrationEnabled") as? Boolean ?: AppSettings.DEFAULT.vibrationEnabled
            val setupCompleted = json.opt("setupCompleted") as? Boolean ?: AppSettings.DEFAULT.setupCompleted
            AppSettings(vibrationEnabled = vibration, setupCompleted = setupCompleted)
        } catch (_: IOException) {
            AppSettings.DEFAULT
        } catch (_: JSONException) {
            AppSettings.DEFAULT
        } catch (_: SecurityException) {
            AppSettings.DEFAULT
        }
    }

    fun save(settings: AppSettings) {
        directory.mkdirs()
        val json = JSONObject()
            .put("vibrationEnabled", settings.vibrationEnabled)
            .put("setupCompleted", settings.setupCompleted)
        file.writeText(json.toString(2), Charsets.UTF_8)
    }
}
