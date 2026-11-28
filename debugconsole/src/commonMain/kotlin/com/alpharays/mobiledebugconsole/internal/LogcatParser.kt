package com.alpharays.mobiledebugconsole.internal

import com.alpharays.mobiledebugconsole.LogLevel

internal fun interface LogcatTimeResolver {
    fun toEpochMillis(month: Int, day: Int, hour: Int, minute: Int, second: Int, millis: Int): Long
}

internal data class ParsedLogcatLine(
    val rawTimestamp: String,
    val timestampMillis: Long,
    val pid: Int,
    val tid: Int,
    val level: LogLevel,
    val tag: String,
    val message: String,
)

// Threadtime repeats the header per line, so multi-line messages look like separate calls; only
// stack-trace-shaped lines from the same pid/tid/level/tag within MERGE_WINDOW_MS are merged.
internal class LogcatParser(private val timeResolver: LogcatTimeResolver) {
    private var pending: ParsedLogcatLine? = null
    private var pendingHeader: String? = null
    private val pendingMessage = StringBuilder()

    /** Returns the previous entry once a line proves it is complete. */
    fun feed(line: String): ParsedLogcatLine? {
        if (line.startsWith("--------- ")) return flush()
        val match = THREADTIME.matchEntire(line.trimEnd('\r'))
        if (match == null) {
            if (pending != null && line.isNotBlank()) pendingMessage.append('\n').append(line)
            return null
        }
        val g = match.groupValues
        val header = g[8] + '|' + g[9] + '|' + g[10] + '|' + g[11]
        val message = g[12]
        val timestamp = timeResolver.toEpochMillis(
            g[2].toInt(), g[3].toInt(), g[4].toInt(), g[5].toInt(), g[6].toInt(), g[7].toInt()
        )
        val current = pending
        if (current != null && header == pendingHeader && isContinuation(message) &&
            timestamp - current.timestampMillis in 0..MERGE_WINDOW_MS
        ) {
            pendingMessage.append('\n').append(message)
            return null
        }
        val completed = flush()
        val level = levelOf(g[10]) ?: return completed
        pending = ParsedLogcatLine(
            rawTimestamp = g[1],
            timestampMillis = timestamp,
            pid = g[8].toInt(),
            tid = g[9].toInt(),
            level = level,
            tag = g[11].trim(),
            message = "",
        )
        pendingHeader = header
        pendingMessage.append(message)
        return completed
    }

    fun flush(): ParsedLogcatLine? {
        val p = pending ?: return null
        val result = p.copy(message = pendingMessage.toString())
        pending = null
        pendingHeader = null
        pendingMessage.clear()
        return result
    }

    private fun levelOf(c: String): LogLevel? = when (c) {
        "F" -> LogLevel.ASSERT
        else -> LogLevel.fromShortName(c)
    }

    private fun isContinuation(message: String): Boolean =
        message.startsWith('\t') || message.startsWith(' ') || CONTINUATION.containsMatchIn(message)

    private companion object {
        const val MERGE_WINDOW_MS = 50L
        val CONTINUATION = Regex("^(Caused by: |Suppressed: |\\.\\.\\. \\d+ more|([\\w$]+\\.)+[\\w$]*(Exception|Error|Throwable)\\b)")
        val THREADTIME = Regex(
            "^((\\d{2})-(\\d{2})\\s+(\\d{2}):(\\d{2}):(\\d{2})\\.(\\d{3}))\\s+(\\d+)\\s+(\\d+)\\s+([VDIWEAF])\\s+(.*?)\\s*: ?(.*)$"
        )
    }
}
