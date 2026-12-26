package com.zettelium.app.plugin

import android.app.Application
import android.net.Uri
import com.zettelium.app.data.AppDatabase
import com.zettelium.app.data.storage.AppSettings
import com.zettelium.app.data.storage.RepoSettingsFile
import org.json.JSONArray
import org.json.JSONObject

/**
 * Réglages des greffons dans la clé `plugins` de `zettelium.json` du dépôt "maison" (dépôt de
 * greffons partagés s'il est désigné, sinon le dépôt courant) : listes ordonnées de noms de
 * fichiers lancés au démarrage et à la création d'une note, valeurs des options par greffon.
 * Même format que les autres ports.
 */
data class PluginSettings(
    val startup: List<String> = emptyList(),
    val onCreate: List<String> = emptyList(),
    val options: Map<String, Map<String, Any?>> = emptyMap(),
) {
    /** Enregistre les options de [fileName] ; celles que cette version du greffon ne déclare pas (ou plus) sont gardées. */
    fun withOptions(fileName: String, values: Map<String, Any?>) =
        copy(options = options + (fileName to options[fileName].orEmpty() + values))

    /** Retire [fileName] de tous les réglages (greffon supprimé). */
    fun without(fileName: String) = copy(startup = startup - fileName, onCreate = onCreate - fileName, options = options - fileName)

    fun toJson(): JSONObject = JSONObject().apply {
        put("startup", JSONArray(startup))
        put("onCreate", JSONArray(onCreate))
        put("options", JSONObject().also { all ->
            options.filterValues { it.isNotEmpty() }.forEach { (file, values) ->
                all.put(file, JSONObject().also { o -> values.forEach { (k, v) -> o.put(k, v) } })
            }
        })
    }

    companion object {
        private const val KEY = "plugins"

        fun parse(raw: Any?): PluginSettings {
            val json = raw as? JSONObject ?: return PluginSettings()
            fun names(key: String) = json.optJSONArray(key)?.let { a -> (0 until a.length()).mapNotNull { (a.opt(it) as? String) } }.orEmpty()
            val options = LinkedHashMap<String, Map<String, Any?>>()
            json.optJSONObject("options")?.let { all ->
                all.keys().forEach { file ->
                    all.optJSONObject(file)?.let { o ->
                        options[file] = o.keys().asSequence().associateWith { k -> o.get(k) }
                    }
                }
            }
            return PluginSettings(names("startup"), names("onCreate"), options)
        }

        /** Bloquant : hors thread principal. */
        fun read(app: Application, treeUri: String): PluginSettings = parse(RepoSettingsFile.readKey(app, Uri.parse(treeUri), KEY))

        suspend fun write(app: Application, treeUri: String, settings: PluginSettings): Boolean =
            RepoSettingsFile.writeKey(app, Uri.parse(treeUri), KEY, settings.toJson())

        /** `treeUri` qui porte les réglages pour un travail dans [currentTreeUri] : dépôt de greffons partagés, sinon lui-même. */
        suspend fun homeTreeUri(app: Application, currentTreeUri: String): String {
            val globalId = AppSettings.getInstance(app).globalPluginsRepositoryId.value ?: return currentTreeUri
            return AppDatabase.getInstance(app).repositoryDao().getById(globalId)?.treeUri ?: currentTreeUri
        }
    }
}
