package com.alpharays.mobiledebugconsole

import android.app.Application

@Suppress("UNUSED_PARAMETER")
public object DebugConsole {
    public val isInstalled: Boolean get() = false

    @JvmStatic
    public fun install(application: Application) {}

    @JvmStatic
    public fun install(application: Application, config: DebugConsoleConfig) {}

    @JvmStatic
    public fun uninstall() {}

    @JvmStatic
    public fun log(level: LogLevel, tag: String, message: String) {}

    @JvmStatic
    public fun recordNetwork(entry: NetworkEntry) {}

    @JvmStatic
    public fun recordRequestStart(id: String, method: String, url: String, headers: List<HttpHeader>, body: String?) {}

    @JvmStatic
    public fun recordRequestEnd(id: String, statusCode: Int, headers: List<HttpHeader>, body: String?, error: String?) {}

    @JvmStatic
    public fun recordRequestEnd(
        id: String,
        statusCode: Int,
        headers: List<HttpHeader>,
        body: String?,
        responseSizeBytes: Long,
        error: String?,
    ) {}

    @JvmStatic
    public fun show() {}

    @JvmStatic
    public fun hide() {}
}
