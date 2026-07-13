package com.zettelium.app.parser

import java.util.Calendar
import java.util.Date
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ZettelkastenLinksTest {

    @Test
    fun `generateId formats a 14-digit timestamp with the default format`() {
        val cal = Calendar.getInstance()
        cal.set(2026, Calendar.JULY, 3, 14, 30, 5)
        val id = ZettelkastenLinks.generateId(Date(cal.timeInMillis))
        assertEquals("20260703143005", id)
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
        assertEquals("20260702143012", ZettelkastenLinks.extractId("20260702143012 note.txt", "no id here"))
    }

    @Test
    fun `extractId falls back to content when filename has no id`() {
        assertEquals("20260702143012", ZettelkastenLinks.extractId("note.txt", "some text 20260702143012 more text"))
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
}
