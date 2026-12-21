package com.afkeyboard.pipeline

import com.afkeyboard.diagnostics.ProblemKind
import com.afkeyboard.diagnostics.ProblemLog
import com.afkeyboard.diagnostics.ProblemStep
import com.afkeyboard.settings.ApiKeys
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.URLEncoder

enum class PipelineFailure {
    NO_CONNECTION,
    BAD_API_KEY,
    SERVICE_ERROR,
    NOTHING_HEARD,
}

/** With no [failure], a null [cleanedText] means only cleanup failed: [rawTranscript] is still good to insert. */
data class PipelineResult(
    val rawTranscript: String,
    val cleanedText: String?,
    val failure: PipelineFailure? = null,
)

/** WAV in, Cleaned Text or a failure out. Only this package calls Deepgram and Groq. */
class DictationPipeline(
    private val http: Http,
    private val loadKeys: suspend () -> ApiKeys?,
    private val loadVocabulary: suspend () -> List<String> = { emptyList() },
    private val problems: ProblemLog? = null,
) {
    /** Provider failures come back in the result; only cancellation throws. */
    suspend fun run(wav: ByteArray): PipelineResult {
        val keys = loadKeys() ?: run {
            problems?.record(ProblemStep.SPEECH_TO_TEXT, ProblemKind.BAD_API_KEY)
            return PipelineResult("", null, PipelineFailure.BAD_API_KEY)
        }
        val raw = try {
            transcribe(wav, keys.deepgram, loadVocabulary())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val (failure, kind, status) = classify(e)
            problems?.record(ProblemStep.SPEECH_TO_TEXT, kind, status)
            return PipelineResult("", null, failure)
        }
        if (raw.isBlank()) {
            problems?.record(ProblemStep.SPEECH_TO_TEXT, ProblemKind.NOTHING_HEARD)
            return PipelineResult(raw, null, PipelineFailure.NOTHING_HEARD)
        }
        return try {
            val cleaned = cleanUp(raw, keys.groq)
            if (cleaned.isEmpty()) {
                problems?.record(ProblemStep.CLEANUP, ProblemKind.NOTHING_HEARD)
                PipelineResult(raw, cleaned, PipelineFailure.NOTHING_HEARD)
            } else {
                PipelineResult(raw, cleaned)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val (_, kind, status) = classify(e)
            problems?.record(ProblemStep.CLEANUP, kind, status)
            PipelineResult(raw, null)
        }
    }

    private suspend fun transcribe(wav: ByteArray, key: String, terms: List<String>): String {
        val url = buildString {
            append("https://api.deepgram.com/v1/listen?model=nova-3&smart_format=true&language=en")
            for (term in terms) {
                append("&keyterm=")
                append(URLEncoder.encode(term, "UTF-8").replace("+", "%20"))
            }
        }
        return sendWithRetry(HttpRequest(url, "Token $key", "audio/wav", wav))
            .getJSONObject("results").getJSONArray("channels").getJSONObject(0)
            .getJSONArray("alternatives").getJSONObject(0).get("transcript") as String // getString turns a null into "null"
    }

    private suspend fun cleanUp(raw: String, key: String): String {
        val body = JSONObject()
            .put("model", "openai/gpt-oss-120b")
            .put("temperature", 0)
            .put("reasoning_effort", "low")
            .put(
                "messages",
                JSONArray()
                    .put(JSONObject().put("role", "system").put("content", cleanupPrompt))
                    .put(JSONObject().put("role", "user").put("content", "<transcript>$raw</transcript>")),
            )
        val answer = sendWithRetry(
            HttpRequest(
                "https://api.groq.com/openai/v1/chat/completions",
                "Bearer $key",
                "application/json; charset=utf-8",
                body.toString().encodeToByteArray(),
            ),
        )
        return (answer.getJSONArray("choices").getJSONObject(0).getJSONObject("message").get("content") as String).trim()
    }

    /** Retries once on a connection error, 5xx, or 429. A timeout isn't retried: the user has already waited 5 s. */
    private suspend fun sendWithRetry(request: HttpRequest): JSONObject = try {
        sendOnce(request)
    } catch (e: HttpStatusException) {
        if (e.status == 429 || e.status in 500..599) sendOnce(request) else throw e
    } catch (e: IOException) {
        if (e is SocketTimeoutException) throw e else sendOnce(request)
    }

    private suspend fun sendOnce(request: HttpRequest): JSONObject {
        val answer = http.sendInTime(request)
        if (answer.status !in 200..299) throw HttpStatusException(answer.status)
        return JSONObject(answer.body)
    }

    private class HttpStatusException(val status: Int) : IOException("HTTP $status")

    private data class ClassifiedFailure(
        val failure: PipelineFailure,
        val kind: ProblemKind,
        val httpStatus: Int? = null,
    )

    private companion object {
        val cleanupPrompt by lazy {
            DictationPipeline::class.java.getResourceAsStream("/cleanup-prompt.txt")!!.use { it.readBytes().decodeToString() }
        }

        fun classify(e: Exception): ClassifiedFailure = when (e) {
            is HttpStatusException -> if (e.status == 401) {
                ClassifiedFailure(PipelineFailure.BAD_API_KEY, ProblemKind.BAD_API_KEY, e.status)
            } else {
                ClassifiedFailure(PipelineFailure.SERVICE_ERROR, ProblemKind.SERVICE_ERROR, e.status)
            }
            is SocketTimeoutException -> ClassifiedFailure(PipelineFailure.NO_CONNECTION, ProblemKind.TIMEOUT)
            is IOException -> ClassifiedFailure(PipelineFailure.NO_CONNECTION, ProblemKind.NO_CONNECTION)
            is JSONException, is ClassCastException, is NullPointerException ->
                ClassifiedFailure(PipelineFailure.SERVICE_ERROR, ProblemKind.INVALID_RESPONSE)
            else -> ClassifiedFailure(PipelineFailure.SERVICE_ERROR, ProblemKind.SERVICE_ERROR)
        }
    }
}
