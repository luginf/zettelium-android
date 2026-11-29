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
}
