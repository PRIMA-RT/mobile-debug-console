package com.alpharays.mobiledebugconsole.internal

import com.alpharays.mobiledebugconsole.NetworkEntry

internal enum class NetworkKind { HTTP, WEBSOCKET }

internal enum class FrameDirection { SENT, RECEIVED, EVENT }

internal data class WebSocketFrame(val timestampMillis: Long, val direction: FrameDirection, val text: String)

internal data class NetworkRecord(
    val entry: NetworkEntry,
    val key: String? = null,
    val inFlight: Boolean = false,
    val kind: NetworkKind = NetworkKind.HTTP,
    val frames: List<WebSocketFrame> = emptyList(),
    val attempts: Int = 1,
) {
    val id: Long get() = entry.id
}

internal enum class StatusClass { PENDING, INFORMATIONAL, SUCCESS, REDIRECT, CLIENT_ERROR, SERVER_ERROR, FAILED }

internal fun NetworkRecord.statusClass(): StatusClass = when {
    entry.error != null -> StatusClass.FAILED
    inFlight && kind == NetworkKind.HTTP -> StatusClass.PENDING
    else -> statusClassOf(entry.responseCode)
}

internal fun statusClassOf(code: Int): StatusClass = when (code) {
    in 100..199 -> StatusClass.INFORMATIONAL
    in 200..299 -> StatusClass.SUCCESS
    in 300..399 -> StatusClass.REDIRECT
    in 400..499 -> StatusClass.CLIENT_ERROR
    in 500..599 -> StatusClass.SERVER_ERROR
    else -> StatusClass.FAILED
}

internal enum class StatusFilter(val label: String) {
    ALL("All"), ERRORS("Errors"), CLIENT_ERRORS("4xx"), SERVER_ERRORS("5xx");

    fun matches(status: StatusClass): Boolean = when (this) {
        ALL -> true
        ERRORS -> status == StatusClass.CLIENT_ERROR || status == StatusClass.SERVER_ERROR || status == StatusClass.FAILED
        CLIENT_ERRORS -> status == StatusClass.CLIENT_ERROR
        SERVER_ERRORS -> status == StatusClass.SERVER_ERROR
    }
}

internal data class NetworkFilter(val query: String = "", val status: StatusFilter = StatusFilter.ALL) {
    fun apply(records: List<NetworkRecord>): List<NetworkRecord> {
        if (query.isBlank() && status == StatusFilter.ALL) return records
        val q = query.trim()
        return records.filter { status.matches(it.statusClass()) && (q.isEmpty() || it.entry.url.contains(q, ignoreCase = true)) }
    }
}

internal data class UrlParts(val origin: String, val pathAndQuery: String)

internal fun splitUrl(url: String): UrlParts {
    val schemeEnd = url.indexOf("://")
    val hostStart = if (schemeEnd >= 0) schemeEnd + 3 else 0
    val pathStart = url.indexOfAny(charArrayOf('/', '?', '#'), hostStart)
    return if (pathStart < 0) UrlParts(url, "/") else UrlParts(url.substring(0, pathStart), url.substring(pathStart))
}

internal fun formatBytes(bytes: Long): String = when {
    bytes < 0 -> "?"
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${oneDecimal(bytes / 1024.0)} KB"
    else -> "${oneDecimal(bytes / (1024.0 * 1024.0))} MB"
}

internal fun formatDuration(ms: Long): String = if (ms < 1000) "$ms ms" else "${oneDecimal(ms / 1000.0)} s"

private fun oneDecimal(value: Double): String {
    val tenths = kotlin.math.floor(value * 10 + 0.5).toLong()
    return "${tenths / 10}.${tenths % 10}"
}

internal const val TRUNCATION_PREFIX = "\n… [truncated "

/** Splits the store's truncation marker off a body so the UI can render it separately. */
internal fun splitTruncation(body: String): Pair<String, String?> {
    val i = body.lastIndexOf(TRUNCATION_PREFIX)
    return if (i < 0) body to null else body.substring(0, i) to body.substring(i + 1)
}

private val PLACEHOLDER_BODY = Regex("^\\[(binary|streaming)[^\\]]*]$")

internal fun toCurl(entry: NetworkEntry): String {
    val body = entry.requestBody?.let { splitTruncation(it).first }?.takeUnless { PLACEHOLDER_BODY.matches(it) }
    val head = if (entry.method != "GET" || body != null) "curl -X ${entry.method}" else "curl"
    val parts = mutableListOf(shellQuote(entry.url))
    entry.requestHeaders.forEach { parts += "-H ${shellQuote("${it.name}: ${it.value}")}" }
    if (!body.isNullOrEmpty()) parts += "--data-raw ${shellQuote(body)}"
    return head + " " + parts.joinToString(" \\\n  ")
}

internal fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
