package com.zettelium.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.GestureDetector
import android.view.MotionEvent
import android.widget.EditText
import android.widget.OverScroller

/**
 * EditText avec défilement à inertie ("fling") et curseur dessiné à la main.
 * Porté depuis writhdeck-android (`EditorScreen.kt:127-294`) — voir CLAUDE.md,
 * section "Réutilisation".
 *
 * Un EditText multi-lignes simple défile 1:1 avec le geste de glissement et
 * s'arrête net au relâchement — pas d'inertie, contrairement à ScrollView.
 * L'envelopper dans un ScrollView réglerait ça, mais forcerait la mesure de
 * la hauteur totale du contenu, ce qui annule le rendu "lignes visibles
 * seulement" de `DynamicLayout` et ralentit à nouveau les gros fichiers
 * (500 Ko+). Le fling est donc piloté ici directement via un `OverScroller`
 * sur le `scrollY` de l'EditText, comme le fait ScrollView en interne.
 */
class FlingEditText(context: Context) : EditText(context) {
    private val scroller = OverScroller(context)
    var selectionChangeListener: (() -> Unit)? = null

    // Curseur dessiné nous-mêmes dans onDraw plutôt que de compter sur le curseur natif :
    //  - curseur bloc (façon terminal) : dimensionné exactement à la largeur du glyphe
    //    sous le curseur (polices proportionnelles) et ce glyphe inversé (dessiné dans
    //    la couleur de fond par-dessus le bloc plein) ;
    //  - curseur normal : le curseur natif est une ligne de ~1px quasi invisible, on
    //    dessine donc une barre plus épaisse (2dp) dans la couleur de premier plan.
    // Le curseur est confiné à la boîte du glyphe (baseline + ascent..descent), pas à
    // toute la hauteur de ligne, pour ne jamais déborder dans l'interligne.
    private var blockCursorOn = false
    private var blockCursorFill = 0
    private var blockCursorTextColor = 0
    private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val caretWidthPx = (2f * resources.displayMetrics.density).coerceAtLeast(2f)

    fun setBlockCursor(enabled: Boolean, fillColor: Int, textColor: Int) {
        blockCursorOn = enabled
        blockCursorFill = fillColor
        blockCursorTextColor = textColor
        // Le curseur est toujours dessiné nous-mêmes (bloc ou barre épaisse) — masquer le natif.
        isCursorVisible = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!isFocused) return
        // Seul un curseur sans sélection est dessiné ; une sélection utilise le surlignage normal.
        val pos = selectionStart
        if (pos < 0 || pos != selectionEnd) return
        val l = layout ?: return
        val line = l.getLineForOffset(pos)
        val baseline = l.getLineBaseline(line).toFloat()

        // Si le curseur est sur une ligne de titre avec un SyntaxSizeSpan, on adapte la
        // hauteur du curseur à la taille réelle du glyphe rendu.
        val sizeProportion = editableText
            ?.getSpans(pos, pos, SyntaxSizeSpan::class.java)
            ?.firstOrNull()?.sizeChange ?: 1f
        val fm = if (sizeProportion != 1f)
            Paint(paint).apply { textSize = paint.textSize * sizeProportion }.fontMetrics
        else
            paint.fontMetrics
        val top = baseline + fm.ascent
        val bottom = baseline + fm.descent
        val left = l.getPrimaryHorizontal(pos)

