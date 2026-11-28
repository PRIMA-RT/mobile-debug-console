package com.alpharays.mobiledebugconsole.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import com.alpharays.mobiledebugconsole.internal.RequestBodyFormatter
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.alpharays.mobiledebugconsole.HttpHeader
import com.alpharays.mobiledebugconsole.LogLevel
import com.alpharays.mobiledebugconsole.internal.DebugConsoleStore
import com.alpharays.mobiledebugconsole.internal.FrameDirection
import com.alpharays.mobiledebugconsole.internal.JsonFormatter
import com.alpharays.mobiledebugconsole.internal.NetworkKind
import com.alpharays.mobiledebugconsole.internal.NetworkRecord
import com.alpharays.mobiledebugconsole.internal.StatusClass
import com.alpharays.mobiledebugconsole.internal.StatusFilter
import com.alpharays.mobiledebugconsole.internal.copyToClipboard
import com.alpharays.mobiledebugconsole.internal.formatBytes
import com.alpharays.mobiledebugconsole.internal.formatClockTime
import com.alpharays.mobiledebugconsole.internal.formatDuration
import com.alpharays.mobiledebugconsole.internal.splitTruncation
import com.alpharays.mobiledebugconsole.internal.splitUrl
import com.alpharays.mobiledebugconsole.internal.statusClass
import com.alpharays.mobiledebugconsole.internal.toCurl

@Composable
internal fun NetworkTab(
    store: DebugConsoleStore,
    records: List<NetworkRecord>,
    selectedId: Long?,
    onSearchFocusChanged: (Boolean) -> Unit,
    modifier: Modifier,
) {
    val selected = selectedId?.let { id -> records.firstOrNull { it.id == id } }
    if (selected != null) {
        NetworkDetail(selected, onBack = { store.selectNetworkEntry(null) }, modifier)
    } else {
        NetworkListView(store, records, onSearchFocusChanged, modifier)
    }
}

