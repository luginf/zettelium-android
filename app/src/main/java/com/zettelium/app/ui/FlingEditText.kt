package com.zettelium.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.view.ActionMode
import android.view.GestureDetector
import android.view.Menu
import android.view.MenuItem
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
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
    init {
        // Porté de writhdeck-android : Autofill/Content Capture n'apportent rien sur un
        // simple document texte, et leur scan initial du contenu contribuait au blocage
        // de plusieurs secondes observé à l'apparition du clavier sur un gros fichier.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO)
        }
    }

    // Défensif (porté de Markor via writhdeck-android) : évite de resservir des événements
    // d'accessibilité en rafale sur un très gros contenu. N'a pas suffi à expliquer/résoudre
    // à lui seul le blocage à l'apparition du clavier côté writhdeck-android (voir son
    // CLAUDE.md) - gardé quand même, sans coût sur un fichier normal.
    override fun sendAccessibilityEventUnchecked(event: android.view.accessibility.AccessibilityEvent) {
        if (length() < 10000) {
            super.sendAccessibilityEventUnchecked(event)
        }
    }

    override fun getAutofillType(): Int {
        return if (length() < 10000) super.getAutofillType() else View.AUTOFILL_TYPE_NONE
    }

    // Défensif : certains IME peuvent réclamer une fenêtre de contexte
    // (getTextBeforeCursor/getTextAfterCursor) très large. Ne coûte rien sur un IME normal
    // et évite qu'un IME gourmand ne scanne tout un gros document à chaque frappe.
    private val maxImeContextChars = 4000

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        val ic = super.onCreateInputConnection(outAttrs) ?: return null
        return object : InputConnectionWrapper(ic, true) {
            override fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? =
                super.getTextBeforeCursor(n.coerceAtMost(maxImeContextChars), flags)
            override fun getTextAfterCursor(n: Int, flags: Int): CharSequence? =
                super.getTextAfterCursor(n.coerceAtMost(maxImeContextChars), flags)
        }
    }

    private val scroller = OverScroller(context)
    var selectionChangeListener: (() -> Unit)? = null

    /** Ctrl+G (clavier physique) : ouvre le menu Greffons. */
    var pluginShortcutListener: (() -> Unit)? = null

    /** Ctrl+H : rechercher et remplacer. */
    var replaceShortcutListener: (() -> Unit)? = null

    override fun onKeyShortcut(keyCode: Int, event: android.view.KeyEvent): Boolean {
        val listener = pluginShortcutListener
        if (keyCode == android.view.KeyEvent.KEYCODE_G && event.isCtrlPressed && listener != null) {
            listener()
            return true
        }
        val replace = replaceShortcutListener
        if (keyCode == android.view.KeyEvent.KEYCODE_H && event.isCtrlPressed && replace != null) {
            replace()
            return true
        }
        return super.onKeyShortcut(keyCode, event)
    }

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
     * — minSdk 25 ici) plutôt que `paste`, qui dépouille tout span externe éventuel avant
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

    // Clic long sur ligne vide : AOSP replie sur "sélectionner toute la ligne"
    // faute de mot, ce qui affiche une barre de surlignage sans rien de
    // sélectionnable. Annuler la sélection elle-même ferme aussi le menu
    // contextuel (testé) — on masque donc juste le surlignage (couleur
    // transparente) quand son contenu est entièrement blanc, sélection et
    // menu restant natifs et fonctionnels.
    private var realHighlightColor = 0

    override fun setHighlightColor(color: Int) {
        realHighlightColor = color
        applyHighlightColor()
    }

    // Faux pendant le constructeur de TextView, qui appelle setHighlightColor avant que le texte existe (API < 26).
    private var constructed = false
    init { constructed = true }

    private fun applyHighlightColor() {
        if (!constructed) { super.setHighlightColor(realHighlightColor); return }
        val from = minOf(selectionStart, selectionEnd)
        val to = maxOf(selectionStart, selectionEnd)
        val blank = from != to && text?.subSequence(from, to)?.toString()?.isBlank() == true
        super.setHighlightColor(if (blank) android.graphics.Color.TRANSPARENT else realHighlightColor)
    }

    // Clic long sur ligne vide : la sélection native "\n" affiche deux poignées sur deux
    // lignes. On la réduit à un simple curseur (comme Markor) et on affiche à la place le
    // menu flottant système Coller / Tout sélectionner, que la réduction ferme sinon.
    private var wasCollapsed = true
    private var blankMenu: ActionMode? = null

    private fun collapseBlankSelection(selStart: Int, selEnd: Int) {
        val from = minOf(selStart, selEnd)
        val to = maxOf(selStart, selEnd)
        if (!wasCollapsed || from == to || text?.subSequence(from, to)?.isBlank() != true) return
        post {
            if (!isAttachedToWindow || selectionStart != from || selectionEnd != to) return@post
            setSelection(from)
            blankMenu = startActionMode(blankMenuCallback, ActionMode.TYPE_FLOATING)
        }
    }

    private val blankMenuCallback = object : ActionMode.Callback2() {
        // Coller / Tout sélectionner d'abord, puis les actions de l'éditeur (titres, case à
        // cocher, date...) déléguées au callback d'insertion posé par `EditorScreen`.
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            if (clipboard?.hasPrimaryClip() == true) menu.add(0, android.R.id.paste, 0, android.R.string.paste)
            menu.add(0, android.R.id.selectAll, 0, android.R.string.selectAll)
            customInsertionActionModeCallback?.onCreateActionMode(mode, menu)
            return true
        }

        override fun onPrepareActionMode(mode: ActionMode, menu: Menu) = false

        override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
            if (customInsertionActionModeCallback?.onActionItemClicked(mode, item) == true) return true
            mode.finish()
            return onTextContextMenuItem(item.itemId)
        }

        override fun onDestroyActionMode(mode: ActionMode) {
            if (blankMenu === mode) blankMenu = null
        }

        override fun onGetContentRect(mode: ActionMode, view: View, outRect: android.graphics.Rect) {
            val layout = layout ?: return
            val line = layout.getLineForOffset(selectionStart)
            val x = (layout.getPrimaryHorizontal(selectionStart) + totalPaddingLeft - scrollX).toInt()
            outRect.set(x, layout.getLineTop(line) + totalPaddingTop - scrollY, x + 1, layout.getLineBottom(line) + totalPaddingTop - scrollY)
        }
    }

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        blankMenu?.finish()
        collapseBlankSelection(selStart, selEnd)
        wasCollapsed = selStart == selEnd
        applyHighlightColor()
        invalidate()
        selectionChangeListener?.invoke()
    }

    override fun onFocusChanged(focused: Boolean, direction: Int, previouslyFocusedRect: android.graphics.Rect?) {
        super.onFocusChanged(focused, direction, previouslyFocusedRect)
        invalidate()
    }

    /** Appui sur une image affichée dans le texte (voir [EditorImageSpan]). */
    var imageTapListener: ((EditorImageSpan) -> Unit)? = null
    private var imageTapped = false

    private fun imageAt(x: Float, y: Float): EditorImageSpan? {
        val layout = layout ?: return null
        val text = editableText ?: return null
        val lx = x - totalPaddingLeft + scrollX
        val ly = y - totalPaddingTop + scrollY
        return text.getSpans(0, text.length, EditorImageSpan::class.java).firstOrNull { span ->
            val line = layout.getLineForOffset((text.getSpanEnd(span) - 1).coerceAtLeast(0))
            val top = layout.getLineBaseline(line) + paint.descent() + span.gapPx
            lx in 0f..span.widthPx.toFloat() && ly in top..(top + span.heightPx)
        }
    }

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val span = imageAt(e.x, e.y) ?: return false
            imageTapped = true
            imageTapListener?.invoke(span)
            return true
        }
    })

    /**
     * `true` tant que l'utilisateur est dans le menu "⋮" ou une feuille ouverte depuis lui : le
     * clavier virtuel est masqué et ne revient pas au retour du focus (pas de clignotement). Un
     * nouveau toucher dans l'éditeur lève la suspension (voir [onTouchEvent]).
     */
    var imeSuppressed = false

    /** Masque le clavier et l'empêche de réapparaître avant un nouveau toucher dans l'éditeur. */
    fun suppressIme() {
        imeSuppressed = true
        showSoftInputOnFocus = false
        (context.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
            .hideSoftInputFromWindow(windowToken, 0)
    }

    // Vitesse mesurée directement (pas via GestureDetector.onFling) : l'inertie ne dépend
    // plus d'un callback qui peut ne pas arriver, ni de l'invalidation de la vue.
    private var velocityTracker: VelocityTracker? = null
    private val viewConfig = ViewConfiguration.get(context)

    private val flingStep = object : Runnable {
        override fun run() {
            if (scroller.computeScrollOffset()) {
                scrollTo(scrollX, scroller.currY)
                postOnAnimation(this)
            }
        }
    }

    private fun startFling(vy: Float) {
        val layout = layout ?: return
        val visibleHeight = height - totalPaddingTop - totalPaddingBottom
        val maxScrollY = (layout.height - visibleHeight).coerceAtLeast(0)
        if (maxScrollY <= 0) return
        scroller.fling(scrollX, scrollY, 0, -vy.toInt(), 0, 0, 0, maxScrollY)
        removeCallbacks(flingStep)
        postOnAnimation(flingStep)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(flingStep)
        velocityTracker?.recycle()
        velocityTracker = null
        super.onDetachedFromWindow()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            velocityTracker?.clear()
        }
        val tracker = velocityTracker ?: VelocityTracker.obtain().also { velocityTracker = it }
        tracker.addMovement(event)
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            tracker.computeCurrentVelocity(1000, viewConfig.scaledMaximumFlingVelocity.toFloat())
            val vy = tracker.yVelocity
            if (!imageTapped && Math.abs(vy) > viewConfig.scaledMinimumFlingVelocity) startFling(vy)
        }
        if (event.actionMasked == MotionEvent.ACTION_DOWN && imeSuppressed) {
            imeSuppressed = false
            showSoftInputOnFocus = !hasPhysicalKeyboard(context)
        }
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            if (!scroller.isFinished) scroller.abortAnimation()
            removeCallbacks(flingStep)
            blankMenu?.finish()
        }
        gestureDetector.onTouchEvent(event)
        // Appui sur une image : ni curseur déplacé ni clavier ouvert.
        if (event.actionMasked == MotionEvent.ACTION_UP && imageTapped) {
            imageTapped = false
            val cancel = MotionEvent.obtain(event).apply { action = MotionEvent.ACTION_CANCEL }
            super.onTouchEvent(cancel)
            cancel.recycle()
            return true
        }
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
