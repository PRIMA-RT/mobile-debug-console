package com.alpharays.mobiledebugconsole

public data class HttpHeader(val name: String, val value: String)

/** [id] is reassigned by the store when recorded. */
public data class NetworkEntry(
    val id: Long,
    val timestampMillis: Long,
    val method: String,
    val url: String,
    val requestHeaders: List<HttpHeader>,
    val requestBody: String?,
    val requestSizeBytes: Long,
    val responseCode: Int,
    val responseHeaders: List<HttpHeader>,
    val responseBody: String?,
    val responseSizeBytes: Long,
    val durationMs: Long,
    val error: String?,
)