@Composable
private fun NetworkListView(
    store: DebugConsoleStore,
    records: List<NetworkRecord>,
    onSearchFocusChanged: (Boolean) -> Unit,
    modifier: Modifier,
) {
    val filter by store.networkFilter.collectAsState()
    val visible = remember(records, filter) { filter.apply(records).asReversed() }
    val expandedIds by store.expandedNetworkIds.collectAsState()
    Column(modifier) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                StatusFilter.entries.forEach { status ->
                    Chip(status.label, selected = status == filter.status, color = ConsoleColors.Accent) {
                        store.setNetworkStatusFilter(status)
                    }
                }
            }
            SearchField(
                query = filter.query,
                onQuery = store::setNetworkQuery,
                onFocusChanged = onSearchFocusChanged,
                testTag = "networkSearch",
                modifier = Modifier.weight(1f),
                placeholder = "Filter URL…",
            )
        }
        Divider()
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (visible.isEmpty()) {
                BasicText(
                    if (records.isEmpty()) "No network requests recorded yet" else "No requests match",
                    Modifier.align(Alignment.Center),
                    style = ConsoleText.Label.copy(color = ConsoleColors.Muted),
                )
            }
            LazyColumn(Modifier.fillMaxSize()) {
                items(visible, key = { it.id }) { record ->
                    NetworkRow(
                        record = record,
                        expanded = record.id in expandedIds,
                        onClick = { store.selectNetworkEntry(record.id) },
                        onToggleExpanded = { store.toggleNetworkExpanded(record.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun NetworkRow(record: NetworkRecord, expanded: Boolean, onClick: () -> Unit, onToggleExpanded: () -> Unit) {
    val entry = record.entry
    val status = record.statusClass()
    val url = splitUrl(entry.url)
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier
                    .weight(1f)
                    .testTag("networkRow")
                    .clickable(onClick = onClick)
                    .padding(start = 8.dp, top = 4.dp, bottom = 4.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BasicText(entry.method, style = ConsoleText.Mono.copy(fontWeight = FontWeight.Bold))
                    if (status == StatusClass.PENDING) Spinner() else StatusText(record)
                    Spacer(Modifier.weight(1f))
                    if (!record.inFlight) BasicText(formatDuration(entry.durationMs), style = ConsoleText.Mono.copy(color = ConsoleColors.Muted))
                    BasicText(formatBytes(entry.responseSizeBytes), style = ConsoleText.Mono.copy(color = ConsoleColors.Muted))
                }
                BasicText(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = ConsoleColors.Muted)) { append(url.origin) }
                        append(url.pathAndQuery)
                    },
                    style = ConsoleText.Mono,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Chevron(expanded, onToggleExpanded)
        }
        if (expanded) RequestBodyPreview(entry.requestBody, onClick)
    }
}

@Composable
private fun Chevron(expanded: Boolean, onToggle: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .testTag("networkRowChevron")
            .semantics { contentDescription = if (expanded) "Collapse request body" else "Expand request body" }
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(12.dp)) {
            rotate(if (expanded) 90f else 0f) {
                val w = size.width
                val h = size.height
                val stroke = 1.8.dp.toPx()
                drawLine(ConsoleColors.Muted, Offset(w * 0.35f, h * 0.15f), Offset(w * 0.7f, h * 0.5f), stroke, StrokeCap.Round)
                drawLine(ConsoleColors.Muted, Offset(w * 0.7f, h * 0.5f), Offset(w * 0.35f, h * 0.85f), stroke, StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun RequestBodyPreview(body: String?, onClick: () -> Unit) {
    val formatted = remember(body) { RequestBodyFormatter.format(body) }
    Box(
        Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, bottom = 6.dp)
            .background(ConsoleColors.Surface, RoundedCornerShape(4.dp))
            .heightIn(max = 240.dp)
            .testTag("networkRowBody")
            .clickable(onClick = onClick)
            .verticalScroll(rememberScrollState())
            .padding(8.dp),
    ) {
        BasicText(
            formatted ?: "No request body",
            style = ConsoleText.Mono.copy(color = if (formatted == null) ConsoleColors.Muted else ConsoleColors.Text),
        )
    }
}

@Composable
private fun StatusText(record: NetworkRecord) {
    val status = record.statusClass()
    val label = when {
        status == StatusClass.FAILED && record.entry.responseCode == 0 -> "ERR"
        record.kind == NetworkKind.WEBSOCKET && record.inFlight -> "LIVE"
        else -> record.entry.responseCode.toString()
    }
    BasicText(label, style = ConsoleText.Mono.copy(color = statusColor(status), fontWeight = FontWeight.Bold))
}

private fun statusColor(status: StatusClass): Color = when (status) {
    StatusClass.SUCCESS -> ConsoleColors.forLevel(com.alpharays.mobiledebugconsole.LogLevel.INFO)
    StatusClass.REDIRECT -> ConsoleColors.forLevel(com.alpharays.mobiledebugconsole.LogLevel.DEBUG)
    StatusClass.CLIENT_ERROR -> ConsoleColors.forLevel(com.alpharays.mobiledebugconsole.LogLevel.WARN)
    StatusClass.SERVER_ERROR, StatusClass.FAILED -> ConsoleColors.Error
    StatusClass.INFORMATIONAL, StatusClass.PENDING -> ConsoleColors.Muted
}

@Composable
private fun Spinner() {
    val transition = rememberInfiniteTransition()
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
    )
    Canvas(Modifier.size(11.dp).testTag("networkSpinner").semantics { contentDescription = "in flight" }) {
        rotate(angle) {
            drawArc(ConsoleColors.Accent, startAngle = 0f, sweepAngle = 270f, useCenter = false, style = Stroke(width = 1.5.dp.toPx()))
        }
    }
}

private enum class DetailSection(val label: String) { OVERVIEW("Overview"), REQUEST("Request"), RESPONSE("Response"), MESSAGES("Messages") }

@Composable
private fun NetworkDetail(record: NetworkRecord, onBack: () -> Unit, modifier: Modifier) {
    val entry = record.entry
    val sections = remember(record.kind) {
        if (record.kind == NetworkKind.WEBSOCKET) DetailSection.entries else DetailSection.entries - DetailSection.MESSAGES
    }
    var section by remember(record.id) { mutableStateOf(DetailSection.OVERVIEW) }
    Column(modifier.testTag("networkDetail")) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            ToolButton("← BACK", testTag = "networkBack", onClick = onBack)
            Spacer(Modifier.weight(1f))
            ToolButton("URL") { copyToClipboard(entry.url) }
            ToolButton("cURL") { copyToClipboard(toCurl(entry)) }
            ToolButton("BODY") { copyToClipboard(entry.responseBody.orEmpty()) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            sections.forEach { s ->
                Tab(s.label, s == section, testTag = "networkSection${s.label}") { section = s }
            }
        }
        Divider()
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp)) {
            when (section) {
                DetailSection.OVERVIEW -> overview(record)
                DetailSection.REQUEST -> {
                    headers(entry.requestHeaders)
                    body("Body", entry.requestBody)
                }
                DetailSection.RESPONSE -> {
                    headers(entry.responseHeaders)
                    body("Body", entry.responseBody)
                }
                DetailSection.MESSAGES -> frames(record)
            }
        }
    }
}

