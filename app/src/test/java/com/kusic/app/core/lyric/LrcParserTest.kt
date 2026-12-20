package com.kusic.app.core.lyric

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcParserTest {

    @Test
    fun emptyInputReturnsEmptyList() {
        assertTrue(LrcParser.parse(null, null).isEmpty())
        assertTrue(LrcParser.parse("", "").isEmpty())
    }

    @Test
    fun parsesMultipleTimestampsAndFractionLengths() {
        val lrc = """
            [00:10.00]hello
            [00:05.5][00:20.25]chorus
            [00:15]world
            [00:01:03]colon
            [ti:ignored]
        """.trimIndent()
        val lines = LrcParser.parse(lrc, null)
        assertEquals(
            listOf(1_300L, 5_500L, 10_000L, 15_000L, 20_250L),
            lines.map { it.timeMs }
        )
        assertEquals(
            listOf("colon", "chorus", "hello", "world", "chorus"),
            lines.map { it.text }
        )
        assertTrue(lines.all { it.translation.isEmpty() })
    }

    @Test
    fun mergesTranslationWithin400msAndPicksNearest() {
        val lrc = """
            [00:01.00]你好
            [00:10.00]世界
            [00:20.00]结束
            [00:30.00]无翻译
        """.trimIndent()
        val tlyric = """
            [00:01.25]Hello
            [00:10.50]World
            [00:20.30]End
            [00:30.50]TooFar
        """.trimIndent()
        val lines = LrcParser.parse(lrc, tlyric)
        assertEquals(listOf("Hello", "", "End", ""), lines.map { it.translation })
    }

    @Test
    fun filtersTranslationPlaceholdersAndUsesNearestCandidate() {
        val lrc = """
            [00:10.00]line
        """.trimIndent()
        val tlyric = """
            [00:09.80]near1
            [00:10.10]near2
            [00:10.30]//
        """.trimIndent()
        val lines = LrcParser.parse(lrc, tlyric)
        assertEquals("near2", lines.single().translation)
    }
}
