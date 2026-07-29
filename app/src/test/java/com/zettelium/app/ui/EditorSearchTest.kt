package com.zettelium.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class EditorSearchTest {

    @Test
    fun `findMatches finds all occurrences case-insensitively`() {
        val matches = EditorSearch.findMatches("Hello world, hello there", "hello")
        assertEquals(listOf(0, 13), matches)
    }

    @Test
    fun `findMatches returns empty list for empty query`() {
        assertEquals(emptyList<Int>(), EditorSearch.findMatches("hello world", ""))
    }

    @Test
    fun `findMatches returns empty list when nothing matches`() {
        assertEquals(emptyList<Int>(), EditorSearch.findMatches("hello world", "xyz"))
    }

    @Test
    fun `findMatches handles overlapping-adjacent occurrences without overlap`() {
        // "aa" in "aaaa" -> matches at 0 and 2 (non-overlapping scan), not 0,1,2
        val matches = EditorSearch.findMatches("aaaa", "aa")
        assertEquals(listOf(0, 2), matches)
    }
}
