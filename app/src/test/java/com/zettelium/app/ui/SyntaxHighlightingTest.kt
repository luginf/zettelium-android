package com.zettelium.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SyntaxHighlightingTest {
    private fun spans(text: String) = computeSyntaxSpans(text, headingColorInt = 1, commentColorInt = 2, markupColorInt = 3)

    @Test
    fun `markup inside a bare fenced code block is not styled`() {
        val text = "```\n**not bold** // not italic\n```"
        assertEquals(emptyList<SyntaxSpanData>(), spans(text))
    }

    @Test
    fun `markup inside a language-tagged fenced code block is not styled`() {
        val text = "```kotlin\nval x = 1 // not italic, ** not bold\n```"
        assertEquals(emptyList<SyntaxSpanData>(), spans(text))
    }

    @Test
    fun `heading and comment syntax inside a code block are not styled either`() {
        val text = "```\n= not a heading =\n% not a comment\n```"
        assertEquals(emptyList<SyntaxSpanData>(), spans(text))
    }

    @Test
    fun `markup outside a fenced code block is still styled normally`() {
        val text = "**bold**"
        val result = spans(text)
        assertEquals(1, result.size)
        assertTrue(result[0].isMarkup)
        assertEquals(0, result[0].start)
        assertEquals(text.length, result[0].end)
    }

    @Test
    fun `markup resumes after a fenced code block closes`() {
        val text = "```\n**not bold**\n```\n**bold again**"
        val result = spans(text)
        assertEquals(1, result.size)
        assertTrue(result[0].isMarkup)
        assertEquals(text.indexOf("**bold again**"), result[0].start)
    }

    @Test
    fun `an unterminated fenced code block suppresses markup until EOF`() {
        val text = "```\n**never bold**\nstill inside, **still not bold**"
        assertEquals(emptyList<SyntaxSpanData>(), spans(text))
    }

    @Test
    fun `a single-line verbatim mark is not styled as markup either`() {
        val text = "``` **not bold** // not italic"
        assertEquals(emptyList<SyntaxSpanData>(), spans(text))
    }

    @Test
    fun `raw and tagged fences also suppress interpretation`() {
        assertEquals(emptyList<SyntaxSpanData>(), spans("\"\"\"\n**not bold**\n\"\"\""))
        assertEquals(emptyList<SyntaxSpanData>(), spans("'''\n**not bold**\n'''"))
    }
}
