package com.zettelium.app.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cas dérivés de `txt2tags_perl/t/02_regexes.t` et
 * `txt2tags_perl/t/data/marks/inline.t2t` (voir PLAN.md section 6) —
 * adaptés pour vérifier l'AST plutôt qu'une sortie HTML.
 */
class Txt2TagsInlineTest {

    @Test
    fun `bold italic underline strike mono`() {
        assertEquals(listOf(Bold(listOf(Text("bold")))), Txt2TagsInline.parse("**bold**"))
        assertEquals(listOf(Italic(listOf(Text("ital")))), Txt2TagsInline.parse("//ital//"))
        assertEquals(listOf(Underline(listOf(Text("undr")))), Txt2TagsInline.parse("__undr__"))
        assertEquals(listOf(Strike(listOf(Text("strk")))), Txt2TagsInline.parse("--strk--"))
        assertEquals(listOf(Mono("mono")), Txt2TagsInline.parse("``mono``"))
    }

    @Test
    fun `marks must be glued to their content, spaced marks are not recognised`() {
        // "** bold**" a un espace après l'ouvrant -> pas reconnu comme gras.
        assertEquals(listOf(Text("** bold**")), Txt2TagsInline.parse("** bold**"))
        assertEquals(listOf(Text("**bold **")), Txt2TagsInline.parse("**bold **"))
        assertEquals(listOf(Text("** bold **")), Txt2TagsInline.parse("** bold **"))
    }

    @Test
    fun `repetition is greedy, outer marks win`() {
        // ****bold**** -> les ** externes sont les marques, le reste fait partie du contenu.
        val result = Txt2TagsInline.parse("****bold****")
        assertEquals(listOf(Bold(listOf(Text("**bold**")))), result)
    }

    @Test
    fun `no content between marks is not recognised`() {
        assertEquals(listOf(Text("****")), Txt2TagsInline.parse("****"))
        assertEquals(listOf(Text("// //")), Txt2TagsInline.parse("// //"))
    }

    @Test
    fun `nesting bold and italic`() {
        val result = Txt2TagsInline.parse("**bo //ld// ne**")
        assertEquals(1, result.size)
        val bold = result[0] as Bold
        assertTrue(bold.children.any { it is Italic })
    }

    @Test
    fun `plain paragraph text is untouched`() {
        assertEquals(listOf(Text("just plain text")), Txt2TagsInline.parse("just plain text"))
    }

    @Test
    fun `bare url is recognised as an autolink`() {
        val result = Txt2TagsInline.parse("see http://example.com/dir/ for details")
        assertEquals(3, result.size)
        assertEquals(Text("see "), result[0])
        val link = result[1] as Link
        assertEquals("http://example.com/dir/", link.target)
        assertEquals(Text(" for details"), result[2])
    }

    @Test
    fun `www without protocol is guessed as a link`() {
        val result = Txt2TagsInline.parse("www.domain.com")
        assertEquals(1, result.size)
        assertTrue(result[0] is Link)
        assertEquals("www.domain.com", (result[0] as Link).target)
    }

    @Test
    fun `email is recognised as a link`() {
        val result = Txt2TagsInline.parse("user@domain.com")
        assertEquals(1, result.size)
        assertEquals("user@domain.com", (result[0] as Link).target)
    }

    @Test
    fun `labelled link`() {
        val result = Txt2TagsInline.parse("[label http://example.com]")
        assertEquals(1, result.size)
        val link = result[0] as Link
        assertEquals("http://example.com", link.target)
        assertEquals(listOf(Text("label")), link.label)
    }

    @Test
    fun `image reference`() {
        val result = Txt2TagsInline.parse("[image.png]")
        assertEquals(listOf(Image("image.png")), result)
    }

    @Test
    fun `image mixed with text`() {
        val result = Txt2TagsInline.parse("Images [image.png] mixed with text.")
        assertEquals(Text("Images "), result[0])
        assertEquals(Image("image.png"), result[1])
        assertEquals(Text(" mixed with text."), result[2])
    }

    @Test
    fun `markdown image reference`() {
        val result = Txt2TagsInline.parse("![a photo](image.png)")
        assertEquals(listOf(Image("image.png")), result)
    }

    @Test
    fun `markdown image mixed with text`() {
        val result = Txt2TagsInline.parse("Images ![alt](image.png) mixed with text.")
        assertEquals(Text("Images "), result[0])
        assertEquals(Image("image.png"), result[1])
        assertEquals(Text(" mixed with text."), result[2])
    }

    @Test
    fun `markdown image without alt text`() {
        val result = Txt2TagsInline.parse("![](sub/dir/image.jpg)")
        assertEquals(listOf(Image("sub/dir/image.jpg")), result)
    }

    @Test
    fun `zettelkasten link is recognised distinctly from a labelled link`() {
        val result = Txt2TagsInline.parse("[[note.txt|20260702143012]]")
        assertEquals(listOf(ZkLink("note.txt", "20260702143012")), result)
    }

    @Test
    fun `zettelkasten link mixed with text`() {
        val result = Txt2TagsInline.parse("Voir [[autre.txt|20260702143012]] pour plus.")
        assertEquals(Text("Voir "), result[0])
        assertEquals(ZkLink("autre.txt", "20260702143012"), result[1])
        assertEquals(Text(" pour plus."), result[2])
    }

    @Test
    fun `hashtag mixed with text`() {
        val result = Txt2TagsInline.parse("une #idee sur le #deep-work vraiment")
        assertEquals(Text("une "), result[0])
        assertEquals(HashTag("idee"), result[1])
        assertEquals(Text(" sur le "), result[2])
        assertEquals(HashTag("deep-work"), result[3])
        assertEquals(Text(" vraiment"), result[4])
    }

    @Test
    fun `hashtag preceded by a word character is not recognised`() {
        // Comme dans une ancre d'URL (page#section) : le "#" est collé à un caractère de mot.
        assertEquals(listOf(Text("page#section")), Txt2TagsInline.parse("page#section"))
    }

    @Test
    fun `bare hash symbol alone is not recognised`() {
        assertEquals(listOf(Text("just a # symbol")), Txt2TagsInline.parse("just a # symbol"))
    }

    @Test
    fun markdownItalicAndStrike() {
        fun md(text: String) = Txt2TagsInline.parse(text, markdown = true)
        assertEquals(listOf(Italic(listOf(Text("a b")))), md("*a b*"))
        assertEquals(listOf(Strike(listOf(Text("x")))), md("~~x~~"))
        assertEquals(listOf(Bold(listOf(Italic(listOf(Text("a")))))), md("***a***"))
        for (plain in listOf("2*3*4", "*.txt et *.md", "a * b * c", "~~ x ~~", "//a//", "--a--")) {
            assertEquals(listOf(Text(plain)), md(plain))
        }
        for (plain in listOf("*a*", "~~x~~")) assertEquals(listOf(Text(plain)), Txt2TagsInline.parse(plain))
    }
}
