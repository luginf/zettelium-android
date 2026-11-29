package com.zettelium.app.parser

import org.junit.Assert.assertEquals
import org.junit.Test

class Txt2TagsSummaryTest {

    @Test
    fun `plainText flattens nested inline formatting`() {
        val inlines = listOf(
            Text("start "),
            Bold(listOf(Text("bold "), Italic(listOf(Text("and italic"))))),
            Text(" end"),
        )
        assertEquals("start bold and italic end", plainText(inlines))
    }

    @Test
    fun `plainText keeps underline and strike content without markers`() {
        val inlines = listOf(Underline(listOf(Text("underlined"))), Text(" "), Strike(listOf(Text("struck"))))
        assertEquals("underlined struck", plainText(inlines))
    }

    @Test
    fun `plainText keeps verbatim text for mono, raw, and tagged inlines`() {
        val inlines = listOf(Mono("code"), Text(" "), RawInline("raw"), Text(" "), TaggedInline("tagged"))
        assertEquals("code raw tagged", plainText(inlines))
    }

    @Test
    fun `plainText uses the label for a regular link, not the target`() {
        val inlines = listOf(Link(label = listOf(Text("click here")), target = "http://example.com"))
        assertEquals("click here", plainText(inlines))
    }

    @Test
    fun `plainText uses the target for a zettelkasten link, not the id`() {
        val inlines = listOf(ZkLink(target = "Autre note.txt", zkId = "20260702143012"))
        assertEquals("Autre note.txt", plainText(inlines))
    }

    @Test
    fun `plainText uses the path for an image`() {
        val inlines = listOf(Image(path = "images/photo.png"))
        assertEquals("images/photo.png", plainText(inlines))
    }

    @Test
    fun `plainText keeps the hash marker for a hashtag`() {
        val inlines = listOf(Text("voir "), HashTag(name = "idee"))
        assertEquals("voir #idee", plainText(inlines))
    }

    @Test
    fun `extractTitle prefers the first non-empty heading`() {
        val blocks = listOf(
            Paragraph(listOf(Text("intro paragraph"))),
            Heading(level = 1, inlines = listOf(Text("First title"))),
            Heading(level = 2, inlines = listOf(Text("Second title"))),
        )
        assertEquals("First title", extractTitle(blocks, fallback = "file.txt"))
    }

    @Test
    fun `extractTitle skips a blank heading and falls back to the first non-empty paragraph`() {
        val blocks = listOf(
            Heading(level = 1, inlines = listOf(Text("   "))),
            Paragraph(listOf(Text("   "))),
            Paragraph(listOf(Text("Real content"))),
        )
        assertEquals("Real content", extractTitle(blocks, fallback = "file.txt"))
    }

    @Test
    fun `extractTitle falls back to the filename when no heading or paragraph has content`() {
        val blocks = listOf(Comment(listOf("% just a comment")), HorizontalRule('-'))
        assertEquals("file.txt", extractTitle(blocks, fallback = "file.txt"))
    }

    @Test
    fun `extractTitle falls back on an empty block list`() {
        assertEquals("file.txt", extractTitle(emptyList(), fallback = "file.txt"))
    }

    @Test
    fun levelOneTitleFollowsTheMarkup() {
        assertEquals("T", levelOneTitle("== sous ==\n= **T** =", false))
        assertEquals("T", levelOneTitle("```\n# code\n```\n## sous\n# T", true))
        assertEquals(null, levelOneTitle("= T =\n## sous", true))
        assertEquals(null, levelOneTitle("texte seul", false))
    }
}
