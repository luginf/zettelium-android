package com.zettelium.app.data.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class IniConfigStoreTest {

    @Test
    fun `write then parse round-trips all values`() {
        val values = linkedMapOf(
            "theme_mode" to "DARK",
            "editor_font_size_sp" to "18",
            "editor_line_spacing" to "1.5",
        )
        val text = IniConfigStore.write(values)
        assertEquals(values, IniConfigStore.parse(text))
    }

    @Test
    fun `parse ignores blank lines, comments, and section headers`() {
        val text = """
            [settings]
            # a comment
            theme_mode = DARK

            editor_font_size_sp = 18
        """.trimIndent()
        assertEquals(mapOf("theme_mode" to "DARK", "editor_font_size_sp" to "18"), IniConfigStore.parse(text))
    }

    @Test
    fun `parse trims whitespace around keys and values`() {
        val text = "  theme_mode   =   DARK  "
        assertEquals(mapOf("theme_mode" to "DARK"), IniConfigStore.parse(text))
    }

    @Test
    fun `escapes newlines and backslashes in values`() {
        val values = mapOf("id_pattern" to "a\\b\nc")
        val text = IniConfigStore.write(values)
        assertEquals(values, IniConfigStore.parse(text))
    }

    @Test
    fun `parse ignores malformed lines without an equals sign`() {
        val text = "not a valid line\ntheme_mode = DARK"
        assertEquals(mapOf("theme_mode" to "DARK"), IniConfigStore.parse(text))
    }

    @Test
    fun `booleans are written yes or no and old true or false still read`() {
        assertEquals("yes", IniConfigStore.yesNo(true))
        assertEquals("no", IniConfigStore.yesNo(false))
        assertEquals(listOf(true, true, false, false, null), listOf("yes", "true", "No", "false", "?").map(IniConfigStore::bool))
    }
}
