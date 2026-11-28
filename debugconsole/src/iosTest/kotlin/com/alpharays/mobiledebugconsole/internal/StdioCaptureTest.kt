package com.alpharays.mobiledebugconsole.internal

import com.alpharays.mobiledebugconsole.LogLevel
import com.alpharays.mobiledebugconsole.LogSource
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSLog
import platform.posix.fputs
import platform.posix.stderr
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(ExperimentalForeignApi::class)
class StdioCaptureTest {
    @Test
    fun capturesStdoutStderrAndNsLog() = runBlocking {
        val store = newStore()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val capture = StdioCapture(store)
        capture.start()
        try {
            println("stdio-test stdout line")
            fputs("stdio-test stderr line\n", stderr)
            NSLog("stdio-test nslog line")
            repeat(40) {
                if (store.snapshotLogs().count { it.message.startsWith("stdio-test") } >= 3) return@repeat
                delay(50)
            }
        } finally {
            capture.stop()
            scope.cancel()
        }
        val logs = store.snapshotLogs()
        assertTrue(logs.any { it.message == "stdio-test stdout line" && it.source == LogSource.STDOUT }, "stdout missing: $logs")
        assertTrue(logs.any { it.message == "stdio-test stderr line" && it.source == LogSource.STDERR && it.level == LogLevel.WARN }, "stderr missing: $logs")
        assertTrue(logs.any { it.message == "stdio-test nslog line" && it.tag == "NSLog" }, "NSLog missing: $logs")
    }
}
