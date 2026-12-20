package com.afkeyboard

import com.afkeyboard.pipeline.Http
import com.afkeyboard.pipeline.HttpAnswer
import com.afkeyboard.pipeline.HttpRequest

/** Stands in for Deepgram and Groq. */
class FakeHttp : Http {
    val calls = mutableListOf<HttpRequest>()
    var deepgram: suspend () -> HttpAnswer = { HttpAnswer(200, "") }
    var groq: suspend () -> HttpAnswer = { HttpAnswer(200, "") }

    override suspend fun send(request: HttpRequest): HttpAnswer {
        calls += request
        return if (request.url.startsWith("https://api.deepgram.com/")) deepgram() else groq()
    }
}
