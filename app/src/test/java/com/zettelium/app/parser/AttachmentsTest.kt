package com.zettelium.app.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttachmentsTest {
    @Test
    fun `image names and binary content`() {
        assertTrue(listOf("a.JPG", "a.jpeg", "a.png", "a.gif").all(Attachments::isImageName))
        assertTrue(listOf("a.txt", "png", "a.md").none(Attachments::isImageName))
        assertTrue(Attachments.looksBinary("GIF89a\u0000\u0001"))
    }

    @Test
    fun `names are sanitized and never collide`() {
        assertEquals("Été-à-Paris-1", Attachments.sanitize(" Été à Paris (1) "))
        assertEquals("a-3.jpg", Attachments.freeName("a", "jpg", setOf("a.jpg", "a-2.jpg")))
        assertEquals("maison.bricolage.02.jpg", Attachments.indexedName("maison.bricolage", "jpg", setOf("maison.bricolage.01.jpg")))
    }

    @Test
    fun `paths are resolved and made relative`() {
        assertEquals("media/x.png", Attachments.resolve("a/b", "../../media/x.png"))
        assertNull(Attachments.resolve("", "../x.png"))
        assertEquals("../../media/x.png", Attachments.relativePath("a/b", "media", "x.png"))
        assertEquals("media/x.png", Attachments.relativePath("", "media", "x.png"))
        assertEquals("x.png", Attachments.relativePath("a", "a", "x.png"))
    }

    @Test
    fun `rewrite follows every syntax and only the renamed file`() {
        val text = "[../media/old.jpg] ![alt](../media/old.jpg) [voir ../media/old.jpg] [old.jpg] [http://x.org/media/old.jpg]"
        assertEquals(
            "[../media/new.jpg] ![alt](../media/new.jpg) [voir ../media/new.jpg] [old.jpg] [http://x.org/media/old.jpg]",
            Attachments.rewrite(text, "notes", mapOf("media/old.jpg" to "new.jpg")),
        )
    }

    @Test
    fun `plan numbers images, skips done ones and never reuses a name`() {
        val files = setOf("a.01.jpg", "x.jpg", "y.PNG")
        assertEquals(
            mapOf("media/x.jpg" to "a.02.jpg", "media/y.PNG" to "a.01.png"),
            Attachments.planRenames(listOf("media/a.01.jpg", "media/x.jpg", "media/y.PNG"), "a", true) { files },
        )
        assertEquals(mapOf("x.jpg" to "libre-2.jpg"), Attachments.planRenames(listOf("x.jpg"), "libre", false) { setOf("libre.jpg") })
    }

    @Test
    fun `decomposed accents and percent-encoded spaces`() {
        val nfd = "e\u0301te\u0301"
        assertEquals(listOf("$nfd.png"), Attachments.imageRefs("[$nfd.png]").map { it.second })
        assertEquals("$nfd.png", Txt2TagsRegexes.img.find("[$nfd.png]")?.groups?.get("path")?.value)
        assertEquals("$nfd-1", Attachments.sanitize("$nfd 1"))
        assertEquals("tag$nfd", Txt2TagsRegexes.hashTag.find("#tag$nfd")?.groups?.get("name")?.value)
        assertEquals("media/photo été.png", Attachments.resolve("", "media/photo%20%C3%A9t%C3%A9.png"))
        assertEquals("100%.png", Attachments.resolve("", "100%.png"))
        assertEquals("a+b.png", Attachments.decode("a+b.png"))
    }

    @Test
    fun `angle-bracket markdown image with spaces`() {
        val text = "voir ![photo](<media/photo été.png>) et [b.png]"
        assertEquals("media/photo été.png", Txt2TagsRegexes.markdownImg.find(text)?.groups?.get("apath")?.value)
        assertEquals(listOf("media/photo été.png", "b.png"), Attachments.imageRefs(text).map { it.second })
        assertEquals(
            "voir ![photo](<media/note-1.png>) et [b.png]",
            Attachments.rewrite(text, "", mapOf("media/photo été.png" to "note-1.png")),
        )
        assertEquals(null, Txt2TagsRegexes.markdownImg.find("![](photo été.png)"))
    }
    @Test
    fun `fit longest side and suggested side`() {
        assertEquals(1600 to 1200, Attachments.fitSide(4000, 3000, 1600))
        assertEquals(900 to 1600, Attachments.fitSide(1800, 3200, 1600))
        assertEquals(800 to 600, Attachments.fitSide(800, 600, 1600))
        assertEquals(800 to 600, Attachments.fitSide(800, 600, 0))
        assertEquals(1600, Attachments.suggestedSide(4000))
        assertEquals(600, Attachments.suggestedSide(800))
        assertEquals(1, Attachments.suggestedSide(1))
    }
    @Test
    fun `lines reduced to one image`() {
        val text = "titre\n[a.png]\n  ![x](<media/b c.jpg>)  \nvoir [a.png] ici\n[a.png] [b.png]\n![](d.gif)"
        assertEquals(
            listOf(Attachments.ImageLine(6, 13, "a.png"), Attachments.ImageLine(14, 39, "media/b c.jpg"), Attachments.ImageLine(73, 83, "d.gif")),
            Attachments.imageLines(text),
        )
        assertEquals(emptyList<Attachments.ImageLine>(), Attachments.imageLines(""))
    }

}
