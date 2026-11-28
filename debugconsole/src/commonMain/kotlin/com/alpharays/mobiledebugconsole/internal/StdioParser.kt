package com.alpharays.mobiledebugconsole.internal

import com.alpharays.mobiledebugconsole.LogLevel

/** Splits a raw byte stream into UTF-8 lines, keeping partial lines (and split code points) across chunks. */
internal class StdioLineSplitter(private val maxLineBytes: Int = 16 * 1024) {
    private var buffer = ByteArray(1024)
    private var length = 0

    fun append(bytes: ByteArray, count: Int = bytes.size): List<String> {
        val lines = ArrayList<String>()
        for (i in 0 until count) {
            val b = bytes[i]
            if (b == NEWLINE) {
                lines += takeLine()
                continue
            }
            if (length == buffer.size) buffer = buffer.copyOf(minOf(buffer.size * 2, maxLineBytes))
            buffer[length++] = b
            if (length >= maxLineBytes) lines += takeLine()
        }
        return lines
    }

    fun flush(): String? = if (length == 0) null else takeLine()

    private fun takeLine(): String {
        var end = length
        if (end > 0 && buffer[end - 1] == CR) end--
        val line = buffer.decodeToString(0, end)
        length = 0
        return line
    }

    private companion object {
        const val NEWLINE: Byte = '\n'.code.toByte()
        const val CR: Byte = '\r'.code.toByte()
    }
}

internal data class ParsedStdioLine(val level: LogLevel, val tag: String, val message: String)

internal object StdioLineParser {
    private val NSLOG_PREFIX = Regex(
        "^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}\\.\\d+(?:[+-]\\d{4})? \\S+\\[\\d+:[0-9a-fA-Fx]+] (.*)$"
    )
    private val LEVEL_PREFIX = Regex(
        "^\\s*\\[?(VERBOSE|TRACE|DEBUG|INFO|WARN|WARNING|ERROR|FATAL|CRITICAL)\\]?[:\\s]",
        RegexOption.IGNORE_CASE,
    )

    fun parse(line: String, isStderr: Boolean): ParsedStdioLine {
        val nsLog = NSLOG_PREFIX.matchEntire(line)
        val message = nsLog?.groupValues?.get(1) ?: line
        val tag = when {
            nsLog != null -> "NSLog"
            isStderr -> "stderr"
            else -> "stdout"
        }
        val level = LEVEL_PREFIX.find(message)?.groupValues?.get(1)?.let(::levelFor)
            ?: if (isStderr && nsLog == null) LogLevel.WARN else LogLevel.INFO
        return ParsedStdioLine(level, tag, message)
    }

    private fun levelFor(word: String): LogLevel = when (word.uppercase()) {
        "VERBOSE", "TRACE" -> LogLevel.VERBOSE
        "DEBUG" -> LogLevel.DEBUG
        "INFO" -> LogLevel.INFO
        "WARN", "WARNING" -> LogLevel.WARN
        "ERROR" -> LogLevel.ERROR
        else -> LogLevel.ASSERT
    }
}
