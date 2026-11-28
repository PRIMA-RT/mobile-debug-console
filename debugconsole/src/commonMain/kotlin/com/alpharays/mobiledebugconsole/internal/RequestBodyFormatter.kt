package com.alpharays.mobiledebugconsole.internal

/** Formats a request body for the inline row preview; null means there is no body. */
internal object RequestBodyFormatter {
    fun format(body: String?): String? {
        if (body.isNullOrBlank()) return null
        val (content, marker) = splitTruncation(body)
        val formatted = graphQl(content) ?: JsonFormatter.prettyPrintOrNull(content) ?: content
        return if (marker == null) formatted else "$formatted\n$marker"
    }

    private fun graphQl(content: String): String? {
        val members = JsonFormatter.topLevelMembers(content) ?: return null
        val query = members["query"]?.let(JsonFormatter::decodeString) ?: return null
        return buildString {
            members["operationName"]?.let(JsonFormatter::decodeString)?.let { append("operationName: ").append(it).append("\n\n") }
            append(query.trimEnd())
            val variables = members["variables"]?.trim()
            if (variables != null && variables != "null" && variables != "{}") {
                append("\n\nvariables:\n").append(JsonFormatter.reindent(variables))
            }
        }
    }
}
