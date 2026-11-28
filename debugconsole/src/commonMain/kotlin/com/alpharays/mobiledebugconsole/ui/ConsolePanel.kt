package com.alpharays.mobiledebugconsole.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeContent
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.alpharays.mobiledebugconsole.LogEntry
import com.alpharays.mobiledebugconsole.LogLevel
import com.alpharays.mobiledebugconsole.NetworkEntry
import com.alpharays.mobiledebugconsole.internal.ConsoleTab
import com.alpharays.mobiledebugconsole.internal.DebugConsoleStore
import com.alpharays.mobiledebugconsole.internal.copyToClipboard
import com.alpharays.mobiledebugconsole.internal.formatClockTime

private const val COLLAPSED_MAX_LINES = 3
internal const val SEARCH_TEST_TAG = "debugConsoleSearch"

@Composable
internal fun ConsolePanel(
    store: DebugConsoleStore,
    onResize: ((deltaYPx: Float) -> Unit)?,
    onSearchFocusChanged: (Boolean) -> Unit,
    padForIme: Boolean,
    modifier: Modifier = Modifier,
) {
    val ui by store.ui.collectAsState()
    val logs by store.logs.collectAsState()
    val network by store.network.collectAsState()
    val filter by store.filter.collectAsState()
    val paused by store.paused.collectAsState()
    val filtered = remember(logs, filter) { filter.apply(logs) }

    Column(
        modifier
            .background(ConsoleColors.Background)
            // Swallows touches so they don't fall through to the host app.
            .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
            .windowInsetsPadding(
                (if (padForIme) WindowInsets.safeDrawing else WindowInsets.safeContent.exclude(WindowInsets.ime))
                    .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal),
            ),
    ) {
        ResizeHandle(onResize)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tab("Logs ${logs.size}", ui.tab == ConsoleTab.LOGS, testTag = "logsTab") { store.selectTab(ConsoleTab.LOGS) }
            Tab("Network ${network.size}", ui.tab == ConsoleTab.NETWORK, testTag = "networkTab") { store.selectTab(ConsoleTab.NETWORK) }
            Spacer(Modifier.weight(1f))
            ToolButton(if (paused) "RESUME" else "PAUSE", highlighted = paused) { store.setPaused(!paused) }
            ToolButton("CLEAR") { store.clear() }
            ToolButton("COPY") {
                copyToClipboard(
                    if (ui.tab == ConsoleTab.LOGS) filtered.joinToString("\n", transform = ::formatLogLine)
                    else network.joinToString("\n") { formatNetworkLine(it.entry) }
                )
            }
            ToolButton("✕") { store.setPanelOpen(false) }
        }
        Divider()
        when (ui.tab) {
            ConsoleTab.LOGS -> {
                LogFilterBar(
                    minLevel = filter.minLevel,
                    query = filter.query,
                    onLevel = store::setMinLevel,
                    onQuery = store::setQuery,
                    onFocusChanged = onSearchFocusChanged,
                )
                Divider()
                LogList(filtered, Modifier.weight(1f).fillMaxWidth())
            }
            ConsoleTab.NETWORK -> NetworkTab(store, network, ui.selectedNetworkId, onSearchFocusChanged, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun ResizeHandle(onResize: ((Float) -> Unit)?) {
    val drag = if (onResize != null) Modifier.rootSpaceDrag(onTap = null, onDrag = { onResize(it.y) }, onDragEnd = {}) else Modifier
    Box(
        Modifier
            .fillMaxWidth()
            .height(ResizeHandleHeight)
            .background(ConsoleColors.Surface)
            .then(drag),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(width = 40.dp, height = 4.dp).background(ConsoleColors.Muted, RoundedCornerShape(2.dp)))
    }
}

@Composable
private fun LogFilterBar(
    minLevel: LogLevel,
    query: String,
    onLevel: (LogLevel) -> Unit,
    onQuery: (String) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            LogLevel.entries.forEach { level ->
                Chip(level.shortName, selected = level == minLevel, color = ConsoleColors.forLevel(level)) { onLevel(level) }
            }
        }
        SearchField(query, onQuery, onFocusChanged, SEARCH_TEST_TAG, Modifier.weight(1f))
    }
}

