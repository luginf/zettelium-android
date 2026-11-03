package com.zettelium.app.data.storage

import android.content.Context

/**
 * Notes marquées comme favorites (clic long dans `BrowserScreen`, "comme renommer/
 * déplacer/supprimer" — retour utilisateur explicite), clé = URI SAF du document —
 * calqué sur [NoteCursorStore] (même nature de donnée : par-note, pas du contenu de
 * note, doit survivre à une désinstallation). `SharedPreferences` = source de vérité
 * locale rapide ; la copie durable dans le dépôt primaire (`zettelium_state.json`) est
 * gérée à part par [DurableConfigSync], déclenchée après chaque changement.
 *
 * L'URI change au renommage/déplacement d'une note — [rekey] doit être appelé depuis
 * les mêmes points d'appel que la mise à jour d'URI elle-même (`BrowserViewModel
 * .renameNote`/`moveNote`, `EditorViewModel.renameNote`), sinon un favori "disparaît"
 * silencieusement à un renommage. Une note dupliquée est volontairement traitée comme
 * une note distincte, pas favorite par défaut (voir `BrowserViewModel.duplicateNote`).
 */
class NoteFavoritesStore private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var cache: MutableSet<String> = loadFromPrefs()

    fun isFavorite(documentUri: String): Boolean = documentUri in cache

    /** Bascule le statut favori de [documentUri] et renvoie le nouvel état. */
    fun toggle(documentUri: String): Boolean {
        val newValue = documentUri !in cache
        if (newValue) cache.add(documentUri) else cache.remove(documentUri)
        persistToPrefs()
        return newValue
    }

    fun setFavorite(documentUri: String, favorite: Boolean) {
        val changed = if (favorite) cache.add(documentUri) else cache.remove(documentUri)
        if (changed) persistToPrefs()
    }

    /** Transfère le statut favori d'une URI à une autre (renommage/déplacement) — no-op si
     *  [oldUri] n'était pas favorite. */
    fun rekey(oldUri: String, newUri: String) {
        if (cache.remove(oldUri)) {
            cache.add(newUri)
            persistToPrefs()
        }
    }

    /** Snapshot pour l'export vers [DurableConfigSync] — copie défensive, `cache` reste mutable. */
    fun snapshot(): Set<String> = cache.toSet()

    /** Fusionne des favoris restaurés depuis le fichier d'état durable — n'écrase jamais
     *  l'état local, se contente d'ajouter ce qui manque (voir [DurableConfigSync.importIfAvailable]). */
    fun mergeRestored(restored: Set<String>) {
        val before = cache.size
        cache.addAll(restored)
        if (cache.size != before) persistToPrefs()
    }

    private fun loadFromPrefs(): MutableSet<String> =
        prefs.getStringSet(KEY_FAVORITES, null)?.toMutableSet() ?: mutableSetOf()

    // Copie défensive (`HashSet(cache)`) passée à `putStringSet` : l'API SharedPreferences
    // exige de ne pas réutiliser/muter l'instance passée après l'appel, `cache` continuant
    // sinon d'être modifié en mémoire par les appels suivants avant que `apply()` n'ait
    // fini d'écrire.
    private fun persistToPrefs() {
        prefs.edit().putStringSet(KEY_FAVORITES, HashSet(cache)).apply()
    }

    companion object {
        private const val PREFS_NAME = "zettelium_favorites"
        private const val KEY_FAVORITES = "favorites"

        @Volatile
        private var instance: NoteFavoritesStore? = null

        fun getInstance(context: Context): NoteFavoritesStore =
            instance ?: synchronized(this) {
                instance ?: NoteFavoritesStore(context).also { instance = it }
            }
    }
}
