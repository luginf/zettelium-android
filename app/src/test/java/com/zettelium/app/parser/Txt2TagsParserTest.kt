package com.zettelium.app.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Cas dérivés de `txt2tags_perl/t/data/marks/{title,list,table,verbatim}.t2t`
 * (voir PLAN.md section 6) — adaptés pour vérifier l'AST plutôt qu'une
 * sortie HTML/multi-cible.
 */
class Txt2TagsParserTest {

    // --- Lignes vides (extension Zettelium) -----------------------------

    @Test
    fun `single blank line adds no block, extra blank lines become BlankLines`() {
        assertEquals(2, Txt2TagsParser.parse("a\n\nb").size)
        val blocks = Txt2TagsParser.parse("a\n\n\n\nb")
        assertEquals(listOf(Paragraph(listOf(Text("a"))), BlankLines(2), Paragraph(listOf(Text("b")))), blocks)
        assertEquals(BlankLines(1), Txt2TagsParser.parse("a\n\nb", keepBlankLines = true)[1])
    }

    @Test
    fun `leading and trailing blank lines add no block`() {
        assertEquals(1, Txt2TagsParser.parse("\n\n\na\n\n\n").size)
    }

    // --- Titres ---------------------------------------------------------

    @Test
    fun `balanced titles from level 1 to 5`() {
        val blocks = Txt2TagsParser.parse(
            """
            = Title Level 1 =
            == Title Level 2 ==
            === Title Level 3 ===
            ==== Title Level 4 ====
            ===== Title Level 5 =====
            """.trimIndent(),
        )
        assertEquals(5, blocks.size)
        blocks.forEachIndexed { index, block ->
            val heading = block as Heading
            assertEquals(index + 1, heading.level)
        }
    }

    @Test
    fun `title with label`() {
        val blocks = Txt2TagsParser.parse("= Title Level 1 =[lab_el-1]")
        val heading = blocks.single() as Heading
        assertEquals("lab_el-1", heading.label)
    }

    @Test
    fun `surrounding and inner spaces are trimmed`() {
        val blocks = Txt2TagsParser.parse("===     Title Level 3      ===")
        val heading = blocks.single() as Heading
        assertEquals(3, heading.level)
        assertEquals(listOf(Text("Title Level 3")), heading.inlines)
    }

    @Test
    fun `unbalanced equal signs are not a title`() {
        val blocks = Txt2TagsParser.parse("=Not Title")
        assertTrue(blocks.single() is Paragraph)
    }

    @Test
    fun `deeper than level 5 is not a title`() {
        val blocks = Txt2TagsParser.parse("======Not Title 6======")
        assertTrue(blocks.single() is Paragraph)
    }

    @Test
    fun `numbered vs unnumbered title marker`() {
        val eq = (Txt2TagsParser.parse("= Title =").single() as Heading)
        val plus = (Txt2TagsParser.parse("+ Title +").single() as Heading)
        assertTrue(eq.numbered)
        assertTrue(!plus.numbered)
    }

    @Test
    fun `markdown atx heading is recognised alongside txt2tags titles`() {
        val h2 = Txt2TagsParser.parse("## Hello").single() as Heading
        assertEquals(2, h2.level)
        assertEquals(listOf(Text("Hello")), h2.inlines)

        val trailingHashes = Txt2TagsParser.parse("# Hello #").single() as Heading
        assertEquals(listOf(Text("Hello")), trailingHashes.inlines)
    }

    // --- Paragraphes & commentaires --------------------------------------

    @Test
    fun `blank line separates paragraphs`() {
        val blocks = Txt2TagsParser.parse("first para\n\nsecond para")
        assertEquals(2, blocks.size)
        assertTrue(blocks.all { it is Paragraph })
    }

    @Test
    fun `single line comment is not rendered as paragraph`() {
        val blocks = Txt2TagsParser.parse("% just a comment")
        val comment = blocks.single() as Comment
        assertEquals(listOf("% just a comment"), comment.lines)
    }

