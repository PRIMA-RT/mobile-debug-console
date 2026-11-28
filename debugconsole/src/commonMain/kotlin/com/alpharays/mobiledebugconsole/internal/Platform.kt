package com.alpharays.mobiledebugconsole.internal

internal expect fun currentTimeMillis(): Long

internal expect fun formatClockTime(epochMillis: Long): String

internal expect fun copyToClipboard(text: String)

internal expect class PlatformLock() {
    fun lock()
    fun unlock()
}

internal inline fun <T> PlatformLock.withLock(block: () -> T): T {
    lock()
    try {
        return block()
    } finally {
        unlock()
    }
}
