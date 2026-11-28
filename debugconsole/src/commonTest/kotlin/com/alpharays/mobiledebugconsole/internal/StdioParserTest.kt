package com.alpharays.mobiledebugconsole.internal

import com.alpharays.mobiledebugconsole.LogLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class StdioParserTest {
    @Test
    fun splitsLinesAcrossChunksIncludingMultiByteCharacters() {
        val splitter = StdioLineSplitter()
        val bytes = "héllo\nwor".encodeToByteArray() + "ld ✓\r\nrest".encodeToByteArray()
        val lines = splitter.append(bytes.copyOfRange(0, 2)) + splitter.append(bytes.copyOfRange(2, bytes.size))
        assertEquals(listOf("héllo", "world ✓"), lines)
        assertEquals("rest", splitter.flush())
        assertNull(splitter.flush())
    }

    @Test
    fun forcesLineBreakWhenLineTooLong() {
        val splitter = StdioLineSplitter(maxLineBytes = 4)
        assertEquals(listOf("abcd", "efgh"), splitter.append("abcdefghij".encodeToByteArray()))
        assertEquals("ij", splitter.flush())
    }

    @Test
    fun parsesNsLogPrefix() {
        val p = StdioLineParser.parse("2026-11-16 15:46:01.123456+0530 MyApp[1234:56789] Hello from NSLog", isStderr = true)
        assertEquals("NSLog", p.tag)
        assertEquals("Hello from NSLog", p.message)
        assertEquals(LogLevel.INFO, p.level)
        val noZone = StdioLineParser.parse("2026-11-16 16:37:05.835 test.kexe[89656:20781355] no zone", isStderr = true)
        assertEquals("NSLog", noZone.tag)
        assertEquals("no zone", noZone.message)
    }

    @Test
    fun detectsLevelPrefixes() {
        assertEquals(LogLevel.ERROR, StdioLineParser.parse("[ERROR] failed", isStderr = false).level)
        assertEquals(LogLevel.WARN, StdioLineParser.parse("warning: careful", isStderr = false).level)
        assertEquals(LogLevel.DEBUG, StdioLineParser.parse("DEBUG value=1", isStderr = false).level)
    }

    @Test
    fun defaultsByStream() {
        assertEquals(LogLevel.INFO, StdioLineParser.parse("plain print", isStderr = false).level)
        assertEquals("stdout", StdioLineParser.parse("plain print", isStderr = false).tag)
        assertEquals(LogLevel.WARN, StdioLineParser.parse("plain stderr", isStderr = true).level)
    }
}
