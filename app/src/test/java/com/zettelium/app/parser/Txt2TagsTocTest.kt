package com.zettelium.app.parser

import org.junit.Assert.assertEquals
import org.junit.Test

class Txt2TagsTocTest {

    @Test
    fun `builds entries for txt2tags and markdown headings with correct levels`() {
        val source = """
            = Title 1 =
            some text
            == Title 2 ==
            ## Markdown heading
        """.trimIndent()
        val entries = Txt2TagsToc.build(source)
        assertEquals(listOf(1, 2, 2), entries.map { it.level })
        assertEquals(listOf("Title 1", "Title 2", "Markdown heading"), entries.map { it.title })
    }

    @Test
    fun `char offsets point to the start of each heading line`() {
        val source = "= A =\nline two\n== B =="
        val entries = Txt2TagsToc.build(source)
        assertEquals(listOf(0, 15), entries.map { it.charOffset })
        // Vérifie que l'offset retombe bien au tout début de la ligne de titre.
        assertEquals("= A =", source.substring(entries[0].charOffset).substringBefore("\n"))
        assertEquals("== B ==", source.substring(entries[1].charOffset).substringBefore("\n"))
    }

    @Test
    fun `numbered titles are recognised`() {
        val entries = Txt2TagsToc.build("+ Numbered +")
        assertEquals(listOf(1), entries.map { it.level })
        assertEquals(listOf("Numbered"), entries.map { it.title })
    }

    @Test
    fun `no headings yields an empty list`() {
        assertEquals(emptyList<TocEntry>(), Txt2TagsToc.build("just a paragraph\nwith two lines"))
    }
}