    @Test
    fun `comment block is captured verbatim`() {
        val blocks = Txt2TagsParser.parse(
            """
            %%%
            hidden line one
            hidden line two
            %%%
            visible paragraph
            """.trimIndent(),
        )
        assertEquals(2, blocks.size)
        val comment = blocks[0] as Comment
        assertEquals(listOf("hidden line one", "hidden line two"), comment.lines)
        assertEquals(Paragraph(listOf(Text("visible paragraph"))), blocks[1])
    }

    // --- Barre horizontale ------------------------------------------------

    @Test
    fun `horizontal bar`() {
        val blocks = Txt2TagsParser.parse("--------------------")
        assertEquals(HorizontalRule('-'), blocks.single())
    }

    // --- Listes -------------------------------------------------------------

    @Test
    fun `simple unordered list`() {
        val blocks = Txt2TagsParser.parse(
            """
            - Use the hyphen to prefix list items.
            - There must be one space after the hyphen.
            """.trimIndent(),
        )
        val list = blocks.single() as ListNode
        assertTrue(!list.ordered)
        assertEquals(2, list.items.size)
        assertEquals(listOf(Text("Use the hyphen to prefix list items.")), list.items[0].inlines)
    }

    @Test
    fun `numbered list`() {
        val blocks = Txt2TagsParser.parse("+ one\n+ two")
        val list = blocks.single() as ListNode
        assertTrue(list.ordered)
        assertEquals(2, list.items.size)
    }

    @Test
    fun `not a list without exactly one space after the marker`() {
        val noSpace = Txt2TagsParser.parse("-This is not a list (no space)")
        assertTrue(noSpace.single() is Paragraph)

        val twoSpaces = Txt2TagsParser.parse("-    This is not a list (more than one space)")
        assertTrue(twoSpaces.single() is Paragraph)
    }

    @Test
    fun `nested sublist`() {
        val blocks = Txt2TagsParser.parse(
            """
            - Mother item one
            - Mother item two
              - Sub item one
              - Sub item two
            """.trimIndent(),
        )
        val list = blocks.single() as ListNode
        assertEquals(2, list.items.size)
        assertTrue(list.items[0].children.isEmpty())
        val sublist = list.items[1].children.single() as ListNode
        assertEquals(2, sublist.items.size)
    }

    @Test
    fun `going back to a shallower level closes the deeper sublists`() {
        val blocks = Txt2TagsParser.parse(
            """
            - Level 1
              - Level 2
                - Level 3
            - Level 1 again
            """.trimIndent(),
        )
        val list = blocks.single() as ListNode
        assertEquals(2, list.items.size)
        assertEquals(listOf(Text("Level 1 again")), list.items[1].inlines)
        assertTrue(list.items[1].children.isEmpty())
    }

    @Test
    fun `a blank line closes the list`() {
        // Simplification Zettelium : une seule ligne vide suffit à refermer une
        // liste (txt2tags d'origine en exige deux et tolère les listes "loose" —
        // voir la note de simplification en tête de fichier du parseur).
        val blocks = Txt2TagsParser.parse("- item one\n- item two\n\nplain paragraph")
        assertEquals(2, blocks.size)
        assertTrue(blocks[0] is ListNode)
        assertEquals(Paragraph(listOf(Text("plain paragraph"))), blocks[1])
    }

    // --- Tableaux -------------------------------------------------------------

    @Test
    fun `simple table row`() {
        val blocks = Txt2TagsParser.parse("| Cell 1 | Cell 2 | Cell 3")
        val table = blocks.single() as Table
        val row = table.rows.single()
        assertTrue(!row.isHeader)
        assertEquals(3, row.cells.size)
        assertEquals(listOf(Text("Cell 1")), row.cells[0].inlines)
    }

    @Test
    fun `header row uses double pipe`() {
        val blocks = Txt2TagsParser.parse("|| Cell 1 | Cell 2 | Cell 3 |")
        val table = blocks.single() as Table
        assertTrue(table.rows.single().isHeader)
    }

