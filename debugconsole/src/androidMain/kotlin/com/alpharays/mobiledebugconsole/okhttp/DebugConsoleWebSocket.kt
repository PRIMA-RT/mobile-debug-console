package com.alpharays.mobiledebugconsole

import com.alpharays.mobiledebugconsole.internal.DebugConsoleCore
import com.alpharays.mobiledebugconsole.internal.FrameDirection
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString

/** Wraps [delegate] and records the socket's lifecycle and received frames in the Network tab. */
public class DebugConsoleWebSocketListener(private val delegate: WebSocketListener) : WebSocketListener() {
    override fun onOpen(webSocket: WebSocket, response: Response) {
        DebugConsoleCore.store?.webSocketOpened(
            webSocket.key(), webSocket.url(), webSocket.request().headers.toHttpHeaders(), response.code, response.headers.toHttpHeaders(),
        )
        webSocket.event("open ${response.code}")
        delegate.onOpen(webSocket, response)
    }

    override fun onMessage(webSocket: WebSocket, text: String) {
        webSocket.frame(FrameDirection.RECEIVED, text)
        delegate.onMessage(webSocket, text)
    }

    override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
        webSocket.frame(FrameDirection.RECEIVED, "[binary ${bytes.size} bytes]")
        delegate.onMessage(webSocket, bytes)
    }

    override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
        webSocket.event("closing $code $reason".trimEnd())
        delegate.onClosing(webSocket, code, reason)
    }

    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
        DebugConsoleCore.store?.webSocketEnded(webSocket.key(), webSocket.url(), "closed $code $reason".trimEnd(), error = null)
        delegate.onClosed(webSocket, code, reason)
    }

    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
        DebugConsoleCore.store?.webSocketEnded(webSocket.key(), webSocket.url(), "failure", error = t.toString())
        delegate.onFailure(webSocket, t, response)
    }
}

public object DebugConsoleWebSocket {
    /** Returns a [WebSocket] that also records outgoing frames; pair it with [DebugConsoleWebSocketListener]. */
    @JvmStatic
    public fun wrap(webSocket: WebSocket): WebSocket = if (webSocket is RecordingWebSocket) webSocket else RecordingWebSocket(webSocket)
}

private class RecordingWebSocket(private val inner: WebSocket) : WebSocket by inner {
    override fun send(text: String): Boolean = inner.send(text).also { if (it) inner.frame(FrameDirection.SENT, text) }

    override fun send(bytes: ByteString): Boolean =
        inner.send(bytes).also { if (it) inner.frame(FrameDirection.SENT, "[binary ${bytes.size} bytes]") }

    override fun close(code: Int, reason: String?): Boolean =
        inner.close(code, reason).also { inner.event("close requested $code ${reason.orEmpty()}".trimEnd()) }
}

// Keyed by the real socket instance so the listener and the wrapper land on the same entry.
private fun WebSocket.key(): String = "ws-" + System.identityHashCode(this)

private fun WebSocket.url(): String = request().url.toString()

private fun WebSocket.frame(direction: FrameDirection, text: String) {
    DebugConsoleCore.store?.webSocketFrame(key(), url(), direction, text)
}

private fun WebSocket.event(text: String) = frame(FrameDirection.EVENT, text)
