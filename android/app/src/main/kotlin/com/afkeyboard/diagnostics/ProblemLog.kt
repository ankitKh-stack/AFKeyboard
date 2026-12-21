package com.afkeyboard.diagnostics

import android.os.Build
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

enum class ProblemStep(val label: String) {
    MICROPHONE("microphone"),
    SPEECH_TO_TEXT("speech-to-text"),
    CLEANUP("cleanup"),
    INSERTION("insertion"),
    COPY("copy"),
    KEY_CHECK_DEEPGRAM("key-check-deepgram"),
    KEY_CHECK_GROQ("key-check-groq"),
    SETTINGS_SAVE("settings-save"),
}

enum class ProblemKind(val label: String) {
    NO_CONNECTION("no-connection"),
    TIMEOUT("timeout"),
    BAD_API_KEY("bad-api-key"),
    SERVICE_ERROR("service-error"),
    INVALID_RESPONSE("invalid-response"),
    NOTHING_HEARD("nothing-heard"),
    NO_SOUND("no-sound"),
    MIC_FAILED("mic-failed"),
    CLIPBOARD_BLOCKED("clipboard-blocked"),
    STORAGE_ERROR("storage-error"),
    UNEXPECTED_ERROR("unexpected-error"),
}

/**
 * A safe, structured error entry with no free-form text, so speech, text, Vocabulary, keys,
 * and provider responses can never enter the copied problem report.
 */
data class ProblemEntry(
    val timestamp: Instant,
    val step: ProblemStep,
    val kind: ProblemKind,
    val httpStatus: Int? = null,
)

/**
 * In-memory ring of recent safe error records formatted for "Copy problem details".
 * Nothing is written to storage or sent automatically.
 */
class ProblemLog(
    maxEntries: Int = 20,
    private val clock: () -> Instant = { Instant.now() },
) {
    private val limit = maxEntries.coerceAtLeast(1)
    private val entries = ArrayDeque<ProblemEntry>()

    @Synchronized
    fun record(step: ProblemStep, kind: ProblemKind, httpStatus: Int? = null) {
        if (entries.size >= limit) entries.removeFirst()
        entries.addLast(ProblemEntry(clock(), step, kind, httpStatus))
    }

    @Synchronized
    private fun snapshot(): List<ProblemEntry> = entries.toList()

    fun formatReport(
        appVersion: String,
        androidVersion: String = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
        deviceModel: String = formatDeviceModel(Build.MANUFACTURER, Build.MODEL),
    ): String {
        val recent = snapshot()
        val sb = StringBuilder()
        sb.appendLine("AFKeyboard $appVersion")
        sb.appendLine("Android: $androidVersion")
        sb.appendLine("Device: $deviceModel")
        if (recent.isEmpty()) {
            sb.append("Recent errors: none")
            return sb.toString()
        }
        sb.appendLine("Recent errors:")
        for (entry in recent) {
            sb.append("- ")
                .append(TIMESTAMP_FORMAT.format(entry.timestamp))
                .append(" | ")
                .append(entry.step.label)
                .append(" | ")
                .append(entry.kind.label)
            if (entry.httpStatus != null) {
                sb.append(" | HTTP ").append(entry.httpStatus)
            }
            sb.appendLine()
        }
        return sb.toString().trimEnd()
    }

    companion object {
        private val TIMESTAMP_FORMAT: DateTimeFormatter =
            DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss'Z'").withZone(ZoneOffset.UTC)

        fun formatDeviceModel(manufacturer: String?, model: String?): String {
            val mfr = manufacturer?.trim().orEmpty()
            val mdl = model?.trim().orEmpty()
            if (mfr.isEmpty()) return mdl.ifEmpty { "Unknown" }
            if (mdl.isEmpty()) return mfr
            return if (mdl.startsWith(mfr, ignoreCase = true)) mdl else "$mfr $mdl"
        }
    }
}