    @Test
    fun `multi row table`() {
        val blocks = Txt2TagsParser.parse(
            """
            || Header A | Header B |
            | a1 | b1 |
            | a2 | b2 |
            """.trimIndent(),
        )
        val table = blocks.single() as Table
        assertEquals(3, table.rows.size)
        assertTrue(table.rows[0].isHeader)
        assertTrue(!table.rows[1].isHeader)
    }

    // --- Blocs de code --------------------------------------------------------

    @Test
    fun `single line verbatim`() {
        val blocks = Txt2TagsParser.parse("``` A verbatim line.")
        val code = blocks.single() as CodeBlock
        assertEquals(CodeBlockKind.VERBATIM, code.kind)
        assertEquals(listOf("A verbatim line."), code.lines)
    }

    @Test
    fun `verbatim area block`() {
        val blocks = Txt2TagsParser.parse(
            """
            ```
            A verbatim area delimited
                   by lines with marks.
            ```
            """.trimIndent(),
        )
        val code = blocks.single() as CodeBlock
        assertEquals(CodeBlockKind.VERBATIM, code.kind)
        assertEquals(listOf("A verbatim area delimited", "       by lines with marks."), code.lines)
    }

    @Test
    fun `unterminated verbatim block is closed at EOF`() {
        val blocks = Txt2TagsParser.parse(
            """
            ```
            The end of the file (EOF) closes
            the currently open verbatim area.
            """.trimIndent(),
        )
        val code = blocks.single() as CodeBlock
        assertEquals(2, code.lines.size)
    }

    @Test
    fun `no space between mark and contents is not a verbatim line`() {
        val blocks = Txt2TagsParser.parse("```Not a verbatim line, need one space after mark.")
        assertTrue(blocks.single() is Paragraph)
    }

    @Test
    fun `fenced code block with a Markdown-style language tag is verbatim, not interpreted`() {
        val blocks = Txt2TagsParser.parse(
            """
            ```kotlin
            val x = 1 // not italic, ** not bold either
            ```
            """.trimIndent(),
        )
        val code = blocks.single() as CodeBlock
        assertEquals(CodeBlockKind.VERBATIM, code.kind)
        assertEquals(listOf("val x = 1 // not italic, ** not bold either"), code.lines)
    }

    @Test
    fun `closing a language-tagged fence still requires a bare mark`() {
        val blocks = Txt2TagsParser.parse(
            """
            ```kotlin
            line one
            ```stray text after the closing mark is not a real close
            line two
            ```
            """.trimIndent(),
        )
        val code = blocks.single() as CodeBlock
        assertEquals(listOf("line one", "```stray text after the closing mark is not a real close", "line two"), code.lines)
    }

    // --- Bout en bout -------------------------------------------------------

    @Test
    fun `empty document produces no blocks`() {
        assertEquals(emptyList<Block>(), Txt2TagsParser.parse(""))
    }

    @Test
    fun `mixed document keeps blocks in order`() {
        val blocks = Txt2TagsParser.parse(
            """
            = Title =

            A paragraph with **bold** text.

            - item one
            - item two

            | a | b |
            """.trimIndent(),
        )
        assertEquals(4, blocks.size)
        assertTrue(blocks[0] is Heading)
        assertTrue(blocks[1] is Paragraph)
        assertTrue(blocks[2] is ListNode)
        assertTrue(blocks[3] is Table)
    }

    @Test
    fun eachMarkupHasItsOwnCommentsAndTitles() {
        fun first(text: String, markdown: Boolean) = Txt2TagsParser.parse(text, markdown = markdown).single()
        assertTrue(first("<!-- caché -->", true) is Comment)
        assertTrue(first("<!-- a --> vu <!-- b -->", true) is Paragraph)
        assertTrue(first("<!-- x -->", false) is Paragraph)
        assertTrue(first("% x", true) is Paragraph)
        assertTrue(first("= T =", true) is Paragraph)
        assertTrue(first("# T", true) is Heading)
        assertEquals(0, Txt2TagsToc.build("= T =", markdown = true).size)
    }
}
