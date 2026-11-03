package com.zettelium.app.parser

/**
 * AST produit par [Txt2TagsParser] : un document est une liste de [Block].
 * Sert à la fois au rendu preview natif Compose (phase 3) et, plus tard,
 * à l'indexation (titres, tags, liens — phase 4/5).
 */
sealed interface Inline

data class Text(val text: String) : Inline
data class Bold(val children: List<Inline>) : Inline
data class Italic(val children: List<Inline>) : Inline
data class Underline(val children: List<Inline>) : Inline
data class Strike(val children: List<Inline>) : Inline

/** Code inline (`` `code` ``) — contenu verbatim, jamais reparsé pour du formatage imbriqué. */
data class Mono(val text: String) : Inline

/** Texte "brut" (`""texte""`) — passe-plat verbatim façon txt2tags, rendu comme texte simple ici. */
data class RawInline(val text: String) : Inline

/** Texte "tagué" (`''texte''`) — verbatim, destiné aux cibles avec balisage natif ; rendu comme texte simple ici. */
data class TaggedInline(val text: String) : Inline

data class Link(val label: List<Inline>, val target: String) : Inline

/** Lien Zettelkasten `[[cible|zkId]]` (convention Zettelium, pas la syntaxe txt2tags `[label url]`) — voir `ZettelkastenLinks`. */
data class ZkLink(val target: String, val zkId: String) : Inline

/** `#tag` (convention Zettelium, voir `data/storage/TagExtractor.kt`) — [name] sans le `#`. */
data class HashTag(val name: String) : Inline

data class Image(val path: String) : Inline

sealed interface Block

data class Heading(val level: Int, val inlines: List<Inline>, val label: String? = null, val numbered: Boolean = true) : Block
data class Paragraph(val inlines: List<Inline>) : Block

/** Ligne(s) de commentaire (`% ...` ou bloc `%%% ... %%%`) — jamais rendues. */
data class Comment(val lines: List<String>) : Block

data class HorizontalRule(val marker: Char) : Block

/** [count] lignes vides SUPPLÉMENTAIRES (au-delà de la première, qui sépare déjà deux blocs) -
 *  extension Zettelium : txt2tags les ignore, l'aperçu les rend en espace vertical. */
data class BlankLines(val count: Int) : Block

enum class CodeBlockKind { VERBATIM, RAW, TAGGED }
data class CodeBlock(val lines: List<String>, val kind: CodeBlockKind) : Block

data class ListItem(val inlines: List<Inline>, val children: List<Block> = emptyList())
data class ListNode(val ordered: Boolean, val items: List<ListItem>) : Block

data class DefinitionItem(val term: List<Inline>, val description: List<Inline>)
data class DefinitionList(val items: List<DefinitionItem>) : Block

data class TableCell(val inlines: List<Inline>)
data class TableRow(val cells: List<TableCell>, val isHeader: Boolean)
data class Table(val rows: List<TableRow>) : Block
