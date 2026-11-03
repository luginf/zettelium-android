package com.zettelium.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchFoldTest {
    @Test
    fun `foldForSearch strips accents and lowercases by default`() {
        assertEquals("depart", foldForSearch("Départ"))
        assertEquals("ecrire", foldForSearch("ÉCRIRE"))
    }

    @Test
    fun `foldForSearch leaves text untouched when sensitive`() {
        assertEquals("Départ", foldForSearch("Départ", sensitive = true))
    }

    @Test
    fun `folded departure and depart match as substrings`() {
        assertTrue(foldForSearch("Départ.txt").contains(foldForSearch("depart")))
        assertTrue(foldForSearch("le départ est proche").contains(foldForSearch("DEPART")))
    }

    @Test
    fun `sensitive mode does not fold accents`() {
        assertTrue(!foldForSearch("Départ.txt", sensitive = true).contains(foldForSearch("depart", sensitive = true)))
    }

    @Test
    fun `contentExcerpt returns null when there is no match`() {
        assertNull(contentExcerpt("le départ est proche", "arrivee"))
    }

    @Test
    fun `contentExcerpt centers on the match, folding accents and case`() {
        val excerpt = contentExcerpt("un deux trois quatre cinq DEPART six sept huit neuf", "depart")
        assertTrue(excerpt != null && excerpt.contains("DEPART"))
        assertTrue(excerpt!!.contains("cinq") && excerpt.contains("six"))
    }

    @Test
    fun `contentExcerpt keeps only contextWords on each side and marks truncation`() {
        val words = (1..30).joinToString(" ") { "mot$it" }
        val content = "$words CIBLE $words"
        val excerpt = contentExcerpt(content, "cible", contextWords = 10)!!
        assertTrue(excerpt.startsWith("…"))
        assertTrue(excerpt.endsWith("…"))
        assertTrue(excerpt.contains("mot21 mot22 mot23 mot24 mot25 mot26 mot27 mot28 mot29 mot30 CIBLE"))
        assertTrue(!excerpt.contains("mot20 "))
    }

    @Test
    fun `contentExcerpt collapses newlines into a single flowing line`() {
        val excerpt = contentExcerpt("premiere ligne\ntres longue\nCIBLE ici\nencore une ligne", "cible")!!
        assertTrue(!excerpt.contains("\n"))
    }
}
