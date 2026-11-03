package com.zettelium.app.ui

/**
 * Marqueur qu'un greffon (voir `~/src/zettelium/zettelium-plugins/CLAUDE.md`) peut inclure UNE
 * FOIS dans le texte qu'il renvoie pour indiquer où repositionner le curseur après application
 * (ex. côté JS : `text.slice(0, cursor) + "== titre ==\n" + PLUGIN_CURSOR_MARKER +
 * text.slice(cursor)`). Absent du résultat : le curseur reste à sa position d'avant
 * l'exécution (clampée à la nouvelle longueur) — comportement historique pour un greffon qui
 * transforme tout le texte sans se soucier du curseur (ex. "Majuscules").
 */
const val PLUGIN_CURSOR_MARKER = "{{cursor}}"

/**
 * Retire [PLUGIN_CURSOR_MARKER] de [result] s'il est présent (seule la première occurrence
 * compte) et calcule la position de curseur correspondante ; sinon renvoie [result]/
 * [fallbackCursor] inchangés (l'appelant clampe [fallbackCursor] à la nouvelle longueur).
 */
fun stripPluginCursorMarker(result: String, fallbackCursor: Int): Pair<String, Int> {
    val index = result.indexOf(PLUGIN_CURSOR_MARKER)
    if (index < 0) return result to fallbackCursor
    val stripped = result.removeRange(index, index + PLUGIN_CURSOR_MARKER.length)
    return stripped to index
}