private fun LazyListScope.overview(record: NetworkRecord) {
    val e = record.entry
    val rows = buildList {
        add("URL" to e.url)
        add("Method" to e.method)
        add("Status" to if (record.inFlight && record.kind == NetworkKind.HTTP) "in flight" else e.responseCode.toString())
        if (!record.inFlight) add("Duration" to formatDuration(e.durationMs))
        if (record.attempts > 1) add("Attempts" to record.attempts.toString())
        add("Started" to formatClockTime(e.timestampMillis))
        add("Request size" to formatBytes(e.requestSizeBytes))
        add("Response size" to formatBytes(e.responseSizeBytes))
        e.error?.let { add("Error" to it) }
    }
    items(rows) { (k, v) -> KeyValue(k, v, if (k == "Error") ConsoleColors.Error else ConsoleColors.Text) }
}

private fun LazyListScope.headers(headers: List<HttpHeader>) {
    item { SectionTitle("Headers (${headers.size})") }
    if (headers.isEmpty()) item { Muted("(none)") }
    items(headers) { header ->
        BasicText(
            buildAnnotatedString {
                withStyle(SpanStyle(color = ConsoleColors.Muted)) { append("${header.name}: ") }
                append(header.value)
            },
            style = ConsoleText.Mono,
            modifier = Modifier.padding(vertical = 1.dp),
        )
    }
}

private fun LazyListScope.body(title: String, body: String?) {
    item { SectionTitle(title) }
    if (body.isNullOrEmpty()) {
        item { Muted("(empty)") }
        return
    }
    val (content, marker) = splitTruncation(body)
    val pretty = JsonFormatter.prettyPrintOrNull(content)
        ?: if (marker != null && JsonFormatter.looksLikeJson(content)) JsonFormatter.reindent(content) else content
    items(pretty.lines()) { BasicText(it, style = ConsoleText.Mono) }
    if (marker != null) {
        item {
            BasicText(
                marker,
                Modifier.padding(top = 4.dp).background(ConsoleColors.SurfaceHigh).padding(horizontal = 6.dp, vertical = 2.dp),
                style = ConsoleText.Mono.copy(color = ConsoleColors.forLevel(com.alpharays.mobiledebugconsole.LogLevel.WARN)),
            )
        }
    }
}

private fun LazyListScope.frames(record: NetworkRecord) {
    if (record.frames.isEmpty()) item { Muted("(no messages)") }
    items(record.frames) { frame ->
        val (arrow, color) = when (frame.direction) {
            FrameDirection.SENT -> "→" to ConsoleColors.forLevel(com.alpharays.mobiledebugconsole.LogLevel.DEBUG)
            FrameDirection.RECEIVED -> "←" to ConsoleColors.forLevel(com.alpharays.mobiledebugconsole.LogLevel.INFO)
            FrameDirection.EVENT -> "•" to ConsoleColors.Muted
        }
        BasicText(
            buildAnnotatedString {
                withStyle(SpanStyle(color = ConsoleColors.Muted)) { append(formatClockTime(frame.timestampMillis)) }
                withStyle(SpanStyle(color = color, fontWeight = FontWeight.Bold)) { append(" $arrow ") }
                append(frame.text)
            },
            style = ConsoleText.Mono,
            modifier = Modifier.padding(vertical = 1.dp),
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    BasicText(
        text,
        Modifier.padding(top = 8.dp, bottom = 2.dp),
        style = ConsoleText.Label.copy(color = ConsoleColors.Accent, fontWeight = FontWeight.Bold),
    )
}

@Composable
private fun Muted(text: String) {
    BasicText(text, style = ConsoleText.Mono.copy(color = ConsoleColors.Muted))
}

@Composable
private fun KeyValue(key: String, value: String, valueColor: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
        BasicText(key, Modifier.width(110.dp), style = ConsoleText.Mono.copy(color = ConsoleColors.Muted))
        BasicText(value, Modifier.weight(1f), style = ConsoleText.Mono.copy(color = valueColor))
    }
}
