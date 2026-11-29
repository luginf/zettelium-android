package com.zettelium.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    @Test
    fun `continueListOnNewline repeats the same unordered marker on a non-empty item`() {
        val text = "- first\n"
        val result = EditorFormatting.continueListOnNewline(text, text.length)
        assertEquals("- first\n- " to (text.length + 2), result)
    }

    @Test
    fun `continueListOnNewline preserves indentation and ordered marker`() {
        val text = "  + first\n"
        val result = EditorFormatting.continueListOnNewline(text, text.length)
        assertEquals("  + first\n  + " to (text.length + 4), result)
    }

    @Test
    fun `continueListOnNewline continues a definition list item`() {
        val text = ": term\n"
        val result = EditorFormatting.continueListOnNewline(text, text.length)
        assertEquals(": term\n: " to (text.length + 2), result)
    }

    @Test
    fun `continueListOnNewline removes the marker instead of repeating it on an empty item`() {
        val text = "- first\n- \n"
        val cursor = text.length
        val result = EditorFormatting.continueListOnNewline(text, cursor)
        assertEquals("- first\n" to "- first\n".length, result)
    }

    @Test
    fun `continueListOnNewline does nothing when the previous line is not a list item`() {
        assertNull(EditorFormatting.continueListOnNewline("plain paragraph\n", "plain paragraph\n".length))
    }

    @Test
    fun `continueListOnNewline does nothing without a freshly inserted newline right before the cursor`() {
        assertNull(EditorFormatting.continueListOnNewline("- item", 3))
    }

    @Test
    fun `continueListOnNewline inserts a fresh unchecked checkbox after a checkbox item`() {
        val text = "- [ ] first\n"
        val result = EditorFormatting.continueListOnNewline(text, text.length)
        assertEquals("- [ ] first\n- [ ] " to (text.length + 6), result)
    }

    @Test
    fun `continueListOnNewline inserts a fresh unchecked checkbox even after a checked item`() {
        val text = "- [x] done\n"
        val result = EditorFormatting.continueListOnNewline(text, text.length)
        assertEquals("- [x] done\n- [ ] " to (text.length + 6), result)
    }

    @Test
    fun `continueListOnNewline recognizes the empty-bracket checkbox form too`() {
        val text = "- [] first\n"
        val result = EditorFormatting.continueListOnNewline(text, text.length)
        assertEquals("- [] first\n- [ ] " to (text.length + 6), result)
    }

    @Test
    fun `continueListOnNewline exits the list on a label-less checkbox item`() {
        val text = "- [ ] first\n- [ ] \n"
        val result = EditorFormatting.continueListOnNewline(text, text.length)
        assertEquals("- [ ] first\n" to "- [ ] first\n".length, result)
    }

    @Test
    fun `continueListOnNewline does not treat an ordered item's bracket text as a checkbox`() {
        val text = "+ [ ] first\n"
        val result = EditorFormatting.continueListOnNewline(text, text.length)
        assertEquals("+ [ ] first\n+ " to (text.length + 2), result)
    }

    @Test
    fun `indentListLines adds two spaces before list markers only`() {
        val text = "- item\nnot a list line"
        val (result, _, _) = EditorFormatting.indentListLines(text, 0, text.length)
        assertEquals("  - item\nnot a list line", result)
    }

    @Test
    fun `dedentListLines removes up to two leading spaces from list markers only`() {
        val text = "    - item\nnot a list line"
        val (result, _, _) = EditorFormatting.dedentListLines(text, 0, text.length)
        assertEquals("  - item\nnot a list line", result)
    }

    @Test
    fun `dedentListLines does not go below zero indentation`() {
        val text = "- item"
        val (result, _, _) = EditorFormatting.dedentListLines(text, 0, text.length)
        assertEquals("- item", result)
    }

    @Test
    fun `indentListLines and dedentListLines round-trip on a single list line`() {
        val text = "- item"
        val (indented, _, _) = EditorFormatting.indentListLines(text, 0, text.length)
        val (roundTripped, _, _) = EditorFormatting.dedentListLines(indented, 0, indented.length)
        assertEquals(text, roundTripped)
    }

    @Test
    fun markdownHeadingTogglesAndConverts() {
        assertEquals("## T", EditorFormatting.toggleHeading("T", 0, 0, 2, true).first)
        assertEquals("T", EditorFormatting.toggleHeading("## T", 0, 0, 2, true).first)
        assertEquals("# T", EditorFormatting.toggleHeading("== T ==", 0, 0, 1, true).first)
        assertEquals("T", EditorFormatting.toggleHeading("== T ==", 0, 0, 2, false).first)
        assertEquals("== T ==", EditorFormatting.toggleHeading("## T", 0, 0, 2, false).first)
    }

    @Test
    fun markdownItalicKeepsBold() {
        assertEquals("*a*", EditorFormatting.toggleItalic("a", 0, 1, true).first)
        assertEquals("a", EditorFormatting.toggleItalic("*a*", 1, 2, true).first)
        assertEquals("a", EditorFormatting.toggleItalic("*a*", 0, 3, true).first)
        assertEquals("***a***", EditorFormatting.toggleItalic("**a**", 2, 3, true).first)
        assertEquals("***a***", EditorFormatting.toggleItalic("**a**", 0, 5, true).first)
        assertEquals("**a**", EditorFormatting.toggleItalic("***a***", 3, 4, true).first)
        assertEquals("//a//", EditorFormatting.toggleItalic("a", 0, 1, false).first)
    }

    @Test
    fun markdownCommentToggles() {
        val commented = EditorFormatting.toggleComment("a\n\nb", 0, 4, true).first
        assertEquals("<!-- a -->\n\n<!-- b -->", commented)
        assertEquals("a\n\nb", EditorFormatting.toggleComment(commented, 0, commented.length, true).first)
        assertEquals("% a", EditorFormatting.toggleComment("a", 0, 0, false).first)
    }

    @Test
    fun tagNameAndSpacing() {
        assertEquals("deux-mots", EditorFormatting.cleanTagName("  #deux mots! "))
        assertEquals("été_2", EditorFormatting.cleanTagName("été_2"))
        assertEquals(null, EditorFormatting.cleanTagName(" #?! "))
        assertEquals("#a", EditorFormatting.tagInsertion("", 0, 0, "a"))
        assertEquals(" #a", EditorFormatting.tagInsertion("mot", 3, 3, "a"))
        assertEquals("#a ", EditorFormatting.tagInsertion("x mot", 2, 2, "a"))
        assertEquals("#a", EditorFormatting.tagInsertion("(", 1, 1, "a"))
        for (text in listOf("mot", "fin.", "#b")) {
            val inserted = text + EditorFormatting.tagInsertion(text, text.length, text.length, "a")
            assertTrue(com.zettelium.app.data.storage.TagExtractor.extract(inserted).contains("a"))
        }
    }
}
