package com.zettelium.app.parser

import java.util.Calendar
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ZettelkastenLinksTest {

    @Test
    fun `generateId default format is the id-prefixed timestamp`() {
        val cal = Calendar.getInstance()
        cal.set(2026, Calendar.JULY, 3, 14, 30, 5)
        val id = ZettelkastenLinks.generateId(Date(cal.timeInMillis))
        assertEquals("id20260703x143005", id)
    }

    @Test
    fun `generateId honors a custom token format, matching a user-configured detection pattern`() {
        // Motif réel vu en usage (voir CLAUDE.md, round 12/12bis/12ter) : "id20260326x212630"
        // généré par "id%Y%M%Dx%h%m%s" — generateId doit produire exactement ce format quand
        // demandé, pas toujours l'horodatage nu à 14 chiffres.
        val cal = Calendar.getInstance()
        cal.set(2026, Calendar.MARCH, 26, 21, 26, 30)
        val id = ZettelkastenLinks.generateId(Date(cal.timeInMillis), format = "id%Y%M%Dx%h%m%s")
        assertEquals("id20260326x212630", id)
    }

    @Test
    fun `extractId prefers the filename over the content`() {
        assertEquals("id20260702x143012", ZettelkastenLinks.extractId("id20260702x143012 note.txt", "no id here"))
    }

    @Test
    fun `extractId falls back to content when filename has no id`() {
        assertEquals("id20260702x143012", ZettelkastenLinks.extractId("note.txt", "some text id20260702x143012 more text"))
    }

    @Test
    fun `extractId strips existing links before searching content so a referenced id is not mistaken for the note's own id`() {
        // Le seul "ID" présent dans le texte est celui référencé par un lien — ne doit pas être détecté
        // comme l'ID propre de la note (piège documenté dans zettelkasten.qml, voir CLAUDE.md).
        val content = "Voir [[Autre note.txt|20260101000000]] pour plus de détails."
        assertNull(ZettelkastenLinks.extractId("note.txt", content))
    }

    @Test
    fun `extractId returns null when no id is found anywhere`() {
        assertNull(ZettelkastenLinks.extractId("note.txt", "rien à voir ici"))
    }

    @Test
    fun `findLinks extracts target and id from wiki links`() {
        val links = ZettelkastenLinks.findLinks("Voir [[Autre note.txt|20260101000000]] et [[Encore.txt|20260202000000]].")
        assertEquals(
            listOf("Autre note.txt" to "20260101000000", "Encore.txt" to "20260202000000"),
            links.map { it.target to it.zkId },
        )
    }

    @Test
    fun `formatLink builds the wiki link syntax`() {
        assertEquals("[[Ma note.txt|20260702143012]]", ZettelkastenLinks.formatLink("Ma note.txt", "20260702143012"))
    }

    @Test
    fun `repairLinks rewrites only links targeting the given id with a stale target`() {
        val content = "Ancien lien [[vieux_nom.txt|20260702143012]] et autre [[autre.txt|20260101000000]]."
        val repaired = ZettelkastenLinks.repairLinks(content, "20260702143012", "nouveau_nom.txt")
        assertEquals(
            "Ancien lien [[nouveau_nom.txt|20260702143012]] et autre [[autre.txt|20260101000000]].",
            repaired,
        )
    }

    @Test
    fun `repairLinks leaves already up to date links untouched`() {
        val content = "[[nouveau_nom.txt|20260702143012]]"
        assertEquals(content, ZettelkastenLinks.repairLinks(content, "20260702143012", "nouveau_nom.txt"))
    }

    @Test
    fun `linkAt finds the link under a collapsed cursor`() {
        val content = "Voir [[loisir.jardin|id20260318x101819]] pour la suite."
        // Curseur au milieu de la cible ("loisir.jardin" commence à l'offset 7).
        val link = ZettelkastenLinks.linkAt(content, 10, 10)
        assertEquals("id20260318x101819", link?.zkId)
    }

    @Test
    fun `linkAt finds the link when part of it is selected`() {
        val content = "Voir [[loisir.jardin|id20260318x101819]] pour la suite."
        // Sélection couvrant exactement l'ID (après le "|").
        val start = content.indexOf("id20260318x101819")
        val link = ZettelkastenLinks.linkAt(content, start, start + "id20260318x101819".length)
        assertEquals("loisir.jardin", link?.target)
    }

    @Test
    fun `linkAt returns null outside any link`() {
        val content = "Voir [[loisir.jardin|id20260318x101819]] pour la suite."
        assertNull(ZettelkastenLinks.linkAt(content, content.length - 3, content.length - 3))
        assertNull(ZettelkastenLinks.linkAt(content, -1, -1))
    }

    @Test
    fun `linkAt picks the overlapped link among several`() {
        val content = "[[a.txt|20260101000000]] et [[b.txt|20260202000000]]"
        val secondStart = content.indexOf("[[b")
        assertEquals("20260202000000", ZettelkastenLinks.linkAt(content, secondStart + 3, secondStart + 3)?.zkId)
    }

    @Test
    fun `findBodyIdOccurrence finds the id in the body, skipping the one referenced by a link`() {
        val content = "Voir [[Autre note.txt|20260101000000]]. Mon id : id20260702x143012 ici."
        val range = ZettelkastenLinks.findBodyIdOccurrence(content, ZettelkastenLinks.DEFAULT_ID_REGEX)
        assertEquals("id20260702x143012", range?.let { content.substring(it) })
    }

    @Test
    fun `findBodyIdOccurrence returns null when the only match is inside a link`() {
        val content = "Voir [[Autre note.txt|20260101000000]] pour plus de détails."
        assertNull(ZettelkastenLinks.findBodyIdOccurrence(content, ZettelkastenLinks.DEFAULT_ID_REGEX))
    }

    @Test
    fun `findBodyIdOccurrence returns null when there is no match at all`() {
        assertNull(ZettelkastenLinks.findBodyIdOccurrence("rien à voir ici", ZettelkastenLinks.DEFAULT_ID_REGEX))
    }

    @Test
    fun `stripLinks removes wiki links but leaves surrounding text`() {
        val content = "Voir [[Autre note.txt|20260101000000]] pour plus de détails."
        assertEquals("Voir  pour plus de détails.", ZettelkastenLinks.stripLinks(content))
    }

    @Test
    fun `stripNoteExtension removes a recognised extension`() {
        assertEquals("note", ZettelkastenLinks.stripNoteExtension("note.txt"))
        assertEquals("note", ZettelkastenLinks.stripNoteExtension("note.t2t"))
        assertEquals("note", ZettelkastenLinks.stripNoteExtension("note.md"))
    }

    @Test
    fun `stripNoteExtension leaves the name untouched when the extension is not recognised`() {
        assertEquals("note.pdf", ZettelkastenLinks.stripNoteExtension("note.pdf"))
    }

    @Test
    fun `stripNoteExtension honors a custom extension list instead of the default`() {
        assertEquals("note", ZettelkastenLinks.stripNoteExtension("note.text", extensions = listOf(".text")))
        assertEquals("note.txt", ZettelkastenLinks.stripNoteExtension("note.txt", extensions = listOf(".text")))
    }

    @Test
    fun `stripNoteExtension matches case-insensitively`() {
        assertEquals("note", ZettelkastenLinks.stripNoteExtension("note.TXT"))
    }

    @Test
    fun `linkTarget keeps the full filename when includeExtension is true`() {
        assertEquals("note.txt", ZettelkastenLinks.linkTarget("note.txt", includeExtension = true))
    }

    @Test
    fun `linkTarget strips the extension when includeExtension is false`() {
        assertEquals("note", ZettelkastenLinks.linkTarget("note.txt", includeExtension = false))
    }

    @Test
    fun `linkTarget passes through a custom extension list`() {
        assertEquals(
            "note",
            ZettelkastenLinks.linkTarget("note.text", includeExtension = false, extensions = listOf(".text")),
        )
    }

    @Test
    fun `extractId in content ignores digits inside urls and longer digit runs`() {
        val content = "voir https://fr.aliexpress.com/item/1005002708065030.html et 1005002708065030 puis id20261003x142706 ici"
        assertEquals("id20261003x142706", ZettelkastenLinks.extractId("note.txt", content))
        assertEquals(null, ZettelkastenLinks.extractId("note.txt", "https://x.com/item/10050027080650.html 1005002708065030"))
    }

    @Test
    fun `default pattern accepts the id format in a filename but not a bare 14-digit timestamp`() {
        assertEquals("id20261003x142706", ZettelkastenLinks.extractId("id20261003x142706 note.txt", ""))
        assertEquals(null, ZettelkastenLinks.extractId("20260702143012 note.txt", ""))
        // Un horodatage nu reste utilisable en réglant explicitement le motif.
        assertEquals("20260702143012", ZettelkastenLinks.extractId("20260702143012 note.txt", "", Regex("\\d{14}")))
    }
}
