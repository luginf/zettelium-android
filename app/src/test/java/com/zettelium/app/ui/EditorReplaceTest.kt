package com.zettelium.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class EditorReplaceTest {
    @Test fun replaceAllIsLiteralAndCaseInsensitive() {
        assertEquals("\$1\\ x \$1\\" to 2, EditorSearch.replaceAll("ab x AB", "ab", "\$1\\"))
        assertEquals("abab" to 1, EditorSearch.replaceAll("a", "a", "abab"))
        assertEquals(" x " to 2, EditorSearch.replaceAll("ab x ab", "ab", ""))
        assertEquals("abc" to 0, EditorSearch.replaceAll("abc", "", "z"))
    }

    @Test fun replaceNextSelectsFirstThenReplaces() {
        val first = EditorSearch.replaceNext("x ab ab", 0, 0, "ab", "abab")
        assertEquals(EditorSearch.Step("x ab ab", 2, false), first)
        assertEquals(EditorSearch.Step("x abab ab", 7, true), EditorSearch.replaceNext("x ab ab", 2, 4, "ab", "abab"))
        assertEquals(EditorSearch.Step("x", -1, true), EditorSearch.replaceNext("ab", 0, 2, "ab", "x"))
    }
}
