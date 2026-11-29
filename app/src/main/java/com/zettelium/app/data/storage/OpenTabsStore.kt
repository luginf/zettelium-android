package com.zettelium.app.data.storage

import android.content.Context
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject

/**
 * Onglets de notes ouverts (clé = URI SAF du document), restaurés au lancement. Un seul
 * éditeur existe à la fois (route `EDITOR`) : l'onglet actif est celui affiché, les autres
 * ne sont qu'une liste (note + dépôt) rouverte à la demande ; contenu non enregistré, undo
 * et curseur sont gérés par l'éditeur à chaque sortie, pas ici.
 */
class OpenTabsStore private constructor(context: Context) {
    data class Tab(val repositoryId: Long, val documentUri: String, val documentName: String)

    private val settings = AppSettings.getInstance(context)
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val tabs = mutableStateListOf<Tab>()
    private val activeUriState = mutableStateOf<String?>(null)

    /** URI de l'onglet actif, nul si aucun onglet. */
    val activeUri: String? get() = activeUriState.value

    init {
        runCatching {
            val json = JSONObject(prefs.getString(KEY_STATE, null) ?: return@runCatching)
            val arr = json.getJSONArray("tabs")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                tabs.add(Tab(o.getLong("repo"), o.getString("uri"), o.getString("name")))
            }
            activeUriState.value = json.optString("active").takeIf { it.isNotEmpty() && tabs.any { t -> t.documentUri == it } }
        }
        if (activeUriState.value == null) activeUriState.value = tabs.lastOrNull()?.documentUri
    }

    /** Ouvre [tab] (ou active l'onglet existant) ; évince le plus ancien onglet inactif au-delà de [MAX_TABS]. */
    fun open(tab: Tab) {
        if (!settings.tabsEnabled.value) tabs.removeAll { it.documentUri != tab.documentUri }
        if (tabs.none { it.documentUri == tab.documentUri }) {
            tabs.add(tab)
            while (tabs.size > MAX_TABS) {
                val victim = tabs.firstOrNull { it.documentUri != tab.documentUri } ?: break
                tabs.remove(victim)
            }
        }
        activeUriState.value = tab.documentUri
        persist()
    }

    /** Remplace l'onglet [oldUri] par [tab] (suivi de lien, renommage) ; si [tab] est déjà ouvert ailleurs, ferme [oldUri] et active l'existant. */
    fun replace(oldUri: String, tab: Tab) {
        val oldIndex = tabs.indexOfFirst { it.documentUri == oldUri }
        val existing = tabs.indexOfFirst { it.documentUri == tab.documentUri }
        if (oldIndex < 0) return open(tab)
        val wasActive = activeUriState.value == oldUri
        if (existing >= 0 && existing != oldIndex) tabs.removeAt(oldIndex) else tabs[oldIndex] = tab
        if (wasActive) activeUriState.value = tab.documentUri
        persist()
    }

    /** Ferme l'onglet [uri] ; renvoie le nouvel onglet actif (voisin) si l'actif a été fermé, sinon nul. */
    fun close(uri: String): Tab? {
        val index = tabs.indexOfFirst { it.documentUri == uri }
        if (index < 0) return null
        tabs.removeAt(index)
        var next: Tab? = null
        if (activeUriState.value == uri) {
            next = tabs.getOrNull(index.coerceAtMost(tabs.lastIndex))
            activeUriState.value = next?.documentUri
        }
        persist()
        return next
    }

    fun activate(uri: String) {
        if (tabs.none { it.documentUri == uri }) return
        activeUriState.value = uri
        persist()
    }

    /** Ferme tous les onglets sauf [uri]. */
    fun closeOthers(uri: String) {
        if (tabs.none { it.documentUri == uri }) return
        tabs.removeAll { it.documentUri != uri }
        activeUriState.value = uri
        persist()
    }

    /** Retire les onglets dont [keep] est faux (note disparue) ; garde l'actif cohérent. */
    fun retain(keep: (Tab) -> Boolean) {
        if (!tabs.removeAll { !keep(it) }) return
        if (tabs.none { it.documentUri == activeUriState.value }) activeUriState.value = tabs.lastOrNull()?.documentUri
        persist()
    }

    private fun persist() {
        val arr = JSONArray()
        tabs.forEach {
            arr.put(JSONObject().put("repo", it.repositoryId).put("uri", it.documentUri).put("name", it.documentName))
        }
        prefs.edit()
            .putString(KEY_STATE, JSONObject().put("tabs", arr).put("active", activeUriState.value ?: "").toString())
            .apply()
    }

    companion object {
        const val MAX_TABS = 10
        private const val PREFS_NAME = "zettelium_open_tabs"
        private const val KEY_STATE = "state"

        @Volatile private var instance: OpenTabsStore? = null
        fun getInstance(context: Context): OpenTabsStore =
            instance ?: synchronized(this) { instance ?: OpenTabsStore(context).also { instance = it } }
    }
}