        canvas.save()
        canvas.translate(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat())
        if (blockCursorOn) {
            val text = text
            val hasGlyph = text != null && pos < text.length && text[pos] != '\n' &&
                l.getLineForOffset(pos + 1) == line
            val right = if (hasGlyph) l.getPrimaryHorizontal(pos + 1)
                        else left + paint.measureText("e") * sizeProportion
            cursorPaint.set(paint)
            if (sizeProportion != 1f) cursorPaint.textSize = paint.textSize * sizeProportion
            cursorPaint.color = blockCursorFill
            canvas.drawRect(left, top, right, bottom, cursorPaint)
            if (hasGlyph) {
                cursorPaint.color = blockCursorTextColor
                canvas.drawText(text!!, pos, pos + 1, left, baseline, cursorPaint)
            }
        } else {
            cursorPaint.set(paint)
            cursorPaint.color = blockCursorFill
            canvas.drawRect(left, top, left + caretWidthPx, bottom, cursorPaint)
        }
        canvas.restore()
    }

    /**
     * Copier/couper/coller en texte brut uniquement (retour utilisateur : les titres
     * collés — voire recollés depuis Zettelium lui-même — s'affichaient parfois avec une
     * taille/couleur héritée du texte source, superposée à la coloration syntaxique
     * recalculée par-dessus). Le comportement natif d'`EditText` copie le `Spanned` réel
     * (donc avec les spans de coloration `SyntaxHeadingSpan`/`SyntaxSizeSpan` appliqués
     * visuellement par [applySyntaxSpansToEditable]) dans le presse-papier système ; coller
     * réinsère ces spans (ou ceux d'une source externe quelconque) tels quels dans
     * l'`Editable`, où ils s'ajoutent à — plutôt que remplacent — les spans recalculés
     * ensuite (`RelativeSizeSpan` empilés = tailles multipliées entre elles, d'où un titre
     * "beaucoup plus gros" que prévu). Un aller-retour hors de l'éditeur "corrigeait" le
     * symptôme uniquement parce que `FlingEditText` est recréé avec `setText()` sur
     * `EditorState.Loaded.content`, une `String` simple sans aucun span (voir
     * `EditorViewModel.updateContent`, qui appelle `.toString()` sur l'`Editable`).
     * Couper/copier écrit directement une sélection en texte brut sur le presse-papier
     * (`ClipData.newPlainText`, jamais le `Spanned` sous-jacent) ; coller redirige vers
     * `pasteAsPlainText` (mécanisme standard AndroidX/plateforme, disponible depuis l'API 23
     * — minSdk 26 ici) plutôt que `paste`, qui dépouille tout span externe éventuel avant
     * insertion. La coloration syntaxique de la zone collée est de toute façon recalculée
     * peu après par [applySyntaxSpansToEditable] (debounce 300 ms, `EditorScreen`) — seule
     * source de vérité pour l'apparence, jamais le presse-papier.
     */
    override fun onTextContextMenuItem(id: Int): Boolean {
        val start = selectionStart
        val end = selectionEnd
        return when (id) {
            android.R.id.copy, android.R.id.cut -> {
                if (start < 0 || end < 0 || start == end) return super.onTextContextMenuItem(id)
                val from = minOf(start, end)
                val to = maxOf(start, end)
                val plain = text?.subSequence(from, to)?.toString() ?: return super.onTextContextMenuItem(id)
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText(null, plain))
                if (id == android.R.id.cut) editableText?.replace(from, to, "")
                true
            }
            android.R.id.paste -> super.onTextContextMenuItem(android.R.id.pasteAsPlainText)
            else -> super.onTextContextMenuItem(id)
        }
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        invalidate()
        selectionChangeListener?.invoke()
    }

    override fun onFocusChanged(focused: Boolean, direction: Int, previouslyFocusedRect: android.graphics.Rect?) {
        super.onFocusChanged(focused, direction, previouslyFocusedRect)
        invalidate()
    }

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (hasSelection()) return false
            val layout = layout ?: return false
            val visibleHeight = height - totalPaddingTop - totalPaddingBottom
            val maxScrollY = (layout.height - visibleHeight).coerceAtLeast(0)
            if (maxScrollY <= 0) return false
            scroller.fling(scrollX, scrollY, 0, -velocityY.toInt(), 0, 0, 0, maxScrollY)
            postInvalidateOnAnimation()
            return true
        }
    })

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN && !scroller.isFinished) {
            scroller.abortAnimation()
        }
        gestureDetector.onTouchEvent(event)
        return super.onTouchEvent(event)
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scrollX, scroller.currY)
            postInvalidateOnAnimation()
        } else {
            super.computeScroll()
        }
    }
}
