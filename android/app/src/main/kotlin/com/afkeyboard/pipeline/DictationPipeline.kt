package com.afkeyboard.pipeline

import com.afkeyboard.settings.ApiKeys
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** WAV in, Cleaned Text out. Only this package calls Deepgram and Groq. */
class DictationPipeline(private val http: Http, private val loadKeys: suspend () -> ApiKeys?) {
    /** Throws on any failure, including when nothing was said. */
    suspend fun run(wav: ByteArray): String {
        val keys = checkNotNull(loadKeys()) { "no API keys" }
        val raw = transcribe(wav, keys.deepgram)
        check(raw.isNotBlank()) { "nothing heard" }
        val cleaned = cleanUp(raw, keys.groq)
        check(cleaned.isNotEmpty()) { "nothing left after cleanup" }
        return cleaned
    }

    private suspend fun transcribe(wav: ByteArray, key: String): String = send(
        HttpRequest("https://api.deepgram.com/v1/listen?model=nova-3&smart_format=true&language=en", "Token $key", "audio/wav", wav)
    ).getJSONObject("results").getJSONArray("channels").getJSONObject(0)
        .getJSONArray("alternatives").getJSONObject(0).get("transcript") as String // getString turns a null into "null"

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
