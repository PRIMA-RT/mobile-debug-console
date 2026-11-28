package com.alpharays.mobiledebugconsole.internal

import com.alpharays.mobiledebugconsole.HttpHeader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CurlTest {
    @Test
    fun simpleGetOmitsMethodAndBody() {
        val curl = toCurl(networkEntry(url = "https://x.io/a?b=1", requestHeaders = listOf(HttpHeader("Accept", "application/json"))))
        assertEquals("curl 'https://x.io/a?b=1' \\\n  -H 'Accept: application/json'", curl)
    }

    @Test
    fun escapesSingleQuotesAndIncludesBody() {
        val entry = networkEntry(url = "https://x.io/it's", requestBody = """{"name":"O'Brien"}""").copy(method = "POST")
        assertEquals(
            "curl -X POST 'https://x.io/it'\\''s' \\\n  --data-raw '{\"name\":\"O'\\''Brien\"}'",
            toCurl(entry),
        )
    }

    @Test
    fun redactedValuesStayRedacted() {
        val store = newStore()
        store.recordNetwork(
            networkEntry(
                url = "https://x.io/login?token=abc",
                requestHeaders = listOf(HttpHeader("Authorization", "Bearer secret-value")),
                requestBody = """{"password":"hunter2","user":"ann"}""",
            ).copy(method = "POST")
        )
        val curl = toCurl(store.snapshotNetwork().single())
        assertFalse(curl.contains("secret-value") || curl.contains("hunter2") || curl.contains("token=abc"), curl)
        assertTrue(curl.contains("-H 'Authorization: ${Redactor.REDACTED}'"), curl)
        assertTrue(curl.contains("\"password\":\"${Redactor.REDACTED}\""), curl)
    }

    @Test
    fun queryTokensAreRedactedInListDetailAndCurl() {
        val store = newStore()
        val url = "https://api.example.com/does-not-exist?token=abc&Api_Key=k&page=1"
        store.startRequest("r", "GET", url, emptyList(), null)
        store.endRequest("r", 0, emptyList(), null, -1, "Response status code was unacceptable: 404 for $url")
        store.recordNetwork(networkEntry(url = url))
        store.webSocketEnded("ws", "wss://api.example.com/socket?token=abc", "failure", error = "failed wss://api.example.com/socket?token=abc")
        val shown = store.snapshotNetworkRecords()
        val texts = shown.flatMap { listOf(it.entry.url, it.entry.error.orEmpty(), splitUrl(it.entry.url).pathAndQuery, toCurl(it.entry)) }
        texts.forEach { assertFalse(it.contains("abc") || it.contains("=k"), it) }
        assertEquals("/does-not-exist?token=${Redactor.REDACTED}&Api_Key=${Redactor.REDACTED}&page=1", splitUrl(shown[0].entry.url).pathAndQuery)
    }

    @Test
    fun dropsTruncationMarkerAndPlaceholderBodies() {
        val store = newStore(maxBodyChars = 5)
        store.recordNetwork(networkEntry(requestBody = "abcdefghij").copy(method = "POST"))
        assertTrue(toCurl(store.snapshotNetwork().single()).endsWith("--data-raw 'abcde'"))
        val binary = toCurl(networkEntry(requestBody = "[binary image/png]").copy(method = "PUT"))
        assertFalse(binary.contains("--data-raw"), binary)
    }
}

class StatusClassificationTest {
    @Test
    fun classifiesStatusCodes() {
        assertEquals(StatusClass.INFORMATIONAL, statusClassOf(101))
        assertEquals(StatusClass.SUCCESS, statusClassOf(200))
        assertEquals(StatusClass.SUCCESS, statusClassOf(299))
        assertEquals(StatusClass.REDIRECT, statusClassOf(304))
        assertEquals(StatusClass.CLIENT_ERROR, statusClassOf(404))
        assertEquals(StatusClass.SERVER_ERROR, statusClassOf(503))
        assertEquals(StatusClass.FAILED, statusClassOf(0))
        assertEquals(StatusClass.FAILED, statusClassOf(700))
    }

    @Test
    fun errorAndInFlightWinOverCode() {
        assertEquals(StatusClass.FAILED, NetworkRecord(networkEntry().copy(error = "timeout")).statusClass())
        assertEquals(StatusClass.PENDING, NetworkRecord(networkEntry().copy(responseCode = 0), inFlight = true).statusClass())
    }

