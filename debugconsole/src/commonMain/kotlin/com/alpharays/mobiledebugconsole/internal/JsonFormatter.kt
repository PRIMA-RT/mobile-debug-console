package com.alpharays.mobiledebugconsole.internal

internal object JsonFormatter {
    fun looksLikeJson(text: String): Boolean {
        val t = text.trimStart()
        return t.startsWith("{") || t.startsWith("[")
    }

    fun isValid(text: String): Boolean = Validator(text).run()

    /** Returns null unless [text] is valid JSON. */
    fun prettyPrintOrNull(text: String): String? = if (looksLikeJson(text) && isValid(text)) reindent(text) else null

    // Structural reindent that never throws; used directly for truncated (hence invalid) JSON bodies.
    fun reindent(text: String, indent: String = "  "): String {
        val out = StringBuilder(text.length + text.length / 4)
        var depth = 0
        var inString = false
        var escaped = false
        fun newline() {
            out.append('\n')
            repeat(depth.coerceAtLeast(0)) { out.append(indent) }
        }
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inString) {
                out.append(c)
                when {
                    escaped -> escaped = false
                    c == '\\' -> escaped = true
                    c == '"' -> inString = false
                }
                i++
                continue
            }
            when (c) {
                '"' -> {
                    inString = true
                    out.append(c)
                }
                '{', '[' -> {
                    out.append(c)
                    val close = if (c == '{') '}' else ']'
                    val next = nextNonSpace(text, i + 1)
                    if (next < text.length && text[next] == close) {
                        out.append(close)
                        i = next
                    } else {
                        depth++
                        newline()
                    }
                }
                '}', ']' -> {
                    depth--
                    newline()
                    out.append(c)
                }
                ',' -> {
                    out.append(c)
                    newline()
                }
                ':' -> out.append(": ")
                ' ', '\t', '\n', '\r' -> Unit
                else -> out.append(c)
            }
            i++
        }
        return out.toString()
    }

    private fun nextNonSpace(text: String, from: Int): Int {
        var i = from
        while (i < text.length && text[i].isWhitespace()) i++
        return i
    }

    /** Raw value text of each member when [text] is a valid JSON object, else null. */
    fun topLevelMembers(text: String): Map<String, String>? = Validator(text).members()

    /** Decodes a quoted JSON string literal; returns null if [literal] isn't one. */
    fun decodeString(literal: String): String? {
        if (literal.length < 2 || literal.first() != '"' || literal.last() != '"') return null
        val out = StringBuilder(literal.length)
        var i = 1
        while (i < literal.length - 1) {
            val c = literal[i]
            if (c != '\\') {
                out.append(c)
                i++
                continue
            }
            val next = literal.getOrNull(i + 1) ?: return null
            when (next) {
                'n' -> out.append('\n')
                't' -> out.append('\t')
                'r' -> out.append('\r')
                'b' -> out.append('\b')
                'f' -> out.append('\u000C')
                'u' -> {
                    val code = literal.substring(i + 2, minOf(i + 6, literal.length)).toIntOrNull(16) ?: return null
                    out.append(code.toChar())
                    i += 4
                }
                else -> out.append(next)
            }
            i += 2
        }
        return out.toString()
    }

    private class Validator(private val s: String) {
        private var i = 0

        fun members(): Map<String, String>? = try {
            val result = LinkedHashMap<String, String>()
            skipWs()
            check(peek() == '{')
            i++
            skipWs()
            if (peek() == '}') {
                i++
            } else {
                while (true) {
                    skipWs()
                    check(peek() == '"')
                    val keyStart = i
                    str()
                    val key = checkNotNull(decodeString(s.substring(keyStart, i)))
                    skipWs()
                    check(peek() == ':')
                    i++
                    skipWs()
                    val valueStart = i
                    value()
                    result[key] = s.substring(valueStart, i)
                    skipWs()
                    when (peek()) {
                        ',' -> i++
                        '}' -> { i++; break }
                        else -> error("expected , or }")
                    }
                }
            }
            skipWs()
            check(i == s.length)
            result
        } catch (_: IllegalStateException) {
            null
        }

        fun run(): Boolean = try {
            skipWs()
            value()
            skipWs()
            i == s.length
        } catch (_: IllegalStateException) {
            false
        }

        private fun value() {
            check(i < s.length)
            when (s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> literal("true")
                'f' -> literal("false")
                'n' -> literal("null")
                else -> num()
            }
        }

        private fun obj() {
            i++
            skipWs()
            if (peek() == '}') { i++; return }
            while (true) {
                skipWs()
                check(peek() == '"')
                str()
                skipWs()
                check(peek() == ':')
                i++
                skipWs()
                value()
                skipWs()
                when (peek()) {
                    ',' -> i++
                    '}' -> { i++; return }
                    else -> error("expected , or }")
                }
            }
        }

        private fun arr() {
            i++
            skipWs()
            if (peek() == ']') { i++; return }
            while (true) {
                skipWs()
                value()
                skipWs()
                when (peek()) {
                    ',' -> i++
                    ']' -> { i++; return }
                    else -> error("expected , or ]")
                }
            }
        }

        private fun str() {
            i++
            while (true) {
                check(i < s.length)
                when (s[i]) {
                    '"' -> { i++; return }
                    '\\' -> i += 2
                    else -> {
                        check(s[i] >= ' ')
                        i++
                    }
                }
            }
        }

        private fun num() {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            check(i > start && NUMBER.matches(s.substring(start, i)))
        }

        private fun literal(word: String) {
            check(s.startsWith(word, i))
            i += word.length
        }

        private fun peek(): Char? = if (i < s.length) s[i] else null

        private fun skipWs() {
            while (i < s.length && s[i].isWhitespace()) i++
        }

        companion object {
            val NUMBER = Regex("-?(0|[1-9]\\d*)(\\.\\d+)?([eE][+-]?\\d+)?")
        }
    }
}
