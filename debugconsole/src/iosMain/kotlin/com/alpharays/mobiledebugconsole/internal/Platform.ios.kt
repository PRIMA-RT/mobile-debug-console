package com.alpharays.mobiledebugconsole.internal

import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSLocale
import platform.Foundation.NSRecursiveLock
import platform.Foundation.dateWithTimeIntervalSince1970
import platform.Foundation.timeIntervalSince1970
import platform.UIKit.UIPasteboard

internal actual fun currentTimeMillis(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()

private val clockFormatter = NSDateFormatter().apply {
    dateFormat = "HH:mm:ss.SSS"
    locale = NSLocale(localeIdentifier = "en_US_POSIX")
}

internal actual fun formatClockTime(epochMillis: Long): String =
    clockFormatter.stringFromDate(NSDate.dateWithTimeIntervalSince1970(epochMillis / 1000.0))

internal actual fun copyToClipboard(text: String) {
    UIPasteboard.generalPasteboard.string = text
}

internal actual class PlatformLock actual constructor() {
    private val lock = NSRecursiveLock()
    actual fun lock() = lock.lock()
    actual fun unlock() = lock.unlock()
}
