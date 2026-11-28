package com.alpharays.mobiledebugconsole.internal

import com.alpharays.mobiledebugconsole.HttpHeader
import com.alpharays.mobiledebugconsole.NetworkEntry

internal class Redactor(headerNames: List<String>, bodyKeys: List<String>) {
    private val headers = headerNames.map { it.lowercase() }.toSet()
    private val keys = bodyKeys.map { it.lowercase() }.filter { it.isNotEmpty() }

    fun isSensitiveHeader(name: String): Boolean = name.lowercase() in headers

    fun isSensitiveKey(key: String): Boolean {
        val lower = key.lowercase()
        return keys.any { lower.contains(it) }
    }

    fun redactHeaders(list: List<HttpHeader>): List<HttpHeader> = list.map {
        if (isSensitiveHeader(it.name)) it.copy(value = REDACTED) else it.copy(value = redactUrlsInText(it.value) ?: it.value)
    }

    fun redactBody(body: String?): String? {
        if (body.isNullOrEmpty() || keys.isEmpty()) return body
        val trimmed = body.trimStart()
        val redacted = if (trimmed.startsWith("{") || trimmed.startsWith("[")) redactJson(body) else redactFormPairs(body)
        return redactUrlsInText(redacted)
    }

    /** Redacts sensitive query and fragment parameters (`#access_token=` from OAuth redirects). */
    fun redactUrl(url: String): String {
        val start = url.indexOfAny(charArrayOf('?', '#'))
        if (start < 0 || keys.isEmpty()) return url
        return url.substring(0, start) + redactFormPairs(url.substring(start))
    }

    // Error descriptions and header values (Location, Referer) often embed the request URL.
    fun redactUrlsInText(text: String?): String? {
        if (text.isNullOrEmpty() || keys.isEmpty() || !text.contains("://")) return text
        return URL_IN_TEXT.replace(text) { redactUrl(it.value) }
    }

    fun redact(entry: NetworkEntry): NetworkEntry = entry.copy(
        url = redactUrl(entry.url),
        requestHeaders = redactHeaders(entry.requestHeaders),
        responseHeaders = redactHeaders(entry.responseHeaders),
        requestBody = redactBody(entry.requestBody),
        responseBody = redactBody(entry.responseBody),
        error = redactUrlsInText(entry.error),
    )

    private fun redactJson(body: String): String = JSON_PAIR.replace(body) { m ->
        if (isSensitiveKey(m.groupValues[2])) "${m.groupValues[1]}\"$REDACTED\"" else m.value
    }

    private fun redactFormPairs(text: String): String = FORM_PAIR.replace(text) { m ->
        if (isSensitiveKey(m.groupValues[2])) "${m.groupValues[1]}${m.groupValues[2]}=$REDACTED" else m.value
    }

    companion object {
        const val REDACTED = "[REDACTED]"

        private val JSON_PAIR = Regex(
            "(\"((?:[^\"\\\\]|\\\\.)*)\"\\s*:\\s*)(\"(?:[^\"\\\\]|\\\\.)*\"|-?\\d[\\d.eE+\\-]*|true|false|null)"
        )
        private val FORM_PAIR = Regex("(^|[?#&;])([^=?&;#\\s]+)=([^&;#]*)")
        private val URL_IN_TEXT = Regex("[a-zA-Z][a-zA-Z0-9+.-]*://[^\\s\"'<>\\\\]+")
    }
}
