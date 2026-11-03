package com.zettelium.app.data.storage

import com.zettelium.app.parser.Txt2TagsRegexes

/**
 * Extraction des `#tag` inline pour l'indexation FTS (PLAN.md section 2,
 * "Tags"). Pas une syntaxe txt2tags — convention propre à Zettelium,
 * appliquée sur le texte brut, pas sur l'AST du parseur.
 *
 * Regex partagée avec `Txt2TagsRegexes.hashTag` (utilisée aussi par le rendu cliquable des
 * tags en aperçu, voir `Txt2TagsInline`) — même définition à un seul endroit, pas deux
 * copies qui pourraient diverger.
 */
object TagExtractor {
    fun extract(content: String): Set<String> =
        Txt2TagsRegexes.hashTag.findAll(content).map { it.groupValues[1] }.toSet()
}
