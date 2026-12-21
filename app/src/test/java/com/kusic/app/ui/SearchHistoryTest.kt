package com.kusic.app.ui

import com.kusic.app.data.recordQuery
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchHistoryTest {
    @Test fun newestFirstWithoutDuplicates() {
        assertEquals(listOf("Kusic", "b"), recordQuery(listOf("b", "kusic"), " Kusic "))
        assertEquals(listOf("b"), recordQuery(listOf("b"), "  "))
        assertEquals(20, recordQuery((1..20).map { it.toString() }, "new").size)
    }
}
