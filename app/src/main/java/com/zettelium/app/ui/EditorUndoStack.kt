package com.zettelium.app.ui

/**
 * Pile annuler/rétablir dédiée pour le contenu de l'éditeur — `EditText` n'expose aucun
 * mécanisme d'annulation fiable/multiplateforme (contrairement à un `<textarea>` web, voir
 * zettelium-web/CLAUDE.md, qui s'appuie sur `execCommand('undo')` natif du navigateur).
 * Chaque entrée est un instantané complet du contenu, pas un diff — plus simple, et
 * suffisant ici : le contenu est déjà porté en entier comme une `String` unique
 * (`EditorState.Loaded.content`), garder quelques instantanés de plus ne change pas l'ordre
 * de grandeur mémoire déjà en jeu.
 *
 * Les frappes consécutives sont regroupées en UNE seule entrée — sinon "annuler" ne
 * défairait qu'un caractère à la fois. [push] ne crée une nouvelle entrée que si le
 * changement n'est PAS un simple ajout/retrait d'UN caractère à la suite du précédent, ou si
 * plus de [COALESCE_WINDOW_MS] se sont écoulées depuis. Tout le reste (collage, actions du
 * menu de mise en forme, insertion d'ID/lien/date, restauration de sauvegarde) modifie
 * plusieurs caractères d'un coup et devient donc systématiquement sa propre étape —
 * cohérent avec ce qu'un utilisateur attend d'"annuler" après une action explicite.
 */
class EditorUndoStack(initialContent: String, private val maxEntries: Int = 200) {
    private var current: String = initialContent

    // `null` = "pas d'édition précédente à coalescer" (juste après construction, ou juste
    // après un undo/redo) — DOIT rester nullable plutôt qu'un sentinel `0L` : avec un
    // sentinel, la toute première frappe après construction (ou après un undo/redo)
    // coalescerait à tort dès que `nowMillis` est proche de 0, ce qui n'arrive jamais avec de
    // vrais timestamps epoch (grands nombres) mais se produit bel et bien avec des petits
    // timestamps de test — bug réel détecté par `EditorUndoStackTest` avant cette correction.
    private var lastEditAtMillis: Long? = null
    private val past = ArrayDeque<String>()
    private val future = ArrayDeque<String>()

    val canUndo: Boolean get() = past.isNotEmpty()
    val canRedo: Boolean get() = future.isNotEmpty()

    /** Enregistre un nouveau contenu. [nowMillis] injectable pour les tests. */
    fun push(newContent: String, nowMillis: Long = System.currentTimeMillis()) {
        if (newContent == current) return
        val last = lastEditAtMillis
        val coalesce = last != null && isSingleCharacterEdit(current, newContent) && (nowMillis - last) < COALESCE_WINDOW_MS
        if (!coalesce) {
            past.addLast(current)
            if (past.size > maxEntries) past.removeFirst()
        }
        current = newContent
        lastEditAtMillis = nowMillis
        future.clear()
    }

    /** Défait la dernière étape — `null` s'il n'y a rien à défaire. */
    fun undo(): String? {
        val previous = past.removeLastOrNull() ?: return null
        future.addLast(current)
        current = previous
        // Force une nouvelle entrée si la frappe reprend juste après l'annulation, plutôt que
        // de la coalescer avec ce qui vient d'être défait.
        lastEditAtMillis = null
        return current
    }

    /** Refait la dernière étape défaite — `null` s'il n'y a rien à refaire. */
    fun redo(): String? {
        val next = future.removeLastOrNull() ?: return null
        past.addLast(current)
        if (past.size > maxEntries) past.removeFirst()
        current = next
        lastEditAtMillis = null
        return current
    }

    companion object {
        private const val COALESCE_WINDOW_MS = 750L

        /**
         * `true` si [newContent] ajoute ou retire exactement UN caractère par rapport à
         * [oldContent] (frappe/retour arrière simples, à coalescer) — préfixe commun + suffixe
         * commun (bornés pour ne jamais se chevaucher) couvrant l'intégralité de la plus courte
         * des deux chaînes.
         */
        private fun isSingleCharacterEdit(oldContent: String, newContent: String): Boolean {
            if (kotlin.math.abs(newContent.length - oldContent.length) != 1) return false
            val (shorter, longer) = if (oldContent.length < newContent.length) oldContent to newContent else newContent to oldContent
            var prefix = 0
            while (prefix < shorter.length && shorter[prefix] == longer[prefix]) prefix++
            var suffix = 0
            while (suffix < shorter.length - prefix &&
                shorter[shorter.length - 1 - suffix] == longer[longer.length - 1 - suffix]
            ) suffix++
            return prefix + suffix >= shorter.length
        }
    }
}
