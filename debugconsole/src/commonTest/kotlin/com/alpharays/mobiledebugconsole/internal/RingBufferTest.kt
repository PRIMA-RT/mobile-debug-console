package com.alpharays.mobiledebugconsole.internal

import com.alpharays.mobiledebugconsole.DebugConsoleConfig
import com.alpharays.mobiledebugconsole.HttpHeader
import com.alpharays.mobiledebugconsole.LogLevel
import com.alpharays.mobiledebugconsole.LogSource
import com.alpharays.mobiledebugconsole.NetworkEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RingBufferTest {
    @Test
    fun evictsOldestWhenFull() {
        val buffer = RingBuffer<Int>(3)
        (1..5).forEach(buffer::add)
        assertEquals(listOf(3, 4, 5), buffer.toList())
        assertEquals(3, buffer.size)
    }

    @Test
    fun addReturnsEvictedItemAndReplaceLastUpdatesInPlace() {
        val buffer = RingBuffer<Int>(2)
        assertEquals(null, buffer.add(1))
        assertEquals(null, buffer.add(2))
        assertEquals(1, buffer.add(3))
        assertEquals(30, buffer.replaceLast({ it == 3 }) { it * 10 })
        assertEquals(null, buffer.replaceLast({ it == 1 }) { it })
        assertEquals(listOf(2, 30), buffer.toList())
    }

    @Test
    fun clearResets() {
        val buffer = RingBuffer<Int>(2)
        (1..3).forEach(buffer::add)
        buffer.clear()
        buffer.add(9)
        assertEquals(listOf(9), buffer.toList())
    }

    @Test
    fun storeKeepsOnlyNewestLogsWithIncreasingIds() {
        val store = newStore(maxLogs = 3)
        repeat(10) { store.appendLog(LogLevel.INFO, "t", "m$it", LogSource.API, timestampMillis = it.toLong()) }
        val logs = store.snapshotLogs()
        assertEquals(listOf("m7", "m8", "m9"), logs.map { it.message })
        assertEquals(listOf(8L, 9L, 10L), logs.map { it.id })
    }

    @Test
    fun storeEvictsNetworkEntriesAndAssignsIds() {
        val store = newStore(maxNetwork = 2)
        repeat(3) { store.recordNetwork(networkEntry(url = "https://x/$it")) }
        assertEquals(listOf("https://x/1", "https://x/2"), store.snapshotNetwork().map { it.url })
        assertEquals(listOf(2L, 3L), store.snapshotNetwork().map { it.id })
    }

    @Test
    fun clearEmptiesBuffersAndBadge() {
        val store = newStore()
        store.appendLog(LogLevel.ERROR, "t", "boom", LogSource.API)
        store.publish(force = true)
        assertEquals(BadgeState(1, 1), store.badge.value)
        store.clear()
        assertTrue(store.snapshotLogs().isEmpty())
        assertEquals(BadgeState(), store.badge.value)
    }

    @Test
    fun pauseFreezesPublishedLogsUntilResume() {
        val store = newStore()
        store.appendLog(LogLevel.INFO, "t", "a", LogSource.API)
        store.publish(force = false)
        store.setPaused(true)
        store.appendLog(LogLevel.INFO, "t", "b", LogSource.API)
        store.publish(force = false)
        assertEquals(listOf("a"), store.logs.value.map { it.message })
        store.setPaused(false)
        assertEquals(listOf("a", "b"), store.logs.value.map { it.message })
    }

    @Test
    fun openingPanelResetsUnread() {
        val store = newStore()
        store.appendLog(LogLevel.WARN, "t", "a", LogSource.API)
        store.setPanelOpen(true)
        store.appendLog(LogLevel.ERROR, "t", "b", LogSource.API)
        store.publish(force = true)
        assertEquals(BadgeState(), store.badge.value)
    }

    @Test
    fun panelFractionIsClamped() {
        val store = newStore()
        store.setPanelHeightFraction(0.95f)
        assertEquals(OverlayUiState.MAX_PANEL_FRACTION, store.ui.value.panelHeightFraction)
        store.setPanelHeightFraction(0.1f)
        assertEquals(OverlayUiState.MIN_PANEL_FRACTION, store.ui.value.panelHeightFraction)
    }
}

internal fun newStore(
    maxLogs: Int = 100,
    maxNetwork: Int = 100,
    maxBodyChars: Int = 1000,
    clock: () -> Long = { 0L },
) = DebugConsoleStore(
    maxLogs = maxLogs,
    maxNetwork = maxNetwork,
    redactor = Redactor(DebugConsoleConfig.DEFAULT_REDACTED_HEADERS, DebugConsoleConfig.DEFAULT_REDACTED_BODY_KEYS),
    maxBodyChars = maxBodyChars,
    clock = clock,
)

internal fun networkEntry(
    url: String = "https://example.com",
    requestHeaders: List<HttpHeader> = emptyList(),
    responseHeaders: List<HttpHeader> = emptyList(),
    requestBody: String? = null,
    responseBody: String? = null,
) = NetworkEntry(
    id = 0,
    timestampMillis = 0,
    method = "GET",
    url = url,
    requestHeaders = requestHeaders,
    requestBody = requestBody,
    requestSizeBytes = 0,
    responseCode = 200,
    responseHeaders = responseHeaders,
    responseBody = responseBody,
    responseSizeBytes = 0,
    durationMs = 1,
    error = null,
)
