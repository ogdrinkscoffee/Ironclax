package com.kiosk.launcher.admin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AhoCorasickMatcherTest {

    @Test
    fun ignoresTooShortPatternsAndReportsEmptyState() {
        val emptyMatcher = AhoCorasickMatcher.compile(listOf("", " ", "a"))
        assertTrue(emptyMatcher.isEmpty)
        assertFalse(emptyMatcher.containsAny("abc"))
        assertNull(emptyMatcher.findFirstMatch("abc"))
    }

    @Test
    fun matchesMultiplePatternsCaseInsensitivelyAcrossOverlaps() {
        val matcher = AhoCorasickMatcher.compile(
            listOf("a", "OnlyFans", "pornhub.com", "tube", "uber")
        )
        assertFalse(matcher.isEmpty)

        assertEquals("onlyfans", matcher.findFirstMatch("HTTPS://WWW.ONLYFANS.COM/explore"))
        assertEquals("pornhub.com", matcher.findFirstMatch("m.PornHub.com/video"))
        assertTrue(matcher.containsAny("xtube-mirror"))
        assertEquals("uber", matcher.findFirstMatch("book-uber-ride"))
        assertFalse(matcher.containsAny("wikipedia.org/wiki/Tube_map_london_invalid_?no_match_wait"))
        assertNull(matcher.findFirstMatch("khanacademy.org/math/calculus"))
    }

    @Test
    fun fallbackFailureLinksRecoverNestedSuffixMatches() {
        val matcher = AhoCorasickMatcher.compile(listOf("abcdef", "cde"))
        assertEquals("cde", matcher.findFirstMatch("xxabcdy"))
        assertFalse(matcher.containsAny("xxabcy"))
    }
}