    @Test
    fun statusChipsAndUrlSearchFilter() {
        val records = listOf(200, 404, 500, 302).map { NetworkRecord(networkEntry(url = "https://api.io/$it").copy(responseCode = it)) } +
            NetworkRecord(networkEntry(url = "https://cdn.io/x").copy(responseCode = 0, error = "offline"))
        fun codes(filter: NetworkFilter) = filter.apply(records).map { it.entry.url.substringAfterLast('/') }
        assertEquals(5, NetworkFilter().apply(records).size)
        assertEquals(listOf("404", "500", "x"), codes(NetworkFilter(status = StatusFilter.ERRORS)))
        assertEquals(listOf("404"), codes(NetworkFilter(status = StatusFilter.CLIENT_ERRORS)))
        assertEquals(listOf("500"), codes(NetworkFilter(status = StatusFilter.SERVER_ERRORS)))
        assertEquals(listOf("x"), codes(NetworkFilter(query = "CDN")))
        assertEquals(listOf("404"), codes(NetworkFilter(query = "api", status = StatusFilter.CLIENT_ERRORS)))
    }

    @Test
    fun urlAndSizeFormatting() {
        assertEquals(UrlParts("https://x.io:8080", "/a/b?c=1"), splitUrl("https://x.io:8080/a/b?c=1"))
        assertEquals(UrlParts("https://x.io", "/"), splitUrl("https://x.io"))
        assertEquals("512 B", formatBytes(512))
        assertEquals("1.5 KB", formatBytes(1536))
        assertEquals("2.0 MB", formatBytes(2L * 1024 * 1024))
        assertEquals("250 ms", formatDuration(250))
        assertEquals("1.3 s", formatDuration(1250))
    }
}

class InFlightTest {
    private var now = 0L
    private fun store(maxNetwork: Int = 100, maxBodyChars: Int = 1000) =
        newStore(maxNetwork = maxNetwork, maxBodyChars = maxBodyChars, clock = { now })

