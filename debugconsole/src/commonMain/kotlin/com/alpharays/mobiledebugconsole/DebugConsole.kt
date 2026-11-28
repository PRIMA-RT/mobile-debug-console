package com.alpharays.mobiledebugconsole

/** Platform entry points add `install(...)`. Call install/show/hide on the main thread; recording is thread-safe. */
public expect object DebugConsole {
    public val isInstalled: Boolean

    public fun uninstall()

    public fun log(level: LogLevel, tag: String, message: String)

    public fun recordNetwork(entry: NetworkEntry)

    /**
     * Records an in-flight request; finish it with [recordRequestEnd] using the same [id]. Starting the same [id] again
     * before it ends (a retry) updates that row; starting it after it ended adds a new row.
     */
    public fun recordRequestStart(id: String, method: String, url: String, headers: List<HttpHeader>, body: String?)

    /** Response size is taken from [body]. Use [statusCode] 0 with a non-null [error] for transport failures. */
    public fun recordRequestEnd(id: String, statusCode: Int, headers: List<HttpHeader>, body: String?, error: String?)

    public fun recordRequestEnd(
        id: String,
        statusCode: Int,
        headers: List<HttpHeader>,
        body: String?,
        responseSizeBytes: Long,
        error: String?,
    )

    public fun show()

    public fun hide()
}
