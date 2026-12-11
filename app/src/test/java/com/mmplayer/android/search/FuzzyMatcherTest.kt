package com.mmplayer.android.search

import org.junit.Assert.*
import org.junit.Test

class FuzzyMatcherTest {
    @Test fun subsequencePositionsAndBackwardContraction() {
        assertEquals(listOf(0, 2, 4), FuzzyMatcher.match("abc", "a-b-c")!!.positions)
        assertEquals(listOf(2, 3), FuzzyMatcher.match("ab", "axab")!!.positions)
        assertNull(FuzzyMatcher.match("acb", "abc"))
    }
}