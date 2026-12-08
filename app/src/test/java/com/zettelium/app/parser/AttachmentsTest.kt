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


    @Test
    fun `mentioned image names are collected generously`() {
        val text = "voir [photo%20été.png] et ![x](<../media/Ma Photo.JPG>) et ![](a/b/c.gif)\nj'ai mis mon image vacances.jpeg ici\n[nfd.png]"
        val names = Attachments.mentionedImageNames(text)
        assertTrue("photo été.png" in names)
        assertTrue("ma photo.jpg" in names)
        assertTrue("photo.jpg" in names)
        assertTrue("c.gif" in names)
        assertTrue("vacances.jpeg" in names)
        assertTrue("mon image vacances.jpeg" in names)
        assertTrue(Attachments.normalizedName("Photo%20e\u0301te\u0301.PNG") in Attachments.mentionedImageNames("[Photo été.png]"))
        assertTrue("fichier.png" !in Attachments.mentionedImageNames("rien ici\nfichier.pngx"))
    }

    @Test
    fun `removing the lines of one image`() {
        val text = "a\n[x.png]\nvoir [x.png] ici\n![](<../media/y z.png>)\n[x.png]"
        assertEquals("a\nvoir [x.png] ici\n![](<../media/y z.png>)\n", Attachments.removeImageLines(text, "n", "n/x.png"))
        assertEquals("a\n[x.png]\nvoir [x.png] ici\n[x.png]", Attachments.removeImageLines(text, "n", "media/y z.png"))
        assertEquals(text, Attachments.removeImageLines(text, "n", "autre.png"))
    }
}
