package com.alpharays.mobiledebugconsole.internal

import com.alpharays.mobiledebugconsole.DebugConsoleConfig
import com.alpharays.mobiledebugconsole.HttpHeader
import com.alpharays.mobiledebugconsole.LogLevel
import com.alpharays.mobiledebugconsole.LogSource
import com.alpharays.mobiledebugconsole.NetworkEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

internal const val INTERNAL_TAG = "DebugConsoleInternal"

internal object DebugConsoleCore {
    var store: DebugConsoleStore? = null
        private set
    var config: DebugConsoleConfig = DebugConsoleConfig()
        private set
    var scope: CoroutineScope? = null
        private set

    val isInstalled: Boolean get() = store != null

    fun start(config: DebugConsoleConfig): DebugConsoleStore {
        store?.let { return it }
        val redactor = Redactor(config.redactedHeaders, config.redactedBodyKeys)
        val newStore = DebugConsoleStore(config.maxLogEntries, config.maxNetworkEntries, redactor, config.maxBodyChars)
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        newStore.startPublishing(newScope)
        this.config = config
        this.scope = newScope
        this.store = newStore
        return newStore
    }

    fun stop() {
        scope?.cancel()
        scope = null
        store = null
    }

    fun log(level: LogLevel, tag: String, message: String) {
        store?.appendLog(level, tag, message, LogSource.API)
    }

    fun recordNetwork(entry: NetworkEntry) {
        store?.recordNetwork(entry)
    }

    fun startRequest(key: String, method: String, url: String, headers: List<HttpHeader>, body: String?) {
        store?.startRequest(key, method, url, headers, body)
    }

    fun endRequest(key: String, statusCode: Int, headers: List<HttpHeader>, body: String?, responseSizeBytes: Long, error: String?) {
        store?.endRequest(key, statusCode, headers, body, responseSizeBytes, error)
    }

    fun setPanelOpen(open: Boolean) {
        store?.setPanelOpen(open)
    }
}
