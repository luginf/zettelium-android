package com.zettelium.app.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PluginOutcomeTest {
    @Test
    fun `new note output keeps a name and rejects paths`() {
        assertEquals(PluginOutcome.NewNote("a.b01", 2), parsePluginOutput("N\n2\na.b01"))
        assertNull(parsePluginOutput("N\n0\n../x"))
        assertNull(parsePluginOutput("N\n0\n.cache"))
    }

    @Test
    fun `free note name bumps the final number`() {
        val extensions = listOf(".txt", ".md")
        assertEquals("x03", freeNoteName("x01", setOf("x01.txt", "x02.txt"), extensions))
        assertEquals("x", freeNoteName("x", setOf("x.txt"), extensions))
        assertEquals("a.b.txt", withNoteExtension("a.b", extensions))
    }

    @Test
    fun `text and message outputs are parsed`() {
        assertEquals(PluginOutcome.Replace("a\nb"), parsePluginOutput("T\na\nb"))
        assertEquals(PluginOutcome.Message("rien"), parsePluginOutput("M\nrien"))
    }

    @Test
    fun `display output is parsed into modules`() {
        assertEquals(
            PluginOutcome.Display(bars = true, title = "Code 128", caption = "abc", modules = listOf("1011")),
            parsePluginOutput("D\nbars\nCode 128\nabc\n1011"),
        )
        assertEquals(
            PluginOutcome.Display(bars = false, title = "", caption = "", modules = listOf("10", "01")),
            parsePluginOutput("D\nmatrix\n\n\n10\n01"),
        )
    }

    @Test
    fun `html output keeps newlines in the page`() {
        assertEquals(
            PluginOutcome.Html("Tune", "<p>a</p>\n<p>b</p>"),
            parsePluginOutput("H\nTune\n<p>a</p>\n<p>b</p>"),
        )
        assertNull(parsePluginOutput("H\nTune"))
        assertNull(parsePluginOutput("H\nTune\n"))
    }

    @Test
    fun `malformed outputs are rejected`() {
        assertNull(parsePluginOutput(null))
        assertNull(parsePluginOutput("no newline"))
        assertNull(parsePluginOutput("X\nwhatever"))
        assertNull(parsePluginOutput("D\nmatrix\ntitle"))
        assertNull(parsePluginOutput("D\nmatrix\nt\nc\nabc"))
    }

    @Test
    fun `choices are parsed with label fallback`() {
        assertEquals(
            listOf(PluginChoice("a", "Alpha"), PluginChoice("b", "b")),
            parsePluginChoices("a\tAlpha\nb\t\n\nbroken"),
        )
        assertEquals(emptyList<PluginChoice>(), parsePluginChoices(null))
    }
}
