package com.alpharays.mobiledebugconsole.internal

import com.alpharays.mobiledebugconsole.DebugConsoleConfig
import com.alpharays.mobiledebugconsole.HttpHeader
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RedactorTest {
    private val redactor = Redactor(DebugConsoleConfig.DEFAULT_REDACTED_HEADERS, DebugConsoleConfig.DEFAULT_REDACTED_BODY_KEYS)
    private val r = Redactor.REDACTED

    @Test
    fun redactsDefaultHeadersCaseInsensitively() {
        val headers = listOf(
            HttpHeader("authorization", "Bearer abc"),
            HttpHeader("COOKIE", "a=b"),
            HttpHeader("Set-Cookie", "s=1"),
            HttpHeader("x-api-key", "k"),
            HttpHeader("Api-Key", "k2"),
            HttpHeader("Content-Type", "application/json"),
        )
        val result = redactor.redactHeaders(headers).map { it.value }
        assertEquals(listOf(r, r, r, r, r, "application/json"), result)
    }

    @Test
    fun redactsJsonFieldsMatchingKeywords() {
        val body = """{"user":"ann","accessToken":"abc","Password": "p@ss","nested":{"client_secret":123,"ok":true},"list":[{"refresh_token":null}]}"""
        val result = redactor.redactBody(body)!!
        assertEquals(
            """{"user":"ann","accessToken":"$r","Password": "$r","nested":{"client_secret":"$r","ok":true},"list":[{"refresh_token":"$r"}]}""",
            result,
        )
    }

    @Test
    fun handlesEscapedQuotesInJsonValues() {
        val body = """{"token":"a\"b","msg":"say \"token\": hi"}"""
        assertEquals("""{"token":"$r","msg":"say \"token\": hi"}""", redactor.redactBody(body))
    }

    @Test
    fun redactsFormBodiesAndQueryParams() {
        assertEquals("user=ann&password=$r", redactor.redactBody("user=ann&password=hunter2"))
        assertEquals("https://x.io/a?id=1&api_token=$r#f", redactor.redactUrl("https://x.io/a?id=1&api_token=abc#f"))
        assertEquals("https://x.io/a", redactor.redactUrl("https://x.io/a"))
    }

    @Test
    fun redactsQueryAndFragmentParamsCaseInsensitively() {
        assertEquals("https://api.example.com/does-not-exist?token=$r", redactor.redactUrl("https://api.example.com/does-not-exist?token=abc"))
        assertEquals(
            "https://x.io/p?Api_Key=$r&page=2&PASSWORD=$r;client_secret=$r&q=ok",
            redactor.redactUrl("https://x.io/p?Api_Key=k1&page=2&PASSWORD=pw;client_secret=s&q=ok"),
        )
        assertEquals("app://cb#access_token=$r&state=xyz", redactor.redactUrl("app://cb#access_token=t0k&state=xyz"))
        assertEquals("https://x.io/a?token=$r", redactor.redactUrl("https://x.io/a?token="))
        assertEquals("https://x.io/token/abc?id=1", redactor.redactUrl("https://x.io/token/abc?id=1"))
    }

    @Test
    fun redactsUrlsEmbeddedInErrorsHeadersAndBodies() {
        val error = "Request failed: https://api.io/x?token=abc (404). Retry https://api.io/y?apikey=k."
        // The trailing period is indistinguishable from the URL, so it is redacted along with the value.
        assertEquals("Request failed: https://api.io/x?token=$r (404). Retry https://api.io/y?apikey=$r", redactor.redactUrlsInText(error))
        assertEquals(
            "https://api.io/next?signature=$r",
            redactor.redactHeaders(listOf(HttpHeader("Location", "https://api.io/next?signature=s1"))).single().value,
        )
        assertEquals(
            """{"next":"https://api.io/p?page=2&token=$r","n":1}""",
            redactor.redactBody("""{"next":"https://api.io/p?page=2&token=abc","n":1}"""),
        )
    }

    @Test
    fun isConfigurable() {
        val custom = Redactor(listOf("X-Custom"), listOf("ssn"))
        assertEquals(r, custom.redactHeaders(listOf(HttpHeader("x-custom", "v"))).single().value)
        assertEquals("Bearer t", custom.redactHeaders(listOf(HttpHeader("Authorization", "Bearer t"))).single().value)
        assertEquals("""{"ssn":"$r","token":"t"}""", custom.redactBody("""{"ssn":"123","token":"t"}"""))
    }

    @Test
    fun storeRedactsAndTruncatesNetworkEntries() {
        val store = newStore(maxBodyChars = 40)
        store.recordNetwork(
            networkEntry(
                url = "https://x.io?token=abc",
                requestHeaders = listOf(HttpHeader("Authorization", "Bearer abc")),
                responseBody = """{"password":"x","data":"${"y".repeat(50)}"}""",
            )
        )
        val stored = store.snapshotNetwork().single()
        assertEquals("https://x.io?token=$r", stored.url)
        assertEquals(r, stored.requestHeaders.single().value)
        assertTrue(stored.responseBody!!.startsWith("""{"password":"$r""""))
        assertTrue(stored.responseBody!!.contains("[truncated"))
    }
}
