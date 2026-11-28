package com.alpharays.mobiledebugconsole

public enum class LogSource { API, LOGCAT, STDOUT, STDERR }

public data class LogEntry(
    val id: Long,
    val timestampMillis: Long,
    val level: LogLevel,
    val tag: String,
    val message: String,
    val source: LogSource,
)
