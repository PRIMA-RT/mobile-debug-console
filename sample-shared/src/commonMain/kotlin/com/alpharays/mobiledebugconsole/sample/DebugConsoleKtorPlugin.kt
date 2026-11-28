package com.alpharays.mobiledebugconsole.sample

import com.alpharays.mobiledebugconsole.DebugConsole
import com.alpharays.mobiledebugconsole.HttpHeader
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.statement.bodyAsText
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.content.TextContent
import kotlin.random.Random

/** Minimal Ktor integration: one start/end pair per request, keyed by a random id. */
internal val DebugConsoleKtorPlugin = createClientPlugin("DebugConsoleRecorder") {
    on(Send) { request ->
        val id = "ktor-" + Random.nextLong().toULong().toString(16)
        val body = request.body as? TextContent
        val headers = request.headers.build().toHttpHeaders() +
            listOfNotNull(body?.contentType?.let { HttpHeader(HttpHeaders.ContentType, it.toString()) })
        DebugConsole.recordRequestStart(id, request.method.value, request.url.buildString(), headers, body?.text)
        val call = try {
            proceed(request)
        } catch (e: Throwable) {
            DebugConsole.recordRequestEnd(id, 0, emptyList(), null, e.message ?: e.toString())
            throw e
        }
        // Ktor 3 buffers response bodies by default, so reading here doesn't consume the caller's body.
        val text = runCatching { call.response.bodyAsText() }.getOrNull()
        DebugConsole.recordRequestEnd(id, call.response.status.value, call.response.headers.toHttpHeaders(), text, null)
        call
    }
}

private fun Headers.toHttpHeaders(): List<HttpHeader> = entries().flatMap { (name, values) -> values.map { HttpHeader(name, it) } }
