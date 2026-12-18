package com.zettelium.app.parser

/**
 * Parseur bloc txt2tags : scanner ligne par ligne (machine à états, pas de
 * récursif descendant — voir CLAUDE.md, "Décisions structurantes"), inspiré
 * de l'architecture de `txt2tags3_mod/processing.py` (`BlockMaster`,
 * `TitleMaster`, `TableMaster`) mais produisant un AST Kotlin
 * ([Block]/[Inline]) plutôt qu'une sortie multi-cible par substitution de
 * tags.
 *
 * Simplifications assumées par rapport au txt2tags d'origine (voir
 * SKILLS.md pour le détail) :
 *  - pas de bloc "quote" (indentation par tabulation) ;
 *  - pas de continuation multi-ligne dans un item de liste (un item = une
 *    ligne logique ; une ligne qui ne commence pas par un marqueur de liste
 *    referme la/les liste(s) ouverte(s), pas de lookahead pour les listes
 *    "loose") ;
 *  - listes de définition (`: terme`) : le terme est reconnu, la
 *    description (normalement sur les lignes suivantes) n'est pas
 *    supportée ;
 *  - tableaux : cellules et ligne d'en-tête (`||`) reconnues, mais pas le
 *    colspan, l'alignement par cellule/colonne, ni les en-têtes verticaux
 *    (`|_`, `|/`) ;
 *  - pas de macros (`%%macroname`, `%%toc`) : les lignes `%%...` sont
 *    traitées comme des commentaires simples.
 */
object Txt2TagsParser {
    /** [keepBlankLines] : l'aperçu veut CHAQUE ligne vide (en `BlankLines`) ; sinon seules les
     *  lignes vides au-delà de la première sont conservées (la première sépare deux blocs). */
    /** [markdown] : titres `#` et commentaires `<!-- -->` seulement, sans les `=`, `+`, `%` de
     *  txt2tags ; sinon txt2tags (titres `#` compris, extension Zettelium). */
    fun parse(source: String, keepBlankLines: Boolean = false, markdown: Boolean = false): List<Block> =
        Session(keepBlankLines, markdown).run { parse(source) }

    private class OpenList(
        val indent: Int,
        val ordered: Boolean,
        val isDef: Boolean,
        val items: MutableList<ItemBuilder>,
    )

    private class ItemBuilder(val inlines: List<Inline>) {
        val children = mutableListOf<Block>()
    }

    private class Session(private val keepBlankLines: Boolean, private val markdown: Boolean) {
        private val blocks = mutableListOf<Block>()
        private var paragraphLines = mutableListOf<String>()
        private var commentLines = mutableListOf<String>()
        private val listStack = mutableListOf<OpenList>()
        private var tableRows: MutableList<TableRow>? = null
        private var blankRun = 0