    @Test
    fun startThenEndMergesIntoOneRedactedEntry() {
        val store = store(maxBodyChars = 30)
        now = 100
        store.startRequest("r1", "POST", "https://x.io/login?api_token=t", listOf(HttpHeader("Authorization", "Bearer t")), """{"password":"p"}""")
        val pending = store.snapshotNetworkRecords().single()
        assertTrue(pending.inFlight)
        assertEquals(StatusClass.PENDING, pending.statusClass())
        assertEquals("https://x.io/login?api_token=${Redactor.REDACTED}", pending.entry.url)
        assertEquals(Redactor.REDACTED, pending.entry.requestHeaders.single().value)

        now = 350
        store.endRequest("r1", 201, listOf(HttpHeader("Set-Cookie", "s=1")), """{"token":"abc","data":"${"z".repeat(40)}"}""", -1, null)
        val done = store.snapshotNetworkRecords().single()
        assertFalse(done.inFlight)
        assertEquals(201, done.entry.responseCode)
        assertEquals(250, done.entry.durationMs)
        assertEquals(Redactor.REDACTED, done.entry.responseHeaders.single().value)
        assertTrue(done.entry.responseBody!!.startsWith("""{"token":"${Redactor.REDACTED}""""))
        assertTrue(done.entry.responseBody!!.contains("[truncated"))
        assertEquals(65, done.entry.responseSizeBytes)
        assertEquals(0, store.inFlightKeyCount())
    }

    @Test
    fun repeatedStartWhileInFlightUpdatesTheSameRow() {
        val store = store()
        now = 100
        store.startRequest("r1", "GET", "https://x.io/a?token=old", listOf(HttpHeader("Authorization", "Bearer old")), null)
        now = 400
        store.startRequest("r1", "GET", "https://x.io/b", listOf(HttpHeader("X-Attempt", "2")), null)
        val retried = store.snapshotNetworkRecords().single()
        assertTrue(retried.inFlight)
        assertEquals(2, retried.attempts)
        assertEquals("https://x.io/b", retried.entry.url)
        assertEquals(listOf(HttpHeader("X-Attempt", "2")), retried.entry.requestHeaders)
        assertEquals(100, retried.entry.timestampMillis)

        now = 700
        store.endRequest("r1", 200, emptyList(), null, -1, null)
        val done = store.snapshotNetworkRecords().single()
        assertFalse(done.inFlight)
        assertEquals(600, done.entry.durationMs)
        assertEquals(retried.id, done.id)
        assertEquals(0, store.inFlightKeyCount())
    }

    @Test
    fun startAfterEndWithSameKeyStartsANewRow() {
        val store = store()
        store.startRequest("r1", "GET", "https://x.io/a", emptyList(), null)
        store.endRequest("r1", 401, emptyList(), null, -1, null)
        store.startRequest("r1", "GET", "https://x.io/a", emptyList(), null)
        val records = store.snapshotNetworkRecords()
        assertEquals(listOf(false, true), records.map { it.inFlight })
        assertEquals(listOf(1, 1), records.map { it.attempts })
        store.endRequest("r1", 200, emptyList(), null, -1, null)
        assertEquals(listOf(401, 200), store.snapshotNetwork().map { it.responseCode })
    }

    @Test
    fun retryOfEvictedStartBeginsANewRow() {
        val store = store(maxNetwork = 1)
        store.startRequest("r1", "GET", "https://x.io/a", emptyList(), null)
        store.startRequest("r2", "GET", "https://x.io/b", emptyList(), null)
        store.startRequest("r1", "GET", "https://x.io/a", emptyList(), null)
        assertEquals(listOf("https://x.io/a"), store.snapshotNetwork().map { it.url })
        assertEquals(1, store.snapshotNetworkRecords().single().attempts)
    }

    @Test
    fun explicitSizeAndErrorAreKept() {
        val store = store()
        store.startRequest("r1", "GET", "https://x.io", emptyList(), null)
        store.endRequest("r1", 0, emptyList(), null, 1234, "timed out")
        val record = store.snapshotNetworkRecords().single()
        assertEquals(1234, record.entry.responseSizeBytes)
        assertEquals(StatusClass.FAILED, record.statusClass())
    }

    @Test
    fun unknownOrRepeatedEndIsIgnored() {
        val store = store()
        store.endRequest("missing", 200, emptyList(), null, -1, null)
        assertTrue(store.snapshotNetworkRecords().isEmpty())
        store.startRequest("r1", "GET", "https://x.io", emptyList(), null)
        store.endRequest("r1", 200, emptyList(), null, -1, null)
        store.endRequest("r1", 500, emptyList(), null, -1, null)
        assertEquals(200, store.snapshotNetworkRecords().single().entry.responseCode)
    }

    @Test
    fun evictedInFlightEntryIsDroppedAndItsKeyForgotten() {
        val store = store(maxNetwork = 2)
        store.startRequest("a", "GET", "https://x.io/a", emptyList(), null)
        store.startRequest("b", "GET", "https://x.io/b", emptyList(), null)
        store.startRequest("c", "GET", "https://x.io/c", emptyList(), null)
        assertEquals(listOf("https://x.io/b", "https://x.io/c"), store.snapshotNetwork().map { it.url })
        assertEquals(2, store.inFlightKeyCount())

        store.endRequest("a", 200, emptyList(), null, -1, null)
        assertEquals(listOf(true, true), store.snapshotNetworkRecords().map { it.inFlight })
        store.endRequest("c", 404, emptyList(), null, -1, null)
        assertEquals(listOf(0, 404), store.snapshotNetwork().map { it.responseCode })
    }

    @Test
    fun clearForgetsInFlightKeys() {
        val store = store()
        store.startRequest("a", "GET", "https://x.io/a", emptyList(), null)
        store.clear()
        store.endRequest("a", 200, emptyList(), null, -1, null)
        assertTrue(store.snapshotNetworkRecords().isEmpty())
        assertEquals(0, store.inFlightKeyCount())
    }

    @Test
    fun webSocketFramesAccumulateOnOneEntry() {
        val store = store()
        now = 10
        store.webSocketFrame("ws1", "wss://x.io/socket", FrameDirection.SENT, "hello")
        store.webSocketOpened("ws1", "wss://x.io/socket", emptyList(), 101, listOf(HttpHeader("Cookie", "c")))
        store.webSocketFrame("ws1", "wss://x.io/socket", FrameDirection.RECEIVED, "x".repeat(3000))
        now = 60
        store.webSocketEnded("ws1", "wss://x.io/socket", "closed 1000", error = null)
        val ws = store.snapshotNetworkRecords().single()
        assertEquals(NetworkKind.WEBSOCKET, ws.kind)
        assertFalse(ws.inFlight)
        assertEquals(101, ws.entry.responseCode)
        assertEquals(Redactor.REDACTED, ws.entry.responseHeaders.single().value)
        assertEquals(listOf(FrameDirection.SENT, FrameDirection.RECEIVED, FrameDirection.EVENT), ws.frames.map { it.direction })
        assertEquals(2001, ws.frames[1].text.length)
        assertEquals(5L, ws.entry.requestSizeBytes)
        assertEquals(3000L, ws.entry.responseSizeBytes)
        assertEquals(50L, ws.entry.durationMs)
    }
}

class JsonFormatterTest {
    @Test
    fun prettyPrintsValidJson() {
        val pretty = JsonFormatter.prettyPrintOrNull("""{"a":1,"b":[true,null,{}],"c":{"d":"x, {y}: \"z\""},"e":[]}""")
        assertEquals(
            """
            {
              "a": 1,
              "b": [
                true,
                null,
                {}
              ],
              "c": {
                "d": "x, {y}: \"z\""
              },
              "e": []
            }
            """.trimIndent(),
            pretty,
        )
    }

    @Test
    fun rejectsMalformedInput() {
        listOf(
            "", "{", "[1,2", """{"a":}""", """{"a" 1}""", """{a:1}""", "[1,]", """{"a":1}}""", "nul", "01",
            """{"a":"unterminated}""", "[1 2]", "plain text", """{"a":1} trailing""",
        ).forEach { input ->
            assertFalse(JsonFormatter.isValid(input), "should be invalid: $input")
            assertNull(JsonFormatter.prettyPrintOrNull(input), input)
        }
        assertTrue(JsonFormatter.isValid(""" [ -1.5e3 , "a\u00e9\n" ] """))
    }

    @Test
    fun reindentNeverThrowsAndKeepsContentOnTruncatedJson() {
        listOf("""{"a":[1,{"b":"c""", "}}]]", """{"s":"\""", "{{{{", "\"").forEach { input ->
            val out = JsonFormatter.reindent(input)
            assertEquals(input.filterNot { it.isWhitespace() }, out.filterNot { it.isWhitespace() }, input)
        }
    }
}

class RequestBodyFormatterTest {
    @Test
    fun graphQlShowsUnescapedQueryThenPrettyVariables() {
        val body = """{"operationName":"Accounts","query":"query Accounts(${'$'}limit: Int) {\n  actor {\n    accounts(limit: ${'$'}limit) { id \"name\" }\n  }\n}\n","variables":{"limit":10,"filter":{"q":"a\tb"}}}"""
        assertEquals(
            """
            operationName: Accounts

            query Accounts(${'$'}limit: Int) {
              actor {
                accounts(limit: ${'$'}limit) { id "name" }
              }
            }

            variables:
            {
              "limit": 10,
              "filter": {
                "q": "a\tb"
              }
            }
            """.trimIndent(),
            RequestBodyFormatter.format(body),
        )
    }

    @Test
    fun graphQlWithoutVariablesShowsOnlyQuery() {
        assertEquals("{ viewer { id } }", RequestBodyFormatter.format("""{"query":"{ viewer { id } }","variables":null}"""))
        assertEquals("mutation { a }", RequestBodyFormatter.format("""{"query":"mutation { a }","variables":{}}"""))
        assertEquals("é ✓", RequestBodyFormatter.format("""{"query":"é ✓"}"""))
    }

    @Test
    fun nonGraphQlJsonIsPrettyPrinted() {
        assertEquals("{\n  \"user\": \"ann\",\n  \"tags\": [\n    1,\n    2\n  ]\n}", RequestBodyFormatter.format("""{"user":"ann","tags":[1,2]}"""))
        assertEquals("{\n  \"query\": 5\n}", RequestBodyFormatter.format("""{"query":5}"""))
    }

    @Test
    fun invalidJsonAndPlainTextAreShownRaw() {
        assertEquals("""{"query":"unterminated""", RequestBodyFormatter.format("""{"query":"unterminated"""))
        assertEquals("a=1&b=2", RequestBodyFormatter.format("a=1&b=2"))
    }

    @Test
    fun emptyBodyIsNull() {
        assertNull(RequestBodyFormatter.format(null))
        assertNull(RequestBodyFormatter.format(""))
        assertNull(RequestBodyFormatter.format("   "))
    }

    @Test
    fun keepsTruncationMarker() {
        val store = newStore(maxBodyChars = 20)
        store.recordNetwork(networkEntry(requestBody = """{"query":"query { a b c d e f }"}""").copy(method = "POST"))
        val formatted = RequestBodyFormatter.format(store.snapshotNetwork().single().requestBody)!!
        assertTrue(formatted.startsWith("""{"query":"query { a """), formatted)
        assertTrue(formatted.endsWith("[truncated 13 chars]"), formatted)
    }

    @Test
    fun expandedRowsAreDroppedOnEvictionAndClear() {
        val store = newStore(maxNetwork = 2)
        repeat(2) { store.recordNetwork(networkEntry(url = "https://x/$it")) }
        val (first, second) = store.snapshotNetworkRecords().map { it.id }
        store.toggleNetworkExpanded(first)
        store.toggleNetworkExpanded(second)
        assertEquals(setOf(first, second), store.expandedNetworkIds.value)
        store.recordNetwork(networkEntry(url = "https://x/2"))
        assertEquals(setOf(second), store.expandedNetworkIds.value)
        store.toggleNetworkExpanded(second)
        assertTrue(store.expandedNetworkIds.value.isEmpty())
        store.toggleNetworkExpanded(second)
        store.clear()
        assertTrue(store.expandedNetworkIds.value.isEmpty())
    }
}
