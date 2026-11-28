package com.alpharays.mobiledebugconsole.sample

import androidx.compose.runtime.Composable
import com.alpharays.mobiledebugconsole.LogLevel
import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSLog
import platform.UIKit.UIAlertAction
import platform.UIKit.UIAlertActionStyleDefault
import platform.UIKit.UIAlertController
import platform.UIKit.UIAlertControllerStyleAlert
import platform.UIKit.UIApplication
import platform.UIKit.UIWindowScene
import platform.posix.fputs
import platform.posix.stderr

internal actual val platformName: String = "iOS"

internal actual val httpbinBase: String = "https://httpbin.org"

internal actual fun platformLog(level: LogLevel, tag: String, message: String) {
    // Kotlin strings can't be passed through NSLog's C varargs, so format first and escape '%'.
    NSLog("[${level.name}] $tag: $message".replace("%", "%%"))
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun writeStderr(message: String) {
    fputs("$message\n", stderr)
}

internal actual fun createHttpClient(): HttpClient = HttpClient(Darwin) {
    install(DebugConsoleKtorPlugin)
}

@Composable
internal actual fun PlatformActions() {
    SampleButton("UIKit alert on key window", "keyWindowAlert", ::presentOnKeyWindow)
}

// Many apps present alerts on the key window's root controller; this checks the overlay never steals it.
private fun presentOnKeyWindow() {
    val scene = UIApplication.sharedApplication.connectedScenes.filterIsInstance<UIWindowScene>().firstOrNull() ?: return
    val alert = UIAlertController.alertControllerWithTitle("Key window alert", null, UIAlertControllerStyleAlert)
    alert.addAction(UIAlertAction.actionWithTitle("OK", UIAlertActionStyleDefault, null))
    scene.keyWindow?.rootViewController?.presentViewController(alert, animated = true, completion = null)
}
