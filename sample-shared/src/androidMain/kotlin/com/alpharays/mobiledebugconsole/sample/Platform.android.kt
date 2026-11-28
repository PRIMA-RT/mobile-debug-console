package com.alpharays.mobiledebugconsole.sample

import android.content.Intent
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.alpharays.mobiledebugconsole.DebugConsoleInterceptor
import com.alpharays.mobiledebugconsole.LogLevel
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp

internal actual val platformName: String = "Android"

internal actual val httpbinBase: String = "http://httpbin.org"

internal actual fun platformLog(level: LogLevel, tag: String, message: String) {
    when (level) {
        LogLevel.VERBOSE -> Log.v(tag, message)
        LogLevel.DEBUG -> Log.d(tag, message)
        LogLevel.INFO -> Log.i(tag, message)
        LogLevel.WARN -> Log.w(tag, message)
        LogLevel.ERROR -> Log.e(tag, message)
        LogLevel.ASSERT -> Log.wtf(tag, message)
    }
}

internal actual fun writeStderr(message: String) = System.err.println(message)

internal actual fun createHttpClient(): HttpClient = HttpClient(OkHttp) {
    engine { addInterceptor(DebugConsoleInterceptor()) }
}

@Composable
internal actual fun PlatformActions() {
    val context = LocalContext.current
    SampleButton("Open second Activity", "openSecondActivity") {
        context.startActivity(Intent().setClassName(context, "com.alpharays.mobiledebugconsole.sample.SecondActivity"))
    }
}
