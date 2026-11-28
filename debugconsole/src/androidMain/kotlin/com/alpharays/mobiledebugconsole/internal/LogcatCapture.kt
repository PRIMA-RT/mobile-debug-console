package com.alpharays.mobiledebugconsole.internal

import android.os.Process
import android.util.Log
import com.alpharays.mobiledebugconsole.LogSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext

internal class LogcatCapture(private val store: DebugConsoleStore) {
    private var job: Job? = null

    @Volatile
    private var process: java.lang.Process? = null

    @Volatile
    private var lastTimestamp: String? = null

    fun start(scope: CoroutineScope) {
        if (job != null) return
        job = scope.launch(Dispatchers.IO) {
            while (isActive) {
                try {
                    readUntilExit()
                } catch (t: Throwable) {
                    if (!isActive) break
                    Log.w(INTERNAL_TAG, "logcat reader failed, restarting", t)
                }
                delay(RESTART_DELAY_MS)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        process?.destroy()
        process = null
    }

    private suspend fun readUntilExit() {
        val command = mutableListOf("logcat", "-v", "threadtime", "--pid=${Process.myPid()}")
        // On restart, resume from the last seen line instead of replaying the whole buffer.
        lastTimestamp?.let { command += listOf("-T", it) }
        val p = ProcessBuilder(command).redirectErrorStream(true).start()
        process = p
        val parser = LogcatParser(CalendarTimeResolver)
        try {
            p.inputStream.bufferedReader().use { reader ->
                while (coroutineContext.isActive) {
                    val line = reader.readLine() ?: break
                    parser.feed(line)?.let(::emit)
                    if (!reader.ready()) parser.flush()?.let(::emit)
                }
                parser.flush()?.let(::emit)
            }
        } finally {
            p.destroy()
        }
    }

    private fun emit(line: ParsedLogcatLine) {
        lastTimestamp = line.rawTimestamp
        if (line.tag == INTERNAL_TAG) return
        store.appendLog(line.level, line.tag, line.message, LogSource.LOGCAT, line.timestampMillis)
    }

    private companion object {
        const val RESTART_DELAY_MS = 1_000L
    }
}
