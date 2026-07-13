package com.zettelium.app.data.storage

import android.content.Context
import org.json.JSONObject

/**
 * Position du curseur par note (clé = URI SAF du document), pour rouvrir une note
 * exactement là où on l'avait laissée — retour utilisateur explicite : "rajoute aussi
 * un système de sauvegarde du curseur comme writhdeck-android" (round 11). Porté
 * (fonctionnalité, pas format) de `StateStore.cursors`/`WrithdeckViewModel.saveCursor` :
 * writhdeck stocke une paire ligne/colonne (contrainte de son moteur Tcl), zettelium
 * stocke directement un offset de caractère (plus simple, le contenu est déjà une
 * `String` Kotlin native — pas de conversion ligne/colonne nécessaire ici).
 *
 * `SharedPreferences` (store local rapide, source de vérité pour l'usage courant) —
 * la copie durable dans le dépôt primaire (survit à une désinstallation) est gérée à
 * part par [DurableConfigSync], déclenchée après chaque [saveCursor].
 */
class NoteCursorStore private constructor(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var cache: MutableMap<String, Int> = loadFromPrefs()

    fun getCursor(documentUri: String): Int? = cache[documentUri]

    fun saveCursor(documentUri: String, offset: Int) {
        if (cache[documentUri] == offset) return
        cache[documentUri] = offset
        persistToPrefs()
    }

    /** Snapshot pour l'export vers [DurableConfigSync] — copie défensive, `cache` reste mutable. */
    fun snapshot(): Map<String, Int> = cache.toMap()

    /** Fusionne des positions restaurées depuis le fichier d'état durable (n'écrase jamais une position locale plus récente pour la même note — voir [DurableConfigSync.importIfAvailable]). */
    fun mergeRestored(restored: Map<String, Int>) {
        var changed = false
        restored.forEach { (uri, offset) ->
            if (uri !in cache) {
                cache[uri] = offset
                changed = true
            }
        }
        if (changed) persistToPrefs()
    }

    private fun loadFromPrefs(): MutableMap<String, Int> {
        val raw = prefs.getString(KEY_CURSORS, null) ?: return mutableMapOf()
        return runCatching {
            val json = JSONObject(raw)
            json.keys().asSequence().associateWith { json.getInt(it) }.toMutableMap()
        }.getOrElse { mutableMapOf() }
    }

    private fun persistToPrefs() {
        val json = JSONObject()
        cache.forEach { (uri, offset) -> json.put(uri, offset) }
        prefs.edit().putString(KEY_CURSORS, json.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "zettelium_cursors"
        private const val KEY_CURSORS = "cursors"

        @Volatile
        private var instance: NoteCursorStore? = null

        fun getInstance(context: Context): NoteCursorStore =
            instance ?: synchronized(this) {
                instance ?: NoteCursorStore(context).also { instance = it }
            }
    }
}
