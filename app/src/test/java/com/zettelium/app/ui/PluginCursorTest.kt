package com.zettelium.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PluginCursorTest {
    @Test
    fun `marker present is stripped and its index returned`() {
        val (text, cursor) = stripPluginCursorMarker("before {{cursor}}after", 0)
        assertEquals("before after", text)
        assertEquals(7, cursor)
    }

    @Test
    fun `marker absent falls back to given cursor`() {
        val (text, cursor) = stripPluginCursorMarker("UPPERCASED TEXT", 5)
        assertEquals("UPPERCASED TEXT", text)
        assertEquals(5, cursor)
    }

    @Test
    fun `only the first occurrence is treated as the marker`() {
        val (text, cursor) = stripPluginCursorMarker("a{{cursor}}b{{cursor}}c", 0)
        assertEquals("ab{{cursor}}c", text)
        assertEquals(1, cursor)
    }

    @Test
    fun `marker at start of empty insertion`() {
        val (text, cursor) = stripPluginCursorMarker("{{cursor}}rest", 99)
        assertEquals("rest", text)
        assertEquals(0, cursor)
    }
}