@Composable
internal fun SearchField(
    query: String,
    onQuery: (String) -> Unit,
    onFocusChanged: (Boolean) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    placeholder: String = "Search…",
) {
    Box(
        modifier
            .background(ConsoleColors.SurfaceHigh, RoundedCornerShape(4.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        if (query.isEmpty()) BasicText(placeholder, style = ConsoleText.Label.copy(color = ConsoleColors.Muted))
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            singleLine = true,
            textStyle = ConsoleText.Label,
            cursorBrush = SolidColor(ConsoleColors.Accent),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(testTag)
                .onFocusChanged { onFocusChanged(it.isFocused) },
        )
    }
}

@Composable
private fun LogList(entries: List<LogEntry>, modifier: Modifier) {
    val listState = rememberLazyListState()
    var follow by remember { mutableStateOf(true) }
    var expanded by remember { mutableStateOf(emptySet<Long>()) }
    val atBottom by remember { derivedStateOf { listState.isAtBottom() } }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress to listState.isAtBottom() }.collect { (scrolling, bottom) ->
            if (bottom) follow = true else if (scrolling) follow = false
        }
    }
    LaunchedEffect(entries.size, entries.lastOrNull()?.id, follow) {
        if (follow && entries.isNotEmpty()) listState.scrollToItem(entries.lastIndex)
    }

    Box(modifier) {
        if (entries.isEmpty()) {
            BasicText("No logs", Modifier.align(Alignment.Center), style = ConsoleText.Label.copy(color = ConsoleColors.Muted))
        }
        LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
            items(entries, key = { it.id }) { entry ->
                val isExpanded = entry.id in expanded
                BasicText(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = ConsoleColors.Muted)) { append(formatClockTime(entry.timestampMillis)) }
                        append(' ')
                        withStyle(SpanStyle(color = ConsoleColors.forLevel(entry.level), fontWeight = FontWeight.Bold)) {
                            append("${entry.level.shortName}/${entry.tag}")
                        }
                        append(": ")
                        withStyle(SpanStyle(color = levelTextColor(entry.level))) { append(entry.message) }
                    },
                    style = ConsoleText.Mono,
                    maxLines = if (isExpanded) Int.MAX_VALUE else COLLAPSED_MAX_LINES,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expanded = if (isExpanded) expanded - entry.id else expanded + entry.id }
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
        if (!follow && !atBottom) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .background(ConsoleColors.Accent, RoundedCornerShape(12.dp))
                    .clickable { follow = true }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                BasicText("↓ latest", style = ConsoleText.Label.copy(color = Color.Black, fontWeight = FontWeight.Bold))
            }
        }
    }
}

@Composable
internal fun Tab(label: String, selected: Boolean, testTag: String? = null, onClick: () -> Unit) {
    Column(
        Modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        BasicText(
            label,
            style = ConsoleText.Label.copy(
                color = if (selected) ConsoleColors.Accent else ConsoleColors.Muted,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            ),
        )
        Spacer(Modifier.height(3.dp))
        Box(Modifier.height(2.dp).width(24.dp).background(if (selected) ConsoleColors.Accent else Color.Transparent))
    }
}

@Composable
internal fun ToolButton(label: String, highlighted: Boolean = false, testTag: String? = null, onClick: () -> Unit) {
    BasicText(
        label,
        style = ConsoleText.Label.copy(
            color = if (highlighted) ConsoleColors.Accent else ConsoleColors.Text,
            fontWeight = FontWeight.Bold,
        ),
        modifier = Modifier
            .then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
    )
}

@Composable
internal fun Chip(label: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    Box(
        Modifier
            .background(if (selected) color else ConsoleColors.SurfaceHigh, RoundedCornerShape(4.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        BasicText(
            label,
            style = ConsoleText.Label.copy(color = if (selected) Color.Black else color, fontWeight = FontWeight.Bold),
        )
    }
}

@Composable
internal fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(ConsoleColors.Divider))
}

private fun levelTextColor(level: LogLevel): Color =
    if (level.priority >= LogLevel.WARN.priority) ConsoleColors.forLevel(level) else ConsoleColors.Text

private fun LazyListState.isAtBottom(): Boolean {
    val info = layoutInfo
    val last = info.visibleItemsInfo.lastOrNull() ?: return true
    return last.index >= info.totalItemsCount - 1 && last.offset + last.size <= info.viewportEndOffset + 4
}

internal fun formatLogLine(entry: LogEntry): String =
    "${formatClockTime(entry.timestampMillis)} ${entry.level.shortName}/${entry.tag}: ${entry.message}"

internal fun formatNetworkLine(entry: NetworkEntry): String {
    val status = entry.error?.let { "ERR $it" } ?: entry.responseCode.toString()
    return "${formatClockTime(entry.timestampMillis)} ${entry.method} $status ${entry.durationMs}ms ${entry.url}"
}
