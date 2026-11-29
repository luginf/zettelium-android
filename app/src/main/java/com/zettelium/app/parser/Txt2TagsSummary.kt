package com.zettelium.app.parser

/**
 * Aplatit une liste d'[Inline] en texte brut (sans marqueurs de formatage) —
 * utilisé pour le titre indexé (`data/storage/Indexer.kt`) et pour tout
 * endroit qui a besoin d'un résumé texte plutôt que de l'AST.
 */
fun plainText(inlines: List<Inline>): String = buildString {
    for (inline in inlines) {
        when (inline) {
            is Text -> append(inline.text)
            is Bold -> append(plainText(inline.children))
            is Italic -> append(plainText(inline.children))
            is Underline -> append(plainText(inline.children))
            is Strike -> append(plainText(inline.children))
            is Mono -> append(inline.text)
            is RawInline -> append(inline.text)
            is TaggedInline -> append(inline.text)
            is Link -> append(plainText(inline.label))
            is ZkLink -> append(inline.target)
            is HashTag -> append("#" + inline.name)
            is Image -> append(inline.path)
        }
    }
}

/**
 * Titre indexé d'une note : premier titre trouvé, sinon premier paragraphe
 * non vide, sinon [fallback] (typiquement le nom de fichier) — voir
 * PLAN.md section 3, modèle de données `Note.title`.
 */
fun extractTitle(blocks: List<Block>, fallback: String): String {
    blocks.filterIsInstance<Heading>()
        .map { plainText(it.inlines).trim() }
        .firstOrNull { it.isNotEmpty() }
        ?.let { return it }
    blocks.filterIsInstance<Paragraph>()
        .map { plainText(it.inlines).trim() }
        .firstOrNull { it.isNotEmpty() }
        ?.let { return it }
    return fallback
}

/** Premier titre de niveau 1 (`= titre =` ou `# titre`, selon le balisage), sinon `null`. */
fun levelOneTitle(source: String, markdown: Boolean): String? =
    Txt2TagsParser.parse(source, markdown = markdown)
        .filterIsInstance<Heading>()
        .firstOrNull { it.level == 1 }
        ?.let { plainText(it.inlines).trim() }
        ?.ifEmpty { null }
