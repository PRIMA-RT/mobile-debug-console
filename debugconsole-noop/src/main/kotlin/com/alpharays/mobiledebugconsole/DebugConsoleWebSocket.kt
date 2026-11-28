package com.alpharays.mobiledebugconsole

import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString

public class DebugConsoleWebSocketListener(private val delegate: WebSocketListener) : WebSocketListener() {
    override fun onOpen(webSocket: WebSocket, response: Response): Unit = delegate.onOpen(webSocket, response)

    override fun onMessage(webSocket: WebSocket, text: String): Unit = delegate.onMessage(webSocket, text)

    override fun onMessage(webSocket: WebSocket, bytes: ByteString): Unit = delegate.onMessage(webSocket, bytes)

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String): Unit = delegate.onClosing(webSocket, code, reason)

    override fun onClosed(webSocket: WebSocket, code: Int, reason: String): Unit = delegate.onClosed(webSocket, code, reason)

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?): Unit = delegate.onFailure(webSocket, t, response)
}

public object DebugConsoleWebSocket {
    @JvmStatic
    public fun wrap(webSocket: WebSocket): WebSocket = webSocket
}
