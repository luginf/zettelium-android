package com.zettelium.app.ui

import com.zettelium.app.parser.Txt2TagsRegexes

/**
 * Fonctions pures de formatage txt2tags pour le menu contextuel de l'éditeur
 * (long appui / sélection, voir `EditorScreen.kt`) — pas de dépendance à
 * `EditText`, portées (mécanisme, pas la syntaxe) depuis
 * `writhdeck-android/EditorScreen.kt` (`applyInlineMarkerResult`/
 * `applyLineMarkerResult`/`applyHeadingLevel`). Chaque fonction retourne
 * (nouveauTexte, nouvelleSelectionStart, nouvelleSelectionEnd).
 *
 * `toggleHeading` prend un niveau (1-5, comme les titres txt2tags —
 * `Txt2TagsRegexes.title`) : demande utilisateur explicite de retrouver le
 * même menu contextuel que writhdeck-android (H1/H2/H3), pas un seul niveau
 * générique comme dans une première version — voir CLAUDE.md.
 */
object EditorFormatting {

    /** Encadre la sélection avec [marker] des deux côtés ; bascule (retire l'encadrement) s'il est déjà présent. */
    fun wrapInline(text: String, selStart: Int, selEnd: Int, marker: String): Triple<String, Int, Int> {
        val start = minOf(selStart, selEnd)
        val end = maxOf(selStart, selEnd)
        if (start == end) {
            val newText = text.substring(0, start) + marker + marker + text.substring(end)
            val cursor = start + marker.length
            return Triple(newText, cursor, cursor)
        }
        val selected = text.substring(start, end)
        if (selected.length >= marker.length * 2 && selected.startsWith(marker) && selected.endsWith(marker)) {
            val unwrapped = selected.substring(marker.length, selected.length - marker.length)
            val newText = text.substring(0, start) + unwrapped + text.substring(end)
            return Triple(newText, start, start + unwrapped.length)
        }
        val hasMarkerBefore = start >= marker.length && text.substring(start - marker.length, start) == marker
        val hasMarkerAfter = end + marker.length <= text.length && text.substring(end, end + marker.length) == marker
        if (hasMarkerBefore && hasMarkerAfter) {
            val newText = text.substring(0, start - marker.length) + selected + text.substring(end + marker.length)
            val newStart = start - marker.length
            return Triple(newText, newStart, newStart + selected.length)
        }
        val newText = text.substring(0, start) + marker + selected + marker + text.substring(end)
        return Triple(newText, start + marker.length, start + marker.length + selected.length)
    }

    /** Bascule [prefix] en début de chaque ligne (non vide) couverte par la sélection. */
    fun toggleLinePrefix(text: String, selStart: Int, selEnd: Int, prefix: String): Triple<String, Int, Int> {
        val start = minOf(selStart, selEnd)
        val end = maxOf(selStart, selEnd)
        val lineStart = text.lastIndexOf('\n', start - 1) + 1
        val lineEndSearch = text.indexOf('\n', end)
        val lineEnd = if (lineEndSearch == -1) text.length else lineEndSearch
        val block = text.substring(lineStart, lineEnd)
        val lines = block.split("\n")
        val allPrefixed = lines.all { it.isBlank() || it.startsWith(prefix) }
        val newLines = if (allPrefixed) {
            lines.map { if (it.startsWith(prefix)) it.removePrefix(prefix) else it }
        } else {
            lines.map { if (it.isBlank()) it else prefix + it }
        }
        val newBlock = newLines.joinToString("\n")
        val newText = text.substring(0, lineStart) + newBlock + text.substring(lineEnd)
        val delta = newBlock.length - block.length
        return Triple(newText, lineStart, (lineEnd + delta).coerceAtLeast(lineStart))
    }

    /**
     * Bascule la syntaxe de titre txt2tags (`= Titre =`, `== Titre ==`, ...) de
     * niveau [level] (1-5) sur la ligne du curseur. Cliquer le même niveau que
     * celui déjà présent le retire (bascule) ; cliquer un niveau différent
     * convertit (remplace le marqueur) plutôt que d'empiler un second
     * encadrement.
     */
    fun toggleHeading(text: String, selStart: Int, selEnd: Int, level: Int): Triple<String, Int, Int> {
        val marker = "=".repeat(level.coerceIn(1, 5))
        val start = minOf(selStart, selEnd)
        val lineStart = text.lastIndexOf('\n', start - 1) + 1
        val lineEndSearch = text.indexOf('\n', lineStart)
        val lineEnd = if (lineEndSearch == -1) text.length else lineEndSearch
        val line = text.substring(lineStart, lineEnd)
        // Réutilise la grammaire réelle des titres (banque de regex du parseur) plutôt
        // qu'une regex ad hoc : `\1` y impose que le marqueur de fermeture ait la même
        // longueur que celui d'ouverture, ce qu'une regex `(=+)...=+` ne vérifie pas —
        // sans ça, une ligne mal balisée comme "== foo =" (pas un vrai titre pour le
        // parseur) pouvait être détectée à tort comme un titre existant et mal basculée.
        val match = Txt2TagsRegexes.title.find(line)
        val newLine = when {
            match == null -> "$marker ${line.trim()} $marker"
            match.groupValues[1] == marker -> match.groupValues[2].trim()
            else -> {
                val label = match.groupValues[3]
                val labelSuffix = if (label.isNotEmpty()) "[$label]" else ""
                "$marker ${match.groupValues[2].trim()} $marker$labelSuffix"
            }
        }
        val newText = text.substring(0, lineStart) + newLine + text.substring(lineEnd)
        val cursor = lineStart + newLine.length
        return Triple(newText, cursor, cursor)
    }
}
