package com.alpharays.mobiledebugconsole.internal

import com.alpharays.mobiledebugconsole.LogEntry
import com.alpharays.mobiledebugconsole.LogLevel
import com.alpharays.mobiledebugconsole.LogSource
import kotlin.test.Test
import kotlin.test.assertEquals

class LogFilterTest {
    private val entries = listOf(
        entry(1, LogLevel.VERBOSE, "Net", "socket open"),
        entry(2, LogLevel.DEBUG, "Auth", "token refreshed"),
        entry(3, LogLevel.WARN, "Net", "Slow response"),
        entry(4, LogLevel.ERROR, "Db", "write failed"),
        entry(5, LogLevel.ASSERT, "Crash", "fatal"),
    )

    @Test
    fun defaultFilterReturnsEverything() {
        assertEquals(entries, LogFilter().apply(entries))
    }

    @Test
    fun minLevelDropsLowerPriorities() {
        assertEquals(listOf(3L, 4L, 5L), LogFilter(minLevel = LogLevel.WARN).apply(entries).map { it.id })
    }

    @Test
    fun searchMatchesMessageOrTagCaseInsensitively() {
        assertEquals(listOf(1L, 3L), LogFilter(query = "net").apply(entries).map { it.id })
        assertEquals(listOf(3L), LogFilter(query = "SLOW").apply(entries).map { it.id })
    }

    @Test
    fun levelAndSearchCombine() {
        assertEquals(listOf(3L), LogFilter(minLevel = LogLevel.INFO, query = "net").apply(entries).map { it.id })
    }

    @Test
    fun storeAppliesCurrentFilter() {
        val store = newStore()
        entries.forEach { store.appendLog(it.level, it.tag, it.message, it.source) }
        store.setMinLevel(LogLevel.ERROR)
        store.setQuery("fail")
        assertEquals(listOf("write failed"), store.filteredSnapshot().map { it.message })
    }

    private fun entry(id: Long, level: LogLevel, tag: String, message: String) =
        LogEntry(id, 0, level, tag, message, LogSource.API)
}
