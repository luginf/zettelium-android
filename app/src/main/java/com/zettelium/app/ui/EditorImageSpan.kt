package com.zettelium.app.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Paint.FontMetricsInt
import android.text.Editable
import android.text.Spannable
import android.text.Spanned
import android.text.style.LineBackgroundSpan
import android.text.style.LineHeightSpan
import android.text.style.UpdateLayout
import com.zettelium.app.parser.Attachments

/**
 * Image affichée dans l'éditeur sous une ligne réduite à un lien d'image (réglage
 * `editor_image_preview`) : la dernière ligne couverte reçoit [heightPx] + 2 [gapPx] de plus en
 * bas, et l'image y est dessinée. Le texte n'est pas modifié. [path] : chemin tel qu'écrit.
 * [UpdateLayout] : sans lui, poser ou retirer le span ne remesure pas les lignes, et l'image
 * serait dessinée sur le texte voisin jusqu'à la prochaine frappe.
 */
class EditorImageSpan(
    val path: String,
    private val bitmap: Bitmap,
    val widthPx: Int,
    val heightPx: Int,
    val gapPx: Int,
    /** Multiplicateur d'interligne de l'éditeur : il s'applique aussi à la hauteur ajoutée ici. */
    private val spacing: Float = 1f,
) : LineHeightSpan, LineBackgroundSpan, UpdateLayout {
    val spacingValue: Float get() = spacing
    private val extra get() = ((heightPx + 2 * gapPx) / spacing.coerceAtLeast(0.1f)).toInt()
    private val src = Rect(0, 0, bitmap.width, bitmap.height)
    private val dst = RectF()

    override fun chooseHeight(text: CharSequence, start: Int, end: Int, spanstartv: Int, lineHeight: Int, fm: FontMetricsInt) {
        if (end != (text as Spanned).getSpanEnd(this)) return
        fm.descent += extra
        fm.bottom += extra
    }

    override fun drawBackground(
        canvas: Canvas, paint: Paint, left: Int, right: Int, top: Int, baseline: Int, bottom: Int,
        text: CharSequence, start: Int, end: Int, lineNumber: Int,
    ) {
        if (end != (text as Spanned).getSpanEnd(this)) return
        // Sous le texte de la ligne (le multiplicateur d'interligne ajoute son reste en bas).
        val y = (baseline + paint.descent() + gapPx)
        dst.set(left.toFloat(), y, (left + widthPx).toFloat(), y + heightPx)
        canvas.drawBitmap(bitmap, src, dst, null)
    }
}

/** Taille affichée : pas d'agrandissement, au plus [maxWidthPx] de large et [maxHeightPx] de haut. */
fun editorImageSize(bitmap: Bitmap, maxWidthPx: Int, maxHeightPx: Int): Pair<Int, Int> {
    val scale = minOf(1f, maxWidthPx.toFloat() / bitmap.width, maxHeightPx.toFloat() / bitmap.height)
    return (bitmap.width * scale).toInt().coerceAtLeast(1) to (bitmap.height * scale).toInt().coerceAtLeast(1)
}

/**
 * Pose une [EditorImageSpan] sur chaque ligne d'image de [editable] dont le bitmap est dans
 * [bitmaps] (chemin tel qu'écrit -> bitmap) ; ne touche à rien si c'est déjà le cas.
 */
fun applyEditorImageSpans(editable: Editable, bitmaps: Map<String, Bitmap>, maxWidthPx: Int, maxHeightPx: Int, gapPx: Int, spacing: Float = 1f) {
    val text = editable.toString()
    val wanted = if (maxWidthPx <= 0) emptyList() else Attachments.imageLines(text).filter { it.path in bitmaps }
        .map { Triple(it.start, if (it.end < text.length) it.end + 1 else it.end, it.path) }
    val existing = editable.getSpans(0, editable.length, EditorImageSpan::class.java)
    val current = existing.map { Triple(editable.getSpanStart(it), editable.getSpanEnd(it), it.path) }
    if (current.toSet() == wanted.toSet() && existing.all { it.widthPx <= maxWidthPx && it.spacingValue == spacing }) return
    existing.forEach { editable.removeSpan(it) }
    for ((start, end, path) in wanted) {
        val bitmap = bitmaps.getValue(path)
        val (w, h) = editorImageSize(bitmap, maxWidthPx, maxHeightPx)
        editable.setSpan(EditorImageSpan(path, bitmap, w, h, gapPx, spacing), start, end, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}
