package com.alpharays.mobiledebugconsole.internal

import com.alpharays.mobiledebugconsole.HttpHeader
import com.alpharays.mobiledebugconsole.LogEntry
import com.alpharays.mobiledebugconsole.LogLevel
import com.alpharays.mobiledebugconsole.LogSource
import com.alpharays.mobiledebugconsole.NetworkEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal data class LogFilter(val minLevel: LogLevel = LogLevel.VERBOSE, val query: String = "") {
    fun matches(entry: LogEntry): Boolean {
        if (entry.level.priority < minLevel.priority) return false
        if (query.isBlank()) return true
        val q = query.trim()
        return entry.message.contains(q, ignoreCase = true) || entry.tag.contains(q, ignoreCase = true)
    }

    fun apply(entries: List<LogEntry>): List<LogEntry> =
        if (minLevel == LogLevel.VERBOSE && query.isBlank()) entries else entries.filter(::matches)
}

internal enum class ConsoleTab { LOGS, NETWORK }

internal data class OverlayUiState(
    val panelOpen: Boolean = false,
    val bubbleOnRight: Boolean = true,
    val bubbleYFraction: Float = 0.6f,
    val panelHeightFraction: Float = DEFAULT_PANEL_FRACTION,
    val tab: ConsoleTab = ConsoleTab.LOGS,
    val selectedNetworkId: Long? = null,
) {
    companion object {
        const val MIN_PANEL_FRACTION = 0.3f
        const val MAX_PANEL_FRACTION = 0.7f
        const val DEFAULT_PANEL_FRACTION = 0.45f
    }
}

internal data class BadgeState(val unread: Int = 0, val unreadErrors: Int = 0)