        fun parse(source: String): List<Block> {
            val lines = source.split("\n")
            var i = 0
            while (i < lines.size) {
                val line = lines[i]

                // Lignes vides consécutives -> `BlankLines` (émis seulement si du contenu suit).
                if (Txt2TagsRegexes.blankLine.matches(line)) {
                    blankRun++
                } else {
                    val extra = if (keepBlankLines) blankRun else blankRun - 1
                    if (extra >= 1 && blocks.isNotEmpty()) blocks.add(BlankLines(extra))
                    blankRun = 0
                }

                if (!markdown && Txt2TagsRegexes.blockCommentOpen.matches(line)) {
                    closeEverything()
                    val (collected, next) = consumeBlock(lines, i, Txt2TagsRegexes.blockCommentClose)
                    blocks.add(Comment(collected))
                    i = next
                    continue
                }
                if (Txt2TagsRegexes.blockVerbOpen.matches(line)) {
                    closeEverything()
                    val (collected, next) = consumeBlock(lines, i, Txt2TagsRegexes.blockVerbClose)
                    blocks.add(CodeBlock(collected, CodeBlockKind.VERBATIM))
                    i = next
                    continue
                }
                if (Txt2TagsRegexes.blockRawOpen.matches(line)) {
                    closeEverything()
                    val (collected, next) = consumeBlock(lines, i, Txt2TagsRegexes.blockRawClose)
                    blocks.add(CodeBlock(collected, CodeBlockKind.RAW))
                    i = next
                    continue
                }
                if (Txt2TagsRegexes.blockTaggedOpen.matches(line)) {
                    closeEverything()
                    val (collected, next) = consumeBlock(lines, i, Txt2TagsRegexes.blockTaggedClose)
                    blocks.add(CodeBlock(collected, CodeBlockKind.TAGGED))
                    i = next
                    continue
                }

                val oneLineVerb = Txt2TagsRegexes.oneLineVerb.find(line)
                if (oneLineVerb != null) {
                    closeEverything()
                    blocks.add(CodeBlock(listOf(line.substring(oneLineVerb.range.last + 1)), CodeBlockKind.VERBATIM))
                    i++
                    continue
                }
                val oneLineRaw = Txt2TagsRegexes.oneLineRaw.find(line)
                if (oneLineRaw != null) {
                    closeEverything()
                    blocks.add(CodeBlock(listOf(line.substring(oneLineRaw.range.last + 1)), CodeBlockKind.RAW))
                    i++
                    continue
                }
                val oneLineTagged = Txt2TagsRegexes.oneLineTagged.find(line)
                if (oneLineTagged != null) {
                    closeEverything()
                    blocks.add(CodeBlock(listOf(line.substring(oneLineTagged.range.last + 1)), CodeBlockKind.TAGGED))
                    i++
                    continue
                }

                if (Txt2TagsRegexes.blankLine.matches(line)) {
                    closeEverything()
                    i++
                    continue
                }

                if (isCommentLine(line, markdown)) {
                    flushParagraph()
                    closeAllLists()
                    closeTable()
                    commentLines.add(line)
                    i++
                    continue
                }

                val bar = Txt2TagsRegexes.bar.find(line)
                if (bar != null) {
                    closeEverything()
                    blocks.add(HorizontalRule(bar.groupValues[2][0]))
                    i++
                    continue
                }

                val heading = matchHeading(line)
                if (heading != null) {
                    closeEverything()
                    blocks.add(heading)
                    i++
                    continue
                }

                if (handleListLine(line)) {
                    flushParagraph()
                    closeTable()
                    flushComment()
                    i++
                    continue
                }

                if (Txt2TagsRegexes.table.containsMatchIn(line)) {
                    flushParagraph()
                    closeAllLists()
                    flushComment()
                    (tableRows ?: mutableListOf<TableRow>().also { tableRows = it }).add(parseTableRow(line))
                    i++
                    continue
                }

                // Paragraphe (bloc par défaut) : referme listes/tableau/commentaires en
                // cours, mais PAS le paragraphe déjà ouvert (continuation).
                closeAllLists()
                closeTable()
                flushComment()
                paragraphLines.add(line)
                i++
            }
            closeEverything()
            return blocks
        }

        private fun closeEverything() {
            flushParagraph()
            closeAllLists()
            closeTable()
            flushComment()
        }

        private fun flushParagraph() {
            if (paragraphLines.isEmpty()) return
            val text = paragraphLines.joinToString(" ")
            paragraphLines = mutableListOf()
            blocks.add(Paragraph(Txt2TagsInline.parse(text, markdown = markdown)))
        }

        private fun flushComment() {
            if (commentLines.isEmpty()) return
            val lines = commentLines
            commentLines = mutableListOf()
            blocks.add(Comment(lines))
        }

        private fun closeTable() {
            val rows = tableRows ?: return
            tableRows = null
            if (rows.isNotEmpty()) blocks.add(Table(rows))
        }

        private fun closeAllLists() {
            while (listStack.isNotEmpty()) popListFrame()
        }

        private fun popListFrame() {
            val frame = listStack.removeAt(listStack.size - 1)
            val block: Block = if (frame.isDef) {
                DefinitionList(frame.items.map { DefinitionItem(it.inlines, emptyList()) })
            } else {
                ListNode(frame.ordered, frame.items.map { ListItem(it.inlines, it.children) })
            }
            val parent = listStack.lastOrNull()
            val parentItem = parent?.items?.lastOrNull()
            if (parentItem != null) {
                parentItem.children.add(block)
            } else {
                blocks.add(block)
            }
        }

        private fun markerMatches(frame: OpenList, marker: Char): Boolean = when (marker) {
            '-' -> !frame.isDef && !frame.ordered
            '+' -> !frame.isDef && frame.ordered
            ':' -> frame.isDef
            else -> false
        }

