package com.alpharays.mobiledebugconsole.sample

import com.alpharays.mobiledebugconsole.DebugConsole
import com.alpharays.mobiledebugconsole.HttpHeader
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal class SampleRequests(private val client: HttpClient, private val scope: CoroutineScope) {
    fun get200() = get("$httpbinBase/get")
    fun get404() = get("$httpbinBase/status/404")
    fun tokenQuery() = get("$httpbinBase/get?token=abc123&page=1")
    fun invalidHost() = get("https://does-not-exist.invalid/ping")

    fun loginWithPassword() = post(
        "$httpbinBase/post",
        """{"user":"ann","password":"hunter2","remember":true}""",
        authorization = "Bearer sample-token",
    )

    fun graphQlPair() {
        val url = "$httpbinBase/anything/graphql"
        post(url, """{"query":"query Accounts(${'$'}limit: Int) {\n  actor {\n    accounts(limit: ${'$'}limit) { id name }\n  }\n}","variables":{"limit":10}}""")
        post(url, """{"operationName":"Mute","query":"mutation Mute(${'$'}id: ID!, ${'$'}token: String!) {\n  mute(id: ${'$'}id, token: ${'$'}token) { ok }\n}","variables":{"id":"42","token":"abc"}}""")
    }

    fun all() {
        get200(); get404(); loginWithPassword(); graphQlPair(); invalidHost(); tokenQuery()
    }

    private fun get(url: String) = run("GET", url) { client.get(url) }

    private fun post(url: String, json: String, authorization: String? = null) = run("POST", url) {
        client.post(url) {
            contentType(ContentType.Application.Json)
            authorization?.let { header("Authorization", it) }
            setBody(json)
        }
    }

    private fun run(method: String, url: String, block: suspend () -> HttpResponse) {
        scope.launch {
            runCatching { block() }
                .onSuccess { println("$method ${url.substringBefore('?')} -> ${it.status.value} (${it.bodyAsText().length} chars)") }
                .onFailure { println("$method ${url.substringBefore('?')} failed: ${it.message}") }
        }
    }
}

/** Deterministic, offline rows (one left in flight) for the UI tests. */
internal object SimulatedRequests {
    fun record(scope: CoroutineScope) {
        val auth = listOf(HttpHeader("Authorization", "Bearer abc"), HttpHeader("Accept", "application/json"))
        DebugConsole.recordRequestStart("sim-users", "GET", "https://api.example.com/v1/users?api_token=abc", auth, null)
        DebugConsole.recordRequestStart("sim-login", "POST", "https://api.example.com/v1/login", auth, """{"user":"ann","password":"hunter2"}""")
        DebugConsole.recordRequestStart("sim-slow", "GET", "https://api.example.com/v1/slow", emptyList(), null)
        val graphql = "https://api.example.com/graphql"
        DebugConsole.recordRequestStart(
            "sim-gql-accounts", "POST", graphql, auth,
            """{"query":"query Accounts {\n  actor {\n    accounts { id name }\n  }\n}","variables":{"limit":10}}""",
        )
        DebugConsole.recordRequestStart(
            "sim-gql-mute", "POST", graphql, auth,
            """{"operationName":"Mute","query":"mutation Mute(${'$'}id: ID!) {\n  mute(id: ${'$'}id) { ok }\n}","variables":{"id":"42","token":"abc"}}""",
        )
        scope.launch {
            delay(800)
            DebugConsole.recordRequestEnd(
                "sim-users", 200, listOf(HttpHeader("Content-Type", "application/json")),
                """{"users":[{"id":1,"name":"Ann"},{"id":2,"name":"Bo"}],"next":null}""", null,
            )
            listOf("sim-gql-accounts", "sim-gql-mute").forEach { DebugConsole.recordRequestEnd(it, 200, emptyList(), """{"data":{}}""", null) }
            DebugConsole.recordRequestEnd("sim-login", 401, listOf(HttpHeader("Set-Cookie", "s=1")), """{"error":"bad credentials"}""", null)
        }
    }
}
