package com.afkeyboard.pipeline

import com.afkeyboard.settings.ApiKeys
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

/** WAV in, Cleaned Text out. Only this package calls Deepgram and Groq. */
class DictationPipeline(
    private val http: Http,
    private val loadKeys: suspend () -> ApiKeys?,
    private val loadVocabulary: suspend () -> List<String> = { emptyList() },
) {
    /** Empty if nothing was said; throws on any failure. */
    suspend fun run(wav: ByteArray): String {
        val keys = checkNotNull(loadKeys()) { "no API keys" }
        val raw = transcribe(wav, keys.deepgram, loadVocabulary())
        return if (raw.isBlank()) "" else cleanUp(raw, keys.groq)
    }

    private suspend fun transcribe(wav: ByteArray, key: String, terms: List<String>): String {
        val url = buildString {
            append("https://api.deepgram.com/v1/listen?model=nova-3&smart_format=true&language=en")
            for (term in terms) {
                append("&keyterm=")
                append(URLEncoder.encode(term, "UTF-8").replace("+", "%20"))
            }
        }
        return send(HttpRequest(url, "Token $key", "audio/wav", wav))
            .getJSONObject("results").getJSONArray("channels").getJSONObject(0)
            .getJSONArray("alternatives").getJSONObject(0).get("transcript") as String // getString turns a null into "null"
    }

    private suspend fun cleanUp(raw: String, key: String): String {
        val body = JSONObject()
            .put("model", "openai/gpt-oss-120b")
            .put("temperature", 0)
            .put("reasoning_effort", "low")
            .put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", cleanupPrompt))
                .put(JSONObject().put("role", "user").put("content", "<transcript>$raw</transcript>")))
        val answer = send(
            HttpRequest(
                "https://api.groq.com/openai/v1/chat/completions", "Bearer $key",
                "application/json; charset=utf-8", body.toString().encodeToByteArray(),
            )
        )
        return (answer.getJSONArray("choices").getJSONObject(0).getJSONObject("message").get("content") as String).trim()
    }

    private suspend fun send(request: HttpRequest): JSONObject {
        val answer = http.sendInTime(request)
        if (answer.status !in 200..299) throw IOException("HTTP ${answer.status}")
        return JSONObject(answer.body)
    }

    private companion object {
        val cleanupPrompt by lazy {
            DictationPipeline::class.java.getResourceAsStream("/cleanup-prompt.txt")!!.use { it.readBytes().decodeToString() }
        }
    }
}
