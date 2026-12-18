package com.zettelium.app.ui

import android.text.Editable
import android.text.TextUtils
import android.text.Spannable
import android.graphics.Canvas
import android.graphics.Paint
import android.text.style.ForegroundColorSpan
import android.text.style.ReplacementSpan
import android.text.style.RelativeSizeSpan
import com.zettelium.app.parser.Txt2TagsRegexes
import com.zettelium.app.parser.CustomSyntax
import com.zettelium.app.parser.isCommentLine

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
 *
 * Exception à "par ligne" : les blocs de code (```` ``` ````/`"""`/`'''`, voir
 * [codeBlockCloseFor]) portent un état minimal (ouvert/fermé) d'une itération à l'autre de
 * la boucle — demande utilisateur explicite ("ne pas interpréter markdown/txt2tags à
 * l'intérieur d'un bloc de code") : sans ça, du texte comme `**gras**` à l'intérieur d'un
 * bloc de code recevrait quand même une coloration markup, alors que le parseur/l'aperçu le
 * traitent déjà comme du texte opaque ([com.zettelium.app.ui.PreviewScreen.CodeBlockView]).
 */
private val MARKUP_REGEXES = listOf(
    Txt2TagsRegexes.fontBold,
    Txt2TagsRegexes.fontItalic,
    Txt2TagsRegexes.fontUnderline,
    Txt2TagsRegexes.fontStrike,
)

private val MARKDOWN_MARKUP_REGEXES = listOf(
    Txt2TagsRegexes.fontBold,
    Txt2TagsRegexes.markdownItalic,
    Txt2TagsRegexes.fontUnderline,
    Txt2TagsRegexes.markdownStrike,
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
private fun headingLevel(line: String, markdown: Boolean): Int? {
    CustomSyntax.active?.let { return it.heading.find(line)?.groupValues?.get(1)?.length }
    Txt2TagsRegexes.title.takeUnless { markdown }?.find(line)?.let { return it.groupValues[1].length }
    Txt2TagsRegexes.numtitle.takeUnless { markdown }?.find(line)?.let { return it.groupValues[1].length }
    Txt2TagsRegexes.markdownHeading.find(line)?.let { return it.groupValues[1].length }
    return null
}

/** Regex de FERMETURE si [line] ouvre un bloc de code (```` ``` ````/`"""`/`'''`), sinon
 *  `null` — même trio de délimiteurs que `Txt2TagsParser`, réutilisé ici pour que l'éditeur
 *  cesse d'interpréter le contenu d'un bloc de code (titres/commentaires/gras/italique/...)
 *  exactement là où le parseur bloc le ferait, pas d'interprétation markdown ni txt2tags à
 *  l'intérieur. */
private fun codeBlockCloseFor(line: String): Regex? = when {
    Txt2TagsRegexes.blockVerbOpen.matches(line) -> Txt2TagsRegexes.blockVerbClose
    Txt2TagsRegexes.blockRawOpen.matches(line) -> Txt2TagsRegexes.blockRawClose
    Txt2TagsRegexes.blockTaggedOpen.matches(line) -> Txt2TagsRegexes.blockTaggedClose
    else -> null
}

fun computeSyntaxSpans(
    text: String,
    headingColorInt: Int,
    commentColorInt: Int,
    markupColorInt: Int,
    markdown: Boolean = false,
): List<SyntaxSpanData> {
    val spans = mutableListOf<SyntaxSpanData>()
    var lineStart = 0
    // Bloc de code en cours (voir [codeBlockCloseFor]) : aucune ligne à l'intérieur — ni la
    // ligne d'ouverture, ni celle de fermeture — ne reçoit de span. Une seule passe, état
    // porté par cette variable plutôt qu'un pré-calcul séparé des plages : suffisant, la
    // boucle est déjà séquentielle ligne par ligne.
    var codeBlockClose: Regex? = null
    while (lineStart <= text.length) {
        val lineEnd = text.indexOf('\n', lineStart).let { if (it < 0) text.length else it }
        if (lineEnd > lineStart) {
            val line = text.substring(lineStart, lineEnd)
            if (codeBlockClose != null) {
                if (codeBlockClose!!.matches(line)) codeBlockClose = null
            } else {
                val closesNewBlock = codeBlockCloseFor(line)
                if (closesNewBlock != null) {
                    codeBlockClose = closesNewBlock
                } else if (
                    !Txt2TagsRegexes.oneLineVerb.containsMatchIn(line) &&
                    !Txt2TagsRegexes.oneLineRaw.containsMatchIn(line) &&
                    !Txt2TagsRegexes.oneLineTagged.containsMatchIn(line)
                ) {
                    val isComment = isCommentLine(line, markdown)
                    val level = if (isComment) null else headingLevel(line, markdown)
                    when {
                        isComment -> spans.add(SyntaxSpanData(lineStart, lineEnd, false, false, commentColorInt))
                        level != null -> spans.add(SyntaxSpanData(lineStart, lineEnd, true, false, headingColorInt, level))
                        else -> for (regex in CustomSyntax.active?.markupRegexes ?: if (markdown) MARKDOWN_MARKUP_REGEXES else MARKUP_REGEXES) {
                            for (m in regex.findAll(line)) {
                                val ms = lineStart + m.range.first
                                val me = (lineStart + m.range.last + 1).coerceAtMost(text.length)
                                if (ms < me) spans.add(SyntaxSpanData(ms, me, false, true, markupColorInt))
                            }
                        }
                    }
                }
            }
        }
        if (lineEnd >= text.length) break
        lineStart = lineEnd + 1
    }
    return spans
}

/** Tabulation visible : le pas de tabulation d'Android (20 px) est invisible en gros corps ; flèche sur 4 espaces. */
class TabArrowSpan : ReplacementSpan() {
    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int =
        (4 * paint.measureText(" ")).toInt()

    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val width = 4 * paint.measureText(" ")
        val arrowWidth = paint.measureText("\u2192")
        val color = paint.color
        paint.color = (color and 0x00FFFFFF) or (0x80 shl 24)
        canvas.drawText("\u2192", x + (width - arrowWidth) / 2, y.toFloat(), paint)
        paint.color = color
    }
}

private const val MAX_TAB_SPANS = 3000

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
    editable.getSpans(0, editable.length, TabArrowSpan::class.java).forEach { editable.removeSpan(it) }
    var tab = TextUtils.indexOf(editable, '\t')
    var count = 0
    while (tab >= 0 && count++ < MAX_TAB_SPANS) {
        editable.setSpan(TabArrowSpan(), tab, tab + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        tab = TextUtils.indexOf(editable, '\t', tab + 1)
    }
}