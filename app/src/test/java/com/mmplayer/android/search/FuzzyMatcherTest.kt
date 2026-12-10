package com.mmplayer.android.search

import org.junit.Assert.*
import org.junit.Test

class FuzzyMatcherTest {
    @Test fun subsequencePositionsAndBackwardContraction() {
        assertEquals(listOf(0, 2, 4), FuzzyMatcher.match("abc", "a-b-c")!!.positions)
        assertEquals(listOf(2, 3), FuzzyMatcher.match("ab", "axab")!!.positions)
        assertNull(FuzzyMatcher.match("acb", "abc"))
    }
    @Test fun consecutiveAndBoundaryRankHigher() {
        assertTrue(FuzzyMatcher.match("abc", "abc")!!.score > FuzzyMatcher.match("abc", "a_x_b_x_c")!!.score)
        assertTrue(FuzzyMatcher.match("bar", "foo bar")!!.score > FuzzyMatcher.match("bar", "fooxbar")!!.score)
        assertTrue(FuzzyMatcher.match("fb", "fooBar")!!.score > FuzzyMatcher.match("fb", "foobar")!!.score)
    }
    @Test fun spaceTermsAreAnd() {
        assertNotNull(FuzzyMatcher.match("周 晴", "周杰伦 - 晴天"))
        assertNull(FuzzyMatcher.match("周 夜", "周杰伦 - 晴天"))
        assertEquals(listOf(0, 1, 3, 4), FuzzyMatcher.match("aa bb", "aa bb")!!.positions)
        assertNotNull(FuzzyMatcher.match("bar foo", "foo bar"))
    }
    @Test fun smartCasePerTerm() {
        assertNotNull(FuzzyMatcher.match("fb", "FooBar"))
        assertNull(FuzzyMatcher.match("FB", "foobar"))
        assertNotNull(FuzzyMatcher.match("FB", "FooBar"))
        assertNotNull(FuzzyMatcher.match("Foo bar", "Foo BAR"))
        assertNull(FuzzyMatcher.match("Foo Bar", "foo bar"))
    }
    @Test fun emptyAndUnicode() {
        assertEquals(emptyList<Int>(), FuzzyMatcher.match("  ", "音乐")!!.positions)
        assertEquals(listOf(0, 2), FuzzyMatcher.match("周伦", "周杰伦")!!.positions)
        assertNull(FuzzyMatcher.match("x", ""))
    }
}
