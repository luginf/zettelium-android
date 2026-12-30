package com.zettelium.app.ui

/**
 * Fonction pure pour la recherche dans le texte en cours d'édition (barre de
 * recherche de `EditorScreen.kt`, menu "Plus d'actions" -> "Rechercher") —
 * pas de dépendance à `EditText`, même esprit que `EditorFormatting.kt`.
 * Contrairement à zettelium-web (overlay `<pre>` avec des spans
 * `hl-search`), ici le `FlingEditText` natif affiche déjà sa propre
 * sélection en surbrillance : nul besoin de peindre TOUTES les
 * correspondances, seule la position de chacune est nécessaire pour y
 * déplacer la sélection (`EditText.setSelection(start, end)`).
 */
object EditorSearch {

    /** Décalages de caractère (insensible à la casse) de chaque occurrence de [query] dans [text]. */
    fun findMatches(text: String, query: String): List<Int> {
        if (query.isEmpty()) return emptyList()
        val matches = mutableListOf<Int>()
        var pos = 0
        while (true) {
            val idx = text.indexOf(query, pos, ignoreCase = true)
            if (idx == -1) break
            matches.add(idx)
            pos = idx + query.length
        }
        return matches
    }

    /** Tout remplacer (texte littéral) : nouveau texte et nombre de remplacements. */
    fun replaceAll(text: String, query: String, replacement: String): Pair<String, Int> {
        val matches = findMatches(text, query)
        if (matches.isEmpty()) return text to 0
        val out = StringBuilder()
        var from = 0
        for (start in matches) {
            out.append(text, from, start).append(replacement)
            from = start + query.length
        }
        out.append(text, from, text.length)
        return out.toString() to matches.size
    }

    /** [start] : correspondance à sélectionner ensuite, -1 s'il n'en reste aucune. */
    data class Step(val text: String, val start: Int, val replaced: Boolean)

    /** Remplace la sélection si elle est une correspondance, sinon va seulement à la suivante. */
    fun replaceNext(text: String, selStart: Int, selEnd: Int, query: String, replacement: String): Step {
        if (query.isEmpty()) return Step(text, -1, false)
        val hit = selEnd - selStart == query.length && text.regionMatches(selStart, query, 0, query.length, ignoreCase = true)
        val newText = if (hit) text.replaceRange(selStart, selEnd, replacement) else text
        val from = if (hit) selStart + replacement.length else selStart
        val matches = findMatches(newText, query)
        return Step(newText, matches.firstOrNull { it >= from } ?: matches.firstOrNull() ?: -1, hit)
    }
}
