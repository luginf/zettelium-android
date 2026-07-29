package com.zettelium.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class EditorFormattingTest {

    @Test
    fun `wrapInline wraps a selection with the marker`() {
        val (text, start, end) = EditorFormatting.wrapInline("hello world", 6, 11, "**")
        assertEquals("hello **world**", text)
        assertEquals(8, start)
        assertEquals(13, end)
    }

    @Test
    fun `wrapInline unwraps when the selection includes the markers themselves`() {
        val (text, start, end) = EditorFormatting.wrapInline("hello **world**", 6, 15, "**")
        assertEquals("hello world", text)
        assertEquals(6, start)
        assertEquals(11, end)
    }

    @Test
    fun `wrapInline unwraps when selection excludes the markers`() {
        val (text, start, end) = EditorFormatting.wrapInline("hello **world**", 8, 13, "**")
        assertEquals("hello world", text)
        assertEquals(6, start)
        assertEquals(11, end)
    }

    @Test
    fun `wrapInline with no selection inserts an empty pair and centers the cursor`() {
        val (text, start, end) = EditorFormatting.wrapInline("hello ", 6, 6, "//")
        assertEquals("hello ////", text)
        assertEquals(8, start)
        assertEquals(8, end)
    }

    @Test
    fun `toggleLinePrefix adds the prefix to every non-blank selected line`() {
        val text = "line one\nline two\nline three"
        val (result, start, end) = EditorFormatting.toggleLinePrefix(text, 0, text.length, "% ")
        assertEquals("% line one\n% line two\n% line three", result)
        assertEquals(0, start)
        assertEquals(result.length, end)
    }

    @Test
    fun `toggleLinePrefix removes the prefix when every selected line already has it`() {
        val text = "% line one\n% line two"
        val (result, _, _) = EditorFormatting.toggleLinePrefix(text, 0, text.length, "% ")
        assertEquals("line one\nline two", result)
    }

    @Test
    fun `toggleLinePrefix on a single cursor position affects only that line`() {
        val text = "first\nsecond\nthird"
        val cursor = text.indexOf("second") + 2
        val (result, _, _) = EditorFormatting.toggleLinePrefix(text, cursor, cursor, "% ")
        assertEquals("first\n% second\nthird", result)
    }

    @Test
    fun `toggleHeading wraps the current line as a level-1 heading`() {
        val text = "Some Title"
        val (result, start, end) = EditorFormatting.toggleHeading(text, 3, 3, level = 1)
        assertEquals("= Some Title =", result)
        assertEquals(result.length, start)
        assertEquals(result.length, end)
    }

    @Test
    fun `toggleHeading wraps with the marker matching the requested level`() {
        val (result, _, _) = EditorFormatting.toggleHeading("Some Title", 3, 3, level = 3)
        assertEquals("=== Some Title ===", result)
    }

    @Test
    fun `toggleHeading strips an existing heading of the same level back to plain text`() {
        val (result, _, _) = EditorFormatting.toggleHeading("= Some Title =", 3, 3, level = 1)
        assertEquals("Some Title", result)
    }

    @Test
    fun `toggleHeading converts to a different level instead of stacking markers`() {
        val (result, _, _) = EditorFormatting.toggleHeading("= Some Title =", 3, 3, level = 2)
        assertEquals("== Some Title ==", result)
    }

    @Test
    fun `toggleHeading only touches the line the cursor is on`() {
        val text = "first line\nsecond line\nthird line"
        val cursor = text.indexOf("second")
        val (result, _, _) = EditorFormatting.toggleHeading(text, cursor, cursor, level = 1)
        assertEquals("first line\n= second line =\nthird line", result)
    }

    @Test
    fun `toggleHeading preserves an existing label when converting to a different level`() {
        val (result, _, _) = EditorFormatting.toggleHeading("= Some Title =[mylabel]", 3, 3, level = 2)
        assertEquals("== Some Title ==[mylabel]", result)
    }

    @Test
    fun `toggleHeading clamps an out-of-range level`() {
        val (result, _, _) = EditorFormatting.toggleHeading("Some Title", 3, 3, level = 9)
        assertEquals("===== Some Title =====", result)
    }

    @Test
    fun `wrapInline wraps again when the marker is present on only one side`() {
        val (text, start, end) = EditorFormatting.wrapInline("**hello world", 2, 7, "**")
        assertEquals("****hello** world", text)
        assertEquals(4, start)
        assertEquals(9, end)
    }

    @Test
    fun `toggleLinePrefix adds the prefix to every line when only some already have it`() {
        val text = "% line one\nline two\n% line three"
        val (result, _, _) = EditorFormatting.toggleLinePrefix(text, 0, text.length, "% ")
        assertEquals("% % line one\n% line two\n% % line three", result)
    }

    @Test
    fun `toggleLinePrefix leaves blank lines untouched when adding the prefix`() {
        val text = "line one\n\nline two"
        val (result, _, _) = EditorFormatting.toggleLinePrefix(text, 0, text.length, "% ")
        assertEquals("% line one\n\n% line two", result)
    }
}
