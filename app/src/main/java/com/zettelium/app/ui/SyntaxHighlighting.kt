package com.zettelium.app.ui

import android.text.Editable
import android.text.Spannable
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import com.zettelium.app.parser.Txt2TagsRegexes

/**
 * Coloration syntaxique de l'éditeur : titres, gras/italique/souligné/barré
 * et commentaires, par ligne. Depuis la phase 3, la reconnaissance passe
 * par [Txt2TagsRegexes] — la même banque de regex que celle utilisée par
 * `parser/Txt2TagsParser.kt` — plutôt que par des regex ad-hoc dupliquées
 * ici (c'était le pont temporaire de la phase 2, désormais soldé ; voir
 * SKILLS.md).
 *
 * L'éditeur reste néanmoins une passe "regex par ligne" légère, pas un appel
 * au parseur bloc complet : PLAN.md section 2 vise à terme un moteur basé
 * sur l'AST (spans dérivés des rangs de [com.zettelium.app.parser.Block]),
 * mais ça suppose de faire porter l'offset de chaque bloc/inline par l'AST
 * — pas fait ici pour rester dans le périmètre de la phase 3. Le point
 * important déjà acquis : la syntaxe reconnue (titres, gras, etc.) ne peut
 * plus diverger de celle du parseur, puisqu'elle est pilotée par la même
 * banque de regex.
 */
private val MARKUP_REGEXES = listOf(
    Txt2TagsRegexes.fontBold,
    Txt2TagsRegexes.fontItalic,
    Txt2TagsRegexes.fontUnderline,
    Txt2TagsRegexes.fontStrike,
)

// Marker span classes — used to find and remove old spans without touching unrelated ones.
private class SyntaxHeadingSpan(color: Int) : ForegroundColorSpan(color)
private class SyntaxCommentSpan(color: Int) : ForegroundColorSpan(color)
private class SyntaxMarkupSpan(color: Int) : ForegroundColorSpan(color)
class SyntaxSizeSpan(proportion: Float) : RelativeSizeSpan(proportion)

data class SyntaxSpanData(
    val start: Int,
    val end: Int,
    val isHeading: Boolean,
    val isMarkup: Boolean = false,
    val color: Int,
    val level: Int = 0,
)

/** Niveau du titre si la ligne est un titre txt2tags (`=`/`+`) ou markdown ATX, sinon `null`. */
private fun headingLevel(line: String): Int? {
    Txt2TagsRegexes.title.find(line)?.let { return it.groupValues[1].length }
    Txt2TagsRegexes.numtitle.find(line)?.let { return it.groupValues[1].length }
    Txt2TagsRegexes.markdownHeading.find(line)?.let { return it.groupValues[1].length }
    return null
}

fun computeSyntaxSpans(
    text: String,
    headingColorInt: Int,
    commentColorInt: Int,
    markupColorInt: Int,
): List<SyntaxSpanData> {
    val spans = mutableListOf<SyntaxSpanData>()
    var lineStart = 0
    while (lineStart <= text.length) {
        val lineEnd = text.indexOf('\n', lineStart).let { if (it < 0) text.length else it }
        if (lineEnd > lineStart) {
            val line = text.substring(lineStart, lineEnd)
            val isComment = line.startsWith("%")
            val level = if (isComment) null else headingLevel(line)
            when {
                isComment -> spans.add(SyntaxSpanData(lineStart, lineEnd, false, false, commentColorInt))
                level != null -> spans.add(SyntaxSpanData(lineStart, lineEnd, true, false, headingColorInt, level))
                else -> for (regex in MARKUP_REGEXES) {
                    for (m in regex.findAll(line)) {
                        val ms = lineStart + m.range.first
                        val me = (lineStart + m.range.last + 1).coerceAtMost(text.length)
                        if (ms < me) spans.add(SyntaxSpanData(ms, me, false, true, markupColorInt))
                    }
                }
            }
        }
        if (lineEnd >= text.length) break
        lineStart = lineEnd + 1
    }
    return spans
}

fun applySyntaxSpansToEditable(editable: Editable, spans: List<SyntaxSpanData>) {
    // Retire TOUT `ForegroundColorSpan`/`RelativeSizeSpan` (pas seulement nos propres
    // sous-classes `SyntaxXxxSpan`) avant de réappliquer : l'éditeur ne doit jamais porter
    // de style venu d'ailleurs (collage — voir `FlingEditText.onTextContextMenuItem` pour la
    // prévention à la source — ou tout autre canal non prévu). Un `RelativeSizeSpan` étranger
    // laissé en place s'empilerait avec le nôtre (tailles multipliées entre elles) plutôt que
    // d'être remplacé. La coloration syntaxique est la seule source de style autorisée dans
    // cet `Editable`.
    editable.getSpans(0, editable.length, ForegroundColorSpan::class.java).forEach { editable.removeSpan(it) }
    editable.getSpans(0, editable.length, RelativeSizeSpan::class.java).forEach { editable.removeSpan(it) }
    for (sd in spans) {
        val s = sd.start.coerceIn(0, editable.length)
        val e = sd.end.coerceIn(0, editable.length)
        if (s >= e) continue
        val span = when {
            sd.isHeading -> SyntaxHeadingSpan(sd.color)
            sd.isMarkup -> SyntaxMarkupSpan(sd.color)
            else -> SyntaxCommentSpan(sd.color)
        }
        editable.setSpan(span, s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (sd.isHeading) {
            val proportion = when (sd.level) {
                1 -> 1.8f
                2 -> 1.6f
                3 -> 1.4f
                4 -> 1.2f
                else -> 1.0f
            }
            if (proportion != 1.0f) editable.setSpan(SyntaxSizeSpan(proportion), s, e, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}
