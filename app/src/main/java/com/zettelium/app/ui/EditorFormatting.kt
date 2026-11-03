package com.zettelium.app.ui

import com.zettelium.app.parser.Txt2TagsChecklist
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

    private data class ListMarker(val prefix: String, val content: String)

    /** Reconnaît une ligne de liste txt2tags (`-`/`+`/`:`) et sépare son marqueur (indent
     *  compris) de son contenu — réutilisé par [continueListOnNewline]. `null` si [line]
     *  n'est pas un item de liste. Essaie d'abord la grammaire d'OUVERTURE du parseur
     *  ([Txt2TagsRegexes.list]/`numlist`/`deflist`, qui exige un contenu non vide après le
     *  marqueur), puis [Txt2TagsRegexes.listClose] (marqueur seul, sans contenu — la même
     *  regex que le parseur utilise pour repérer la fin d'une liste) : sans ce second essai,
     *  une ligne "- " vide ne serait reconnue comme item de liste par aucune des trois
     *  premières regex (leur lookahead exige un caractère non-espace après le marqueur), donc
     *  jamais comme un item à la fois "liste" ET "vide" — cassant la sortie de liste sur item
     *  vide de [continueListOnNewline]. */
    private fun listMarkerOf(line: String): ListMarker? {
        Txt2TagsRegexes.list.find(line)?.let { m ->
            return ListMarker(line.substring(0, m.range.last + 1), line.substring(m.range.last + 1).trim())
        }
        Txt2TagsRegexes.numlist.find(line)?.let { m ->
            return ListMarker(line.substring(0, m.range.last + 1), line.substring(m.range.last + 1).trim())
        }
        Txt2TagsRegexes.deflist.find(line)?.let { m ->
            return ListMarker("${m.groupValues[1]}: ", m.groupValues[3].trim())
        }
        Txt2TagsRegexes.listClose.find(line)?.let { m ->
            val marker = m.groupValues[2]
            return ListMarker("${m.groupValues[1]}$marker ", "")
        }
        return null
    }

    /**
     * Continuation automatique du marqueur de liste à l'Entrée : [text]/[cursor] = texte et
     * position du curseur juste APRÈS l'insertion d'un unique "\n" par l'utilisateur (voir
     * `EditorScreen`, `TextWatcher.onTextChanged` — ne doit être appelé que pour une frappe
     * Entrée isolée, jamais un collage multi-lignes). Si la ligne qui vient de se terminer
     * est un item de liste NON VIDE, reconduit le même marqueur (indent/type identiques) sur
     * la nouvelle ligne ; si elle ne contenait QUE le marqueur (item vide), le retire au lieu
     * de le reconduire — convention "ligne vide = sortir de la liste" (Notion, Markor, etc.),
     * plutôt que d'empiler des marqueurs vides indéfiniment. `null` si la ligne précédente
     * n'était pas un item de liste (rien à faire, laisser le "\n" tel quel).
     *
     * Cas particulier des cases à cocher (`- [ ] tâche`, [Txt2TagsChecklist]) — demande
     * utilisateur explicite : continuer un item non ordonné qui EST une case à cocher insère
     * une case FRAÎCHE (toujours décochée, `"[ ] "`) sur la ligne suivante plutôt que de
     * répéter juste `"- "` (qui perdrait la convention case à cocher dès le deuxième item) ;
     * un item "vide" au sens de la sortie de liste devient alors "case sans libellé" plutôt
     * que "rien après le marqueur". Restreint aux listes non ordonnées (marqueur `-`) — même
     * restriction que le rendu preview (`PreviewScreen.checkboxOf`), une liste numérotée/de
     * définition n'a pas vocation à porter des cases.
     */
    fun continueListOnNewline(text: String, cursor: Int): Pair<String, Int>? {
        if (cursor <= 0 || text.getOrNull(cursor - 1) != '\n') return null
        val prevLineEnd = cursor - 1
        val prevLineStart = text.lastIndexOf('\n', prevLineEnd - 1) + 1
        val marker = listMarkerOf(text.substring(prevLineStart, prevLineEnd)) ?: return null
        val isUnordered = marker.prefix.dropLast(1).lastOrNull() == '-'
        val checkbox = if (isUnordered) Txt2TagsChecklist.parseCheckbox(marker.content) else null
        val isEmpty = if (checkbox != null) checkbox.second.isEmpty() else marker.content.isEmpty()
        return if (isEmpty) {
            (text.substring(0, prevLineStart) + text.substring(cursor)) to prevLineStart
        } else {
            val insertion = if (checkbox != null) marker.prefix + "[ ] " else marker.prefix
            (text.substring(0, cursor) + insertion + text.substring(cursor)) to (cursor + insertion.length)
        }
    }

    private const val LIST_INDENT_UNIT = "  "
    private val LIST_MARKER_LINE = Regex("""^( *)([-+:]) """)

    private fun transformListLines(
        text: String,
        selStart: Int,
        selEnd: Int,
        transform: (line: String, indent: String) -> String,
    ): Triple<String, Int, Int> {
        val start = minOf(selStart, selEnd)
        val end = maxOf(selStart, selEnd)
        val lineStart = text.lastIndexOf('\n', start - 1) + 1
        val lineEndSearch = text.indexOf('\n', end)
        val lineEnd = if (lineEndSearch == -1) text.length else lineEndSearch
        val block = text.substring(lineStart, lineEnd)
        val newLines = block.split("\n").map { line ->
            val match = LIST_MARKER_LINE.find(line)
            if (match != null) transform(line, match.groupValues[1]) else line
        }
        val newBlock = newLines.joinToString("\n")
        val newText = text.substring(0, lineStart) + newBlock + text.substring(lineEnd)
        val delta = newBlock.length - block.length
        return Triple(newText, lineStart, (lineEnd + delta).coerceAtLeast(lineStart))
    }

    /** Ajoute [LIST_INDENT_UNIT] avant le marqueur de chaque ligne de liste (`-`/`+`/`:`)
     *  couverte par la sélection — fait descendre l'item d'un niveau d'imbrication sans
     *  retaper les espaces à la main. Les lignes qui ne sont pas des items de liste sont
     *  laissées telles quelles (pas d'indentation générique de paragraphe). */
    fun indentListLines(text: String, selStart: Int, selEnd: Int): Triple<String, Int, Int> =
        transformListLines(text, selStart, selEnd) { line, _ -> LIST_INDENT_UNIT + line }

    /** Retire jusqu'à [LIST_INDENT_UNIT] d'espaces en tête de chaque ligne de liste
     *  sélectionnée — fait remonter l'item d'un niveau ; sans effet sur une ligne déjà à la
     *  racine (indent 0) ou qui n'est pas un item de liste. */
    fun dedentListLines(text: String, selStart: Int, selEnd: Int): Triple<String, Int, Int> =
        transformListLines(text, selStart, selEnd) { line, indent ->
            line.substring(minOf(indent.length, LIST_INDENT_UNIT.length))
        }
}
