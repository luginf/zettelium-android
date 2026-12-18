package com.zettelium.app.parser

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomSyntaxTest {
    @After fun reset() = CustomSyntax.set(null)

    private val cfg = CustomSyntaxConfig(bold = "*", italic = "/", underline = "_", strike = "~", mono = "`", headingMarker = "#", headingPrefix = true, comment = ";")

    @Test
    fun singleCharStylesAndPrefixHeading() {
        CustomSyntax.set(cfg)
        val blocks = Txt2TagsParser.parse("## Titre\n\ntexte *gras* et /italique/ et ~barre~ ; 2*3*4\n")
        val heading = blocks.first() as Heading
        assertEquals(2, heading.level)
        val para = blocks.filterIsInstance<Paragraph>().first()
        assertTrue(para.inlines.any { it is Bold })
        assertTrue(para.inlines.any { it is Italic })
        assertTrue(para.inlines.any { it is Strike })
    }

    @Test
    fun txt2tagsHeadingIsPlainTextInCustomMode() {
        CustomSyntax.set(cfg)
        assertTrue(Txt2TagsParser.parse("== Titre ==\n").none { it is Heading })
        assertEquals(1, Txt2TagsToc.build("# a\ntexte\n## b\n").count { it.level == 1 })
    }

    @Test
    fun commentPrefix() {
        CustomSyntax.set(cfg)
        assertTrue(isCommentLine("; note", false))
        assertTrue(!isCommentLine("% note", false))
    }

    @Test
    fun wrappedHeadingStyle() {
        CustomSyntax.set(cfg.copy(headingMarker = "=", headingPrefix = false, bold = "!!"))
        val blocks = Txt2TagsParser.parse("=== T ===\n\n!!x!!\n")
        assertEquals(3, (blocks.first() as Heading).level)
    }

    @Test
    fun invalidConfigFallsBackToDefaults() {
        assertNotNull(cfg.copy(italic = "*").validate())
        CustomSyntax.set(cfg.copy(italic = "*"))
        assertNull(CustomSyntax.active)
    }

    @Test
    fun encodeDecodeRoundTrip() {
        assertEquals(cfg, CustomSyntaxConfig.decode(cfg.encode()))
    }
}
