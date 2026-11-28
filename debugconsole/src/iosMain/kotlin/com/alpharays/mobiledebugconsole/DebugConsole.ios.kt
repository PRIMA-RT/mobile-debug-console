package com.alpharays.mobiledebugconsole

import com.alpharays.mobiledebugconsole.internal.DebugConsoleCore
import com.alpharays.mobiledebugconsole.internal.OverlayWindowController
import com.alpharays.mobiledebugconsole.internal.StdioCapture

public actual object DebugConsole {
    private var overlay: OverlayWindowController? = null
    private var stdio: StdioCapture? = null

    public actual val isInstalled: Boolean get() = DebugConsoleCore.isInstalled

    public fun install() {
        install(DebugConsoleConfig())
    }

    /** Must be called on the main thread, e.g. from `application(_:didFinishLaunchingWithOptions:)`. */
    public fun install(config: DebugConsoleConfig) {
        if (isInstalled) return
        val store = DebugConsoleCore.start(config)
        val scope = DebugConsoleCore.scope!!
        if (config.captureSystemOutput) {
            stdio = StdioCapture(store).also { it.start() }
        }
        overlay = OverlayWindowController(store, scope).also { it.attach() }
    }

    public actual fun uninstall() {
        overlay?.detach()
        overlay = null
        stdio?.stop()
        stdio = null
        DebugConsoleCore.stop()
    }

    public actual fun log(level: LogLevel, tag: String, message: String) {
        DebugConsoleCore.log(level, tag, message)
    }

    public actual fun recordNetwork(entry: NetworkEntry) {
        DebugConsoleCore.recordNetwork(entry)
    }

    public actual fun recordRequestStart(id: String, method: String, url: String, headers: List<HttpHeader>, body: String?) {
        DebugConsoleCore.startRequest(id, method, url, headers, body)
    }

    public actual fun recordRequestEnd(id: String, statusCode: Int, headers: List<HttpHeader>, body: String?, error: String?) {
        DebugConsoleCore.endRequest(id, statusCode, headers, body, -1, error)
    }

    public actual fun recordRequestEnd(
        id: String,
        statusCode: Int,
        headers: List<HttpHeader>,
        body: String?,
        responseSizeBytes: Long,
        error: String?,
    ) {
        DebugConsoleCore.endRequest(id, statusCode, headers, body, responseSizeBytes, error)
    }

    public actual fun show() {
        DebugConsoleCore.setPanelOpen(true)
    }

    public actual fun hide() {
        DebugConsoleCore.setPanelOpen(false)
    }
}
