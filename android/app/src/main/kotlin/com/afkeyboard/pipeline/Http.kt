package com.afkeyboard.pipeline

import kotlinx.coroutines.withTimeoutOrNull
import java.net.SocketTimeoutException

class HttpRequest(val url: String, val authorization: String, val contentType: String? = null, val body: ByteArray? = null)

class HttpAnswer(val status: Int, val body: String)

/** The providers' network edge. Throws IOException when there is no answer. */
fun interface Http {
    suspend fun send(request: HttpRequest): HttpAnswer
}

const val CALL_TIMEOUT_MS = 5_000

suspend fun Http.sendInTime(request: HttpRequest): HttpAnswer =
    withTimeoutOrNull(CALL_TIMEOUT_MS.toLong()) { send(request) } ?: throw SocketTimeoutException("timed out")
