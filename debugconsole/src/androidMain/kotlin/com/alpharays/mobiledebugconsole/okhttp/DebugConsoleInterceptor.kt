package com.alpharays.mobiledebugconsole

import com.alpharays.mobiledebugconsole.internal.DebugConsoleCore
import okhttp3.Call
import okhttp3.Headers
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import java.io.IOException
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicLong

/** Records each call as in-flight, then completes it. OkHttp is `compileOnly`: the host app supplies it. */
public class DebugConsoleInterceptor : Interceptor {

    @Throws(IOException::class)
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        // WebSocket handshakes are recorded by DebugConsoleWebSocketListener instead.
        if (!DebugConsole.isInstalled || request.header("Upgrade").equals("websocket", ignoreCase = true)) {
            return chain.proceed(request)
        }

        val maxBody = DebugConsoleCore.config.maxBodyChars.toLong()
        // Keyed per Call so a retry of the same call follows the same start/end rules as recordRequestStart.
        val key = synchronized(callKeys) { callKeys.getOrPut(chain.call()) { "okhttp-" + nextId.incrementAndGet() } }
        DebugConsoleCore.startRequest(key, request.method, request.url.toString(), request.headers.toHttpHeaders(), readRequestBody(request, maxBody))

        val response = try {
            chain.proceed(request)
        } catch (e: IOException) {
            DebugConsoleCore.endRequest(key, 0, emptyList(), null, 0, e.toString())
            throw e
        }
        val body = response.body
        val responseBody = when {
            body == null -> null
            isTextual(body.contentType()) -> runCatching { response.peekBody(maxBody).string() }.getOrNull()
            else -> "[binary ${body.contentType() ?: "unknown"}]"
        }
        DebugConsoleCore.endRequest(key, response.code, response.headers.toHttpHeaders(), responseBody, body?.contentLength() ?: 0L, null)
        return response
    }

    private fun readRequestBody(request: Request, maxBody: Long): String? {
        val body = request.body ?: return null
        if (body.isDuplex() || body.isOneShot()) return "[streaming body]"
        if (!isTextual(body.contentType())) return "[binary ${body.contentType() ?: "unknown"}]"
        return runCatching {
            val buffer = Buffer()
            body.writeTo(buffer)
            buffer.readUtf8(minOf(buffer.size, maxBody))
        }.getOrNull()
    }
}

private val nextId = AtomicLong()
private val callKeys = WeakHashMap<Call, String>()

internal fun isTextual(type: MediaType?): Boolean {
    if (type == null) return true
    val subtype = type.subtype.lowercase()
    return type.type == "text" || subtype.contains("json") || subtype.contains("xml") ||
        subtype.contains("x-www-form-urlencoded") || subtype.contains("graphql") || subtype.contains("javascript")
}

internal fun Headers.toHttpHeaders(): List<HttpHeader> = (0 until size).map { HttpHeader(name(it), value(it)) }