        private fun handleListLine(line: String): Boolean {
            val closeMatch = Txt2TagsRegexes.listClose.find(line)
            if (closeMatch != null && listStack.isNotEmpty()) {
                val indent = closeMatch.groupValues[1].length
                val marker = closeMatch.groupValues[2][0]
                val top = listStack.last()
                if (top.indent == indent && markerMatches(top, marker)) {
                    popListFrame()
                    return true
                }
            }

            val listMatch = Txt2TagsRegexes.list.find(line)
            val numMatch = if (listMatch == null) Txt2TagsRegexes.numlist.find(line) else null
            val defMatch = if (listMatch == null && numMatch == null) Txt2TagsRegexes.deflist.find(line) else null
            val match = listMatch ?: numMatch ?: defMatch ?: return false

            val indent = match.groupValues[1].length
            val isDef = defMatch != null
            val ordered = numMatch != null
            val content = if (isDef) match.groupValues[3] else line.substring(match.range.last + 1)

            while (listStack.isNotEmpty() && listStack.last().indent > indent) popListFrame()
            val top = listStack.lastOrNull()
            if (top != null && top.indent == indent && (top.isDef != isDef || top.ordered != ordered)) {
                popListFrame()
            }
            if (listStack.isEmpty() || listStack.last().indent < indent) {
                listStack.add(OpenList(indent, ordered, isDef, mutableListOf()))
            }

            listStack.last().items.add(ItemBuilder(Txt2TagsInline.parse(content.trim(), markdown = markdown)))
            return true
        }

        private fun matchHeading(line: String): Heading? {
            CustomSyntax.active?.let { custom ->
                return custom.heading.find(line)?.let { m ->
                    Heading(
                        level = m.groupValues[1].length,
                        inlines = Txt2TagsInline.parse(m.groupValues[2].trim(), markdown = markdown),
                        label = null,
                        numbered = true,
                    )
                }
            }
            Txt2TagsRegexes.title.takeUnless { markdown }?.find(line)?.let { m ->
                return Heading(
                    level = m.groupValues[1].length,
                    inlines = Txt2TagsInline.parse(m.groupValues[2].trim(), markdown = markdown),
                    label = m.groupValues[3].ifEmpty { null },
                    numbered = true,
                )
            }
            Txt2TagsRegexes.numtitle.takeUnless { markdown }?.find(line)?.let { m ->
                return Heading(
                    level = m.groupValues[1].length,
                    inlines = Txt2TagsInline.parse(m.groupValues[2].trim(), markdown = markdown),
                    label = m.groupValues[3].ifEmpty { null },
                    numbered = false,
                )
            }
            Txt2TagsRegexes.markdownHeading.find(line)?.let { m ->
                return Heading(
                    level = m.groupValues[1].length,
                    inlines = Txt2TagsInline.parse(m.groupValues[2].trim(), markdown = markdown),
                    label = null,
                    numbered = true,
                )
            }
            return null
        }

        /** Table simplifiée : cellules séparées par " | ", "||" en tête = ligne d'en-tête. */
        private fun parseTableRow(rawLine: String): TableRow {
            var line = rawLine.trimStart(' ').removePrefix("|")
            val isHeader = line.startsWith("|")
            if (isHeader) line = line.removePrefix("|")
            line = line.removePrefix(" ").trim()
            if (line.endsWith("|")) line = line.removeSuffix("|").trim()
            val cellTexts = if (line.isEmpty()) emptyList() else line.split(" | ")
            val cells = cellTexts.map { TableCell(Txt2TagsInline.parse(it.trim(), markdown = markdown)) }
            return TableRow(cells, isHeader)
        }

        private fun consumeBlock(lines: List<String>, start: Int, closeRegex: Regex): Pair<List<String>, Int> {
            val collected = mutableListOf<String>()
            var i = start + 1
            while (i < lines.size && !closeRegex.matches(lines[i])) {
                collected.add(lines[i])
                i++
            }
            val next = if (i < lines.size) i + 1 else i
            return collected to next
        }
    }
}

/** Ligne de commentaire dans la syntaxe préférée. */
fun isCommentLine(line: String, markdown: Boolean): Boolean =
    if (CustomSyntax.active != null) CustomSyntax.commentPrefix()?.let { line.startsWith(it) } ?: false
    else if (markdown) Txt2TagsRegexes.htmlCommentLine.matches(line) else line.startsWith("%")
