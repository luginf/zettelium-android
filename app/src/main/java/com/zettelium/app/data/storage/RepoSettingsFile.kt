package com.zettelium.app.data.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

/**
 * `zettelium.json` à la racine de chaque dépôt : réglages qui suivent le dépôt d'une plateforme
 * à l'autre (aujourd'hui `favorites`, chemins relatifs). Les clés inconnues sont conservées.
 * Un seul verrou pour toutes les écritures : `createDocument` suffixe " (1)" au lieu d'écraser.
 */
object RepoSettingsFile {
    const val NAME = "zettelium.json"
    private const val TAG = "RepoSettingsFile"
    private val mutex = Mutex()

    /** Chemins favoris du dépôt, `null` si fichier, clé ou lecture absents. */
    suspend fun readFavorites(context: Context, treeUri: Uri): Set<String>? = mutex.withLock {
        val json = runCatching { read(context, treeUri) }.getOrNull() ?: return@withLock null
        val array = json.optJSONArray("favorites") ?: return@withLock null
        (0 until array.length()).mapNotNull { array.optString(it).takeIf { s -> s.isNotEmpty() } }.toSet()
    }

    /** Lit, applique [transform] aux chemins favoris, réécrit. Un fichier illisible n'est jamais écrasé. */
    suspend fun updateFavorites(context: Context, treeUri: Uri, transform: (MutableSet<String>) -> Unit) = mutex.withLock {
        runCatching {
            val root = SafRepositoryAccess.rootDocumentUri(treeUri)
            val existing = SafRepositoryAccess.findChild(context, root, NAME)?.first
            val json = if (existing != null) readUri(context, existing) ?: return@runCatching else JSONObject()
            val paths = LinkedHashSet<String>()
            json.optJSONArray("favorites")?.let { a -> for (i in 0 until a.length()) paths.add(a.getString(i)) }
            val before = LinkedHashSet(paths)
            transform(paths)
            if (existing != null && paths == before) return@runCatching
            if (existing == null && paths.isEmpty()) return@runCatching
            json.put("version", 1)
            json.put("favorites", JSONArray(paths.sorted()))
            val target = existing
                ?: DocumentsContract.createDocument(context.contentResolver, root, "application/json", NAME)
                ?: return@runCatching
            context.contentResolver.openOutputStream(target, "wt")?.use {
                it.write(pretty(json).toByteArray(Charsets.UTF_8))
            }
        }.onFailure { Log.w(TAG, "Échec de l'écriture de $NAME", it) }
    }

    /** Valeur brute de [key] (bloquant : hors thread principal), `null` si fichier ou clé absents. */
    fun readKey(context: Context, treeUri: Uri, key: String): Any? =
        runCatching { read(context, treeUri)?.opt(key) }.getOrNull()

    /** Écrit [value] sous [key] (fichier créé au besoin), autres clés conservées ; `false` si le fichier
     *  existant est illisible (jamais écrasé) ou si l'écriture échoue. */
    suspend fun writeKey(context: Context, treeUri: Uri, key: String, value: Any): Boolean = mutex.withLock {
        runCatching {
            val root = SafRepositoryAccess.rootDocumentUri(treeUri)
            val existing = SafRepositoryAccess.findChild(context, root, NAME)?.first
            val json = if (existing != null) readUri(context, existing) ?: return@runCatching false else JSONObject()
            json.put("version", 1)
            json.put(key, value)
            val target = existing
                ?: DocumentsContract.createDocument(context.contentResolver, root, "application/json", NAME)
                ?: return@runCatching false
            context.contentResolver.openOutputStream(target, "wt")?.use {
                it.write(pretty(json).toByteArray(Charsets.UTF_8))
            } != null
        }.onFailure { Log.w(TAG, "Échec de l'écriture de $NAME", it) }.getOrDefault(false)
    }

    private fun read(context: Context, treeUri: Uri): JSONObject? {
        val file = SafRepositoryAccess.findChild(context, SafRepositoryAccess.rootDocumentUri(treeUri), NAME)?.first ?: return null
        return readUri(context, file)
    }

    private fun readUri(context: Context, uri: Uri): JSONObject? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { JSONObject(it.bufferedReader(Charsets.UTF_8).readText()) }
    }.getOrNull()

    /** `JSONObject.toString` échappe `/` en `\/` : illisible pour des chemins. */
    internal fun pretty(json: JSONObject): String =
        json.toString(2).replace(Regex("(?<!\\\\)\\\\/"), "/") + "\n"
}
