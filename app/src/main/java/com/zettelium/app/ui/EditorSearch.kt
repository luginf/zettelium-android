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
}
