package com.alpharays.mobiledebugconsole.internal

import com.alpharays.mobiledebugconsole.LogSource
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.Pinned
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.usePinned
import platform.Foundation.NSThread
import platform.posix.EINTR
import platform.posix.STDERR_FILENO
import platform.posix.STDOUT_FILENO
import platform.posix._IONBF
import platform.posix.close
import platform.posix.dup
import platform.posix.dup2
import platform.posix.errno
import platform.posix.fflush
import platform.posix.pipe
import platform.posix.read
import platform.posix.setvbuf
import platform.posix.stderr
import platform.posix.stdout
import platform.posix.write

/** Redirects fd 1/2 into pipes and tees every chunk back to the original fds so Xcode's console keeps working. */
@OptIn(ExperimentalForeignApi::class)
internal class StdioCapture(private val store: DebugConsoleStore) {
    private class Redirect(val targetFd: Int, val originalFd: Int)

    private val redirects = mutableListOf<Redirect>()

    fun start() {
        if (redirects.isNotEmpty()) return
        // Swift print goes through C stdio; with the default buffering it never reaches the pipe promptly.
        setvbuf(stdout, null, _IONBF, 0u)
        setvbuf(stderr, null, _IONBF, 0u)
        listOf(STDOUT_FILENO, STDERR_FILENO).forEach { fd -> redirect(fd)?.let(redirects::add) }
    }

    fun stop() {
        fflush(null)
        // Restoring the fd drops the pipe's last write end, so the reader sees EOF and exits.
        redirects.forEach { dup2(it.originalFd, it.targetFd) }
        redirects.clear()
    }

    private fun redirect(fd: Int): Redirect? {
        val (readFd, writeFd) = memScoped {
            val fds = allocArray<IntVar>(2)
            if (pipe(fds) != 0) return null
            fds[0] to fds[1]
        }
        val original = dup(fd)
        fflush(null)
        if (original < 0 || dup2(writeFd, fd) < 0) {
            close(readFd)
            close(writeFd)
            if (original >= 0) close(original)
            return null
        }
        close(writeFd)
        val redirect = Redirect(fd, original)
        NSThread { pump(redirect, readFd) }.apply { name = "DebugConsole-stdio-$fd" }.start()
        return redirect
    }

    // Must never print: anything written here would be read back and loop.
    private fun pump(r: Redirect, readFd: Int) {
        val isStderr = r.targetFd == STDERR_FILENO
        val source = if (isStderr) LogSource.STDERR else LogSource.STDOUT
        val splitter = StdioLineSplitter()
        val buffer = ByteArray(BUFFER_SIZE)
        buffer.usePinned { pinned ->
            while (true) {
                val n = read(readFd, pinned.addressOf(0), BUFFER_SIZE.toULong()).toInt()
                if (n < 0 && errno == EINTR) continue
                if (n <= 0) break
                writeFully(r.originalFd, pinned, n)
                splitter.append(buffer, n).forEach { emit(it, isStderr, source) }
            }
        }
        splitter.flush()?.let { emit(it, isStderr, source) }
        close(readFd)
        close(r.originalFd)
    }

    private fun writeFully(fd: Int, pinned: Pinned<ByteArray>, count: Int) {
        var offset = 0
        while (offset < count) {
            val written = write(fd, pinned.addressOf(offset), (count - offset).toULong()).toInt()
            if (written < 0 && errno == EINTR) continue
            if (written <= 0) return
            offset += written
        }
    }

    private fun emit(line: String, isStderr: Boolean, source: LogSource) {
        if (line.isEmpty()) return
        val parsed = StdioLineParser.parse(line, isStderr)
        store.appendLog(parsed.level, parsed.tag, parsed.message, source)
    }

    private companion object {
        const val BUFFER_SIZE = 16 * 1024
    }
}