internal class DebugConsoleStore(
    maxLogs: Int,
    maxNetwork: Int,
    private val redactor: Redactor,
    private val maxBodyChars: Int,
    private val clock: () -> Long = ::currentTimeMillis,
) {
    private val lock = PlatformLock()
    private val logBuffer = RingBuffer<LogEntry>(maxLogs.coerceAtLeast(1))
    private val networkBuffer = RingBuffer<NetworkRecord>(maxNetwork.coerceAtLeast(1))
    private val idsByKey = HashMap<String, Long>()
    private var nextLogId = 1L
    private var nextNetworkId = 1L
    private var unread = 0
    private var unreadErrors = 0

    private val version = MutableStateFlow(0L)
    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    private val _network = MutableStateFlow<List<NetworkRecord>>(emptyList())
    private val _networkFilter = MutableStateFlow(NetworkFilter())
    private val _expandedNetworkIds = MutableStateFlow<Set<Long>>(emptySet())
    private val _badge = MutableStateFlow(BadgeState())
    private val _filter = MutableStateFlow(LogFilter())
    private val _paused = MutableStateFlow(false)
    private val _ui = MutableStateFlow(OverlayUiState())

    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()
    val network: StateFlow<List<NetworkRecord>> = _network.asStateFlow()
    val networkFilter: StateFlow<NetworkFilter> = _networkFilter.asStateFlow()
    val expandedNetworkIds: StateFlow<Set<Long>> = _expandedNetworkIds.asStateFlow()
    val badge: StateFlow<BadgeState> = _badge.asStateFlow()
    val filter: StateFlow<LogFilter> = _filter.asStateFlow()
    val paused: StateFlow<Boolean> = _paused.asStateFlow()
    val ui: StateFlow<OverlayUiState> = _ui.asStateFlow()

    fun appendLog(level: LogLevel, tag: String, message: String, source: LogSource, timestampMillis: Long = clock()) {
        lock.withLock {
            logBuffer.add(LogEntry(nextLogId++, timestampMillis, level, tag, message, source))
            if (!_ui.value.panelOpen) {
                unread++
                if (level.priority >= LogLevel.ERROR.priority) unreadErrors++
            }
        }
        version.update { it + 1 }
    }

    fun recordNetwork(entry: NetworkEntry) {
        val sanitized = sanitize(entry)
        lock.withLock { addRecord(NetworkRecord(sanitized.copy(id = nextNetworkId++))) }
        version.update { it + 1 }
    }

    /**
     * A repeated start while [key] is still in flight (e.g. a retry after a token refresh) updates that row and keeps
     * its original start time; a start after [endRequest] for the same key begins a new row.
     */
    fun startRequest(key: String, method: String, url: String, headers: List<HttpHeader>, body: String?) {
        val entry = sanitize(
            NetworkEntry(
                id = 0, timestampMillis = clock(), method = method, url = url,
                requestHeaders = headers, requestBody = body, requestSizeBytes = body?.utf8Size() ?: 0,
                responseCode = 0, responseHeaders = emptyList(), responseBody = null, responseSizeBytes = 0,
                durationMs = 0, error = null,
            )
        )
        lock.withLock {
            val retried = idsByKey[key]?.let { id ->
                networkBuffer.replaceLast({ it.id == id && it.inFlight }) { record ->
                    record.copy(
                        attempts = record.attempts + 1,
                        entry = entry.copy(id = record.id, timestampMillis = record.entry.timestampMillis),
                    )
                }
            }
            if (retried == null) {
                val id = nextNetworkId++
                addRecord(NetworkRecord(entry.copy(id = id), key = key, inFlight = true))
                idsByKey[key] = id
            }
        }
        version.update { it + 1 }
    }

    /** Ignored when [key] is unknown or its start entry was already evicted. A negative size means "use the body length". */
    fun endRequest(key: String, statusCode: Int, headers: List<HttpHeader>, body: String?, responseSizeBytes: Long, error: String?) {
        val now = clock()
        val updated = lock.withLock {
            val id = idsByKey.remove(key) ?: return
            networkBuffer.replaceLast({ it.id == id }) { record ->
                val e = record.entry
                record.copy(
                    inFlight = false,
                    entry = e.copy(
                        responseCode = statusCode,
                        responseHeaders = redactor.redactHeaders(headers),
                        responseBody = truncate(redactor.redactBody(body)),
                        responseSizeBytes = if (responseSizeBytes >= 0) responseSizeBytes else body?.utf8Size() ?: 0,
                        durationMs = (now - e.timestampMillis).coerceAtLeast(0),
                        error = redactor.redactUrlsInText(error),
                    ),
                )
            }
        }
        if (updated != null) version.update { it + 1 }
    }

    fun webSocketOpened(key: String, url: String, requestHeaders: List<HttpHeader>, statusCode: Int, responseHeaders: List<HttpHeader>) {
        updateWebSocket(key, url) {
            it.copy(
                entry = it.entry.copy(
                    requestHeaders = redactor.redactHeaders(requestHeaders),
                    responseCode = statusCode,
                    responseHeaders = redactor.redactHeaders(responseHeaders),
                ),
            )
        }
    }

    fun webSocketFrame(key: String, url: String, direction: FrameDirection, text: String) {
        val now = clock()
        updateWebSocket(key, url) { record ->
            val clipped = if (text.length > MAX_FRAME_CHARS) text.take(MAX_FRAME_CHARS) + "…" else text
            val e = record.entry
            record.copy(
                frames = (record.frames + WebSocketFrame(now, direction, clipped)).takeLast(MAX_FRAMES),
                entry = when (direction) {
                    FrameDirection.SENT -> e.copy(requestSizeBytes = e.requestSizeBytes + text.utf8Size())
                    FrameDirection.RECEIVED -> e.copy(responseSizeBytes = e.responseSizeBytes + text.utf8Size())
                    FrameDirection.EVENT -> e
                },
            )
        }
    }

    fun webSocketEnded(key: String, url: String, event: String, error: String?) {
        val now = clock()
        updateWebSocket(key, url) { record ->
            record.copy(
                inFlight = false,
                frames = (record.frames + WebSocketFrame(now, FrameDirection.EVENT, event)).takeLast(MAX_FRAMES),
                entry = record.entry.copy(
                    durationMs = (now - record.entry.timestampMillis).coerceAtLeast(0),
                    error = redactor.redactUrlsInText(error),
                ),
            )
        }
        lock.withLock { idsByKey.remove(key) }
    }

    private fun updateWebSocket(key: String, url: String, transform: (NetworkRecord) -> NetworkRecord) {
        lock.withLock {
            val existing = idsByKey[key]?.let { id -> networkBuffer.replaceLast({ it.id == id }, transform) }
            if (existing == null) {
                val id = nextNetworkId++
                val entry = NetworkEntry(
                    id = id, timestampMillis = clock(), method = "WS", url = redactor.redactUrl(url),
                    requestHeaders = emptyList(), requestBody = null, requestSizeBytes = 0,
                    responseCode = 0, responseHeaders = emptyList(), responseBody = null, responseSizeBytes = 0,
                    durationMs = 0, error = null,
                )
                addRecord(transform(NetworkRecord(entry, key = key, inFlight = true, kind = NetworkKind.WEBSOCKET)))
                idsByKey[key] = id
            }
        }
        version.update { it + 1 }
    }

    private fun addRecord(record: NetworkRecord) {
        val evicted = networkBuffer.add(record) ?: return
        evicted.key?.let { if (idsByKey[it] == evicted.id) idsByKey.remove(it) }
        if (evicted.id in _expandedNetworkIds.value) _expandedNetworkIds.update { it - evicted.id }
    }

    private fun sanitize(entry: NetworkEntry): NetworkEntry = redactor.redact(entry).let {
        it.copy(requestBody = truncate(it.requestBody), responseBody = truncate(it.responseBody))
    }

    fun snapshotLogs(): List<LogEntry> = lock.withLock { logBuffer.toList() }

    fun snapshotNetwork(): List<NetworkEntry> = snapshotNetworkRecords().map { it.entry }

    fun snapshotNetworkRecords(): List<NetworkRecord> = lock.withLock { networkBuffer.toList() }

    fun inFlightKeyCount(): Int = lock.withLock { idsByKey.size }

    fun filteredSnapshot(): List<LogEntry> = _filter.value.apply(snapshotLogs())

    fun clear() {
        lock.withLock {
            logBuffer.clear()
            networkBuffer.clear()
            idsByKey.clear()
            _expandedNetworkIds.value = emptySet()
            unread = 0
            unreadErrors = 0
        }
        publish(force = true)
    }

    fun setMinLevel(level: LogLevel) = _filter.update { it.copy(minLevel = level) }

    fun setQuery(query: String) = _filter.update { it.copy(query = query) }

    fun setPaused(paused: Boolean) {
        _paused.value = paused
        if (!paused) publish(force = true)
    }

    fun setPanelOpen(open: Boolean) {
        _ui.update { it.copy(panelOpen = open) }
        if (open) {
            lock.withLock {
                unread = 0
                unreadErrors = 0
            }
            _badge.value = BadgeState()
        }
    }

    fun selectTab(tab: ConsoleTab) = _ui.update { it.copy(tab = tab) }

    fun selectNetworkEntry(id: Long?) = _ui.update { it.copy(selectedNetworkId = id) }

    fun toggleNetworkExpanded(id: Long) = _expandedNetworkIds.update { if (id in it) it - id else it + id }

    fun setNetworkQuery(query: String) = _networkFilter.update { it.copy(query = query) }

    fun setNetworkStatusFilter(status: StatusFilter) = _networkFilter.update { it.copy(status = status) }

    fun setBubblePosition(onRight: Boolean, yFraction: Float) =
        _ui.update { it.copy(bubbleOnRight = onRight, bubbleYFraction = yFraction.coerceIn(0f, 1f)) }

    fun setPanelHeightFraction(fraction: Float) = _ui.update {
        it.copy(panelHeightFraction = fraction.coerceIn(OverlayUiState.MIN_PANEL_FRACTION, OverlayUiState.MAX_PANEL_FRACTION))
    }

    /** Publishes snapshots at most every [intervalMs] so log bursts don't recompose per line. */
    fun startPublishing(scope: CoroutineScope, intervalMs: Long = 100): Job = scope.launch {
        version.collect {
            publish(force = false)
            delay(intervalMs)
        }
    }

    fun publish(force: Boolean) {
        val (logs, network, badge) = lock.withLock {
            Triple(logBuffer.toList(), networkBuffer.toList(), BadgeState(unread, unreadErrors))
        }
        if (force || !_paused.value) {
            _logs.value = logs
            _network.value = network
        }
        _badge.value = badge
    }

    private fun truncate(body: String?): String? {
        if (body == null || body.length <= maxBodyChars) return body
        return body.take(maxBodyChars) + TRUNCATION_PREFIX + "${body.length - maxBodyChars} chars]"
    }

    private fun String.utf8Size(): Long = encodeToByteArray().size.toLong()

    private companion object {
        const val MAX_FRAMES = 200
        const val MAX_FRAME_CHARS = 2000
    }
}
