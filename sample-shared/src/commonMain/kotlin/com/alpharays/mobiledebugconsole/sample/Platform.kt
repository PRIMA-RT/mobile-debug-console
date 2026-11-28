package com.alpharays.mobiledebugconsole.sample

import androidx.compose.runtime.Composable
import com.alpharays.mobiledebugconsole.LogLevel
import io.ktor.client.HttpClient

internal expect val platformName: String

/** Android talks to httpbin over http:// because the emulator can't validate httpbin's TLS chain behind the gateway. */
internal expect val httpbinBase: String

internal expect fun platformLog(level: LogLevel, tag: String, message: String)

internal expect fun writeStderr(message: String)

/** Records requests exactly once per platform: OkHttp interceptor on Android, a Ktor plugin on iOS. */
internal expect fun createHttpClient(): HttpClient

@Composable
internal expect fun PlatformActions()
