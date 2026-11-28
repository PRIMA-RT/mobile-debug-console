package com.alpharays.mobiledebugconsole.internal

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.locks.ReentrantLock

internal actual fun currentTimeMillis(): Long = System.currentTimeMillis()

private val clockFormat = ThreadLocal.withInitial { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }

internal actual fun formatClockTime(epochMillis: Long): String = clockFormat.get()!!.format(Date(epochMillis))

internal actual fun copyToClipboard(text: String) {
    val context = AndroidContext.application ?: return
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText("Debug console", text))
}

internal actual class PlatformLock actual constructor() {
    private val lock = ReentrantLock()
    actual fun lock() = lock.lock()
    actual fun unlock() = lock.unlock()
}

internal object AndroidContext {
    @Volatile
    var application: Context? = null
}

/** Logcat omits the year; assume the current one unless that lands in the future (Dec→Jan rollover). */
internal val CalendarTimeResolver = LogcatTimeResolver { month, day, hour, minute, second, millis ->
    val now = System.currentTimeMillis()
    val cal = Calendar.getInstance()
    cal.set(cal.get(Calendar.YEAR), month - 1, day, hour, minute, second)
    cal.set(Calendar.MILLISECOND, millis)
    if (cal.timeInMillis > now + 86_400_000L) cal.add(Calendar.YEAR, -1)
    cal.timeInMillis
}
