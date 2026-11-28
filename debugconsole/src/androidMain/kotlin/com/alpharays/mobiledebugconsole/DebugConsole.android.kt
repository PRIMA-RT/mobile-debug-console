package com.alpharays.mobiledebugconsole

import android.app.Application
import com.alpharays.mobiledebugconsole.internal.AndroidContext
import com.alpharays.mobiledebugconsole.internal.DebugConsoleCore
import com.alpharays.mobiledebugconsole.internal.LogcatCapture
import com.alpharays.mobiledebugconsole.internal.OverlayInstaller

public actual object DebugConsole {
    private var overlay: OverlayInstaller? = null
    private var logcat: LogcatCapture? = null

    public actual val isInstalled: Boolean get() = DebugConsoleCore.isInstalled

    @JvmStatic
    public fun install(application: Application) {
        install(application, DebugConsoleConfig())
    }

    @JvmStatic
    public fun install(application: Application, config: DebugConsoleConfig) {
        if (isInstalled) return
        AndroidContext.application = application
        val store = DebugConsoleCore.start(config)
        val scope = DebugConsoleCore.scope!!
        if (config.captureSystemOutput) {
            logcat = LogcatCapture(store).also { it.start(scope) }
        }
        overlay = OverlayInstaller(application, store).also { it.install() }
    }

    @JvmStatic
    public actual fun uninstall() {
        overlay?.uninstall()
        overlay = null
        logcat?.stop()
        logcat = null
        DebugConsoleCore.stop()
    }

    @JvmStatic
    public actual fun log(level: LogLevel, tag: String, message: String) {
        DebugConsoleCore.log(level, tag, message)
    }

    @JvmStatic
    public actual fun recordNetwork(entry: NetworkEntry) {
        DebugConsoleCore.recordNetwork(entry)
    }

    @JvmStatic
    public actual fun recordRequestStart(id: String, method: String, url: String, headers: List<HttpHeader>, body: String?) {
        DebugConsoleCore.startRequest(id, method, url, headers, body)
    }

    @JvmStatic
    public actual fun recordRequestEnd(id: String, statusCode: Int, headers: List<HttpHeader>, body: String?, error: String?) {
        DebugConsoleCore.endRequest(id, statusCode, headers, body, -1, error)
    }

    @JvmStatic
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

    @JvmStatic
    public actual fun show() {
        DebugConsoleCore.setPanelOpen(true)
    }

    @JvmStatic
    public actual fun hide() {
        DebugConsoleCore.setPanelOpen(false)
    }
}
