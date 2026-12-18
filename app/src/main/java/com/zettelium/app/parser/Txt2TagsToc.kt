package com.zettelium.app.parser

/**
 * Une entrée de table des matières : titre, niveau, et position (offset de
 * caractère depuis le début du document) de la ligne de titre correspondante.
 */
data class TocEntry(val level: Int, val title: String, val charOffset: Int)

/**
 * Table des matières d'un document txt2tags — reprend exactement la même
 * détection de titre que `Txt2TagsParser.matchHeading` (même banque de
 * regex `Txt2TagsRegexes`, même ordre de précédence title/numtitle/
 * markdownHeading), pour garantir que les entrées correspondent 1 pour 1 et
 * dans le même ordre aux blocs `Heading` produits par le parseur (voir
 * `EditorScreen.kt`, qui s'appuie sur cette correspondance pour faire
 * défiler l'aperçu jusqu'au bon bloc).
 *
 * Volontairement **pas** modélisé comme un champ de position sur `Heading`
 * lui-même : `Heading` est une `data class` comparée par égalité structurelle
 * dans les tests (`Txt2TagsParserTest`), y ajouter une position casserait ces
 * comparaisons pour un gain marginal. Un scan séparé, léger, suffit.
 */
object Txt2TagsToc {
    fun build(source: String, markdown: Boolean = false): List<TocEntry> {
        val entries = mutableListOf<TocEntry>()
        var offset = 0
        for (line in source.split("\n")) {
            matchHeadingEntry(line, offset, markdown)?.let { entries.add(it) }
            offset += line.length + 1
        }
        return entries
    }

    // Pas de filtre sur un titre vide : `Txt2TagsParser.matchHeading` n'en applique
    // aucun et produit toujours un bloc `Heading`, même vide — la correspondance 1
    // pour 1 entre entrées de TOC et blocs `Heading` (voir doc de classe ci-dessus)
    // exige exactement le même critère des deux côtés.
    private fun matchHeadingEntry(line: String, offset: Int, markdown: Boolean): TocEntry? {
        CustomSyntax.active?.let { custom ->
            return custom.heading.find(line)?.let { m -> TocEntry(m.groupValues[1].length, m.groupValues[2].trim(), offset) }
        }
        Txt2TagsRegexes.title.takeUnless { markdown }?.find(line)?.let { m ->
            return TocEntry(m.groupValues[1].length, m.groupValues[2].trim(), offset)
        }
        Txt2TagsRegexes.numtitle.takeUnless { markdown }?.find(line)?.let { m ->
            return TocEntry(m.groupValues[1].length, m.groupValues[2].trim(), offset)
        }
        Txt2TagsRegexes.markdownHeading.find(line)?.let { m ->
            return TocEntry(m.groupValues[1].length, m.groupValues[2].trim(), offset)
        }
        return null
    }
}
