package com.afkeyboard.pipeline

import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/** The real network. Cancelling returns at once and drops the connection. */
object UrlConnectionHttp : Http {
    override suspend fun send(request: HttpRequest): HttpAnswer = suspendCancellableCoroutine { caller ->
        val connection = URL(request.url).openConnection() as HttpURLConnection
        caller.invokeOnCancellation { thread { connection.disconnect() } } // not on the main thread: it may touch the network
        thread { caller.resumeWith(runCatching { exchange(connection, request, caller) }) }
    }

    private fun exchange(connection: HttpURLConnection, request: HttpRequest, caller: CancellableContinuation<*>): HttpAnswer {
        connection.connectTimeout = CALL_TIMEOUT_MS
        connection.readTimeout = CALL_TIMEOUT_MS
        connection.instanceFollowRedirects = false // a redirect would be sent the API key
        connection.setRequestProperty("Authorization", request.authorization)
        request.contentType?.let { connection.setRequestProperty("Content-Type", it) }
        connection.doOutput = request.body != null
        connection.connect()
        if (caller.isActive) request.body?.let { body -> connection.outputStream.use { it.write(body) } }
        val status = connection.responseCode
        val stream = if (status < 400) connection.inputStream else connection.errorStream
        return HttpAnswer(status, stream?.use { it.readBytes().decodeToString() }.orEmpty())
    }
}
