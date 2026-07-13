package com.zettelium.app.data.storage

/**
 * Extraction des `#tag` inline pour l'indexation FTS (PLAN.md section 2,
 * "Tags"). Pas une syntaxe txt2tags — convention propre à Zettelium,
 * appliquée sur le texte brut, pas sur l'AST du parseur.
 *
 * `#` ne doit être ni précédé d'un caractère de mot ni d'un autre `#`
 * (exclut les ancres d'URL `page#section` et les marqueurs de titre
 * markdown `## Titre`, qui ont un espace après le `#` de toute façon et ne
 * matcheraient pas `TAG_CHARS` juste après).
 */
object TagExtractor {
    private val TAG_REGEX = Regex("(?<![\\w#])#([\\p{L}0-9_-]+)")

    fun extract(content: String): Set<String> =
        TAG_REGEX.findAll(content).map { it.groupValues[1] }.toSet()
}
