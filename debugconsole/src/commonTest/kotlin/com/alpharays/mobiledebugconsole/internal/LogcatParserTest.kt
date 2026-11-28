package com.alpharays.mobiledebugconsole.internal

import com.alpharays.mobiledebugconsole.LogLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LogcatParserTest {
    private val resolver = LogcatTimeResolver { month, day, hour, minute, second, millis ->
        ((((month * 100L + day) * 100 + hour) * 100 + minute) * 100 + second) * 1000 + millis
    }

    private fun parseAll(vararg lines: String): List<ParsedLogcatLine> {
        val parser = LogcatParser(resolver)
        return lines.mapNotNull(parser::feed) + listOfNotNull(parser.flush())
    }

    @Test
    fun parsesThreadtimeLine() {
        val e = parseAll("11-16 15:46:01.123  1234  5678 D MyTag   : hello world").single()
        assertEquals("11-16 15:46:01.123", e.rawTimestamp)
        assertEquals(1116154601123L, e.timestampMillis)
        assertEquals(1234, e.pid)
        assertEquals(5678, e.tid)
        assertEquals(LogLevel.DEBUG, e.level)
        assertEquals("MyTag", e.tag)
        assertEquals("hello world", e.message)
    }

    @Test
    fun mapsAllLevels() {
        val levels = "VDIWEAF".map { c -> parseAll("01-02 03:04:05.006 1 2 $c T: m").single().level }
        assertEquals(
            listOf(LogLevel.VERBOSE, LogLevel.DEBUG, LogLevel.INFO, LogLevel.WARN, LogLevel.ERROR, LogLevel.ASSERT, LogLevel.ASSERT),
            levels,
        )
    }

    @Test
    fun keepsColonsAndSpacesInMessageAndTag() {
        val e = parseAll("11-16 15:46:01.123  1234  5678 I System.out: url: http://a:80/ ok").single()
        assertEquals("System.out", e.tag)
        assertEquals("url: http://a:80/ ok", e.message)
        val spaced = parseAll("11-16 15:46:01.123  1234  5678 W Some Tag: msg").single()
        assertEquals("Some Tag", spaced.tag)
    }

    @Test
    fun emptyMessage() {
        assertEquals("", parseAll("11-16 15:46:01.123  1234  5678 I Tag     :").single().message)
    }

    @Test
    fun mergesStackTraceContinuationLines() {
        val entries = parseAll(
            "11-16 15:46:01.123  1234  5678 E AndroidRuntime: FATAL EXCEPTION: main",
            "11-16 15:46:01.123  1234  5678 E AndroidRuntime: java.lang.IllegalStateException: boom",
            "11-16 15:46:01.123  1234  5678 E AndroidRuntime: \tat com.example.Foo.bar(Foo.kt:10)",
            "11-16 15:46:01.125  1234  5678 E AndroidRuntime: Caused by: java.io.IOException: io",
            "11-16 15:46:01.125  1234  5678 E AndroidRuntime: \t... 3 more",
            "11-16 15:46:01.126  1234  5678 I Next    : after",
        )
        assertEquals(2, entries.size)
        assertEquals(
            "FATAL EXCEPTION: main\njava.lang.IllegalStateException: boom\n\tat com.example.Foo.bar(Foo.kt:10)" +
                "\nCaused by: java.io.IOException: io\n\t... 3 more",
            entries[0].message,
        )
        assertEquals("after", entries[1].message)
    }

    @Test
    fun keepsSeparateCallsWithIdenticalHeaderApart() {
        val entries = parseAll(
            "11-16 15:46:01.123  1234  5678 V Burst   : line #1",
            "11-16 15:46:01.123  1234  5678 V Burst   : line #2",
            "11-16 15:46:01.123  1234  5678 V Burst   : line #3",
        )
        assertEquals(listOf("line #1", "line #2", "line #3"), entries.map { it.message })
    }

    @Test
    fun doesNotMergeContinuationFromOtherThreadTagOrLateTimestamp() {
        val entries = parseAll(
            "11-16 15:46:01.123  1234  5678 E A: failed",
            "11-16 15:46:01.123  1234  5679 E A: \tat other.Thread(T.kt:1)",
            "11-16 15:46:01.123  1234  5679 E B: \tat other.Tag(T.kt:1)",
            "11-16 15:46:02.000  1234  5679 E B: \tat much.Later(T.kt:1)",
        )
        assertEquals(4, entries.size)
    }

    @Test
    fun feedReturnsPreviousEntryOnlyWhenNextHeaderArrives() {
        val parser = LogcatParser(resolver)
        assertNull(parser.feed("11-16 15:46:01.123  1234  5678 D A: one"))
        assertEquals("one", parser.feed("11-16 15:46:01.200  1234  5678 D A: two")?.message)
        assertEquals("two", parser.flush()?.message)
        assertNull(parser.flush())
    }

    @Test
    fun skipsBufferSeparatorsAndMalformedLinesWithoutPending() {
        val entries = parseAll(
            "--------- beginning of main",
            "garbage that is not logcat",
            "",
            "11-16 15:46:01.123  1234  5678 I A: real",
        )
        assertEquals(listOf("real"), entries.map { it.message })
    }

    @Test
    fun malformedLineAfterEntryIsTreatedAsContinuation() {
        val entries = parseAll(
            "11-16 15:46:01.123  1234  5678 I A: first",
            "  raw continuation",
            "11-16 99:46 broken header",
        )
        assertEquals("first\n  raw continuation\n11-16 99:46 broken header", entries.single().message)
    }

    @Test
    fun separatorFlushesPendingEntry() {
        val parser = LogcatParser(resolver)
        parser.feed("11-16 15:46:01.123  1234  5678 I A: first")
        assertEquals("first", parser.feed("--------- beginning of crash")?.message)
    }

    @Test
    fun stripsCarriageReturn() {
        assertEquals("msg", parseAll("11-16 15:46:01.123  1234  5678 I A: msg\r").single().message)
    }
}
