package com.zettelium.app.plugin

import android.app.Application
import android.net.Uri
import com.zettelium.app.data.storage.AppSettings
import com.zettelium.app.data.storage.SafRepositoryAccess
import com.zettelium.app.ui.stripPluginCursorMarker

/**
 * Contenu initial d'une nouvelle note et position du curseur (décalage de caractère) ; [outdatedFor] =
 * greffon ignoré car il exige un Zettelium plus récent.
 */
data class NewNoteTemplate(val text: String, val cursor: Int, val outdatedFor: String? = null)

object NoteTemplate {
    /**
     * Applique à la suite, sur un texte vide, les greffons de la liste "à la création"
     * (`zettelium.json`), dans l'ordre de cette liste, actifs seulement (dépôt courant, puis dépôt de
     * greffons partagés). Seuls les résultats texte comptent. À appeler hors thread principal.
     */
    fun build(app: Application, treeUri: String, globalTreeUri: String?, noteName: String): NewNoteTemplate {
        val settings = AppSettings.getInstance(app)
        val pluginSettings = PluginSettings.read(app, globalTreeUri ?: treeUri)
        if (pluginSettings.onCreate.isEmpty()) return NewNoteTemplate("", 0)
        val local = SafRepositoryAccess(app, Uri.parse(treeUri)).listPluginFiles()
        val remote = globalTreeUri?.let { SafRepositoryAccess(app, Uri.parse(it)).listPluginFiles() }.orEmpty()
        val localNames = local.map { it.name }.toSet()
        val all = local + remote.filter { it.name !in localNames }
        var text = ""
        var cursor = 0
        var outdatedFor: String? = null
        for (name in pluginSettings.onCreate) {
            val file = all.firstOrNull { it.name == name } ?: continue
            if (name in settings.disabledPlugins.value) continue
            val source = runCatching { SafRepositoryAccess.readDocument(app, file.uri) }.getOrNull() ?: continue
            val outcome = PluginHost.runAction(
                source, text, text.length, "", "", java.util.Locale.getDefault().language, noteName, pluginSettings.options[name].orEmpty(),
                settings.markupPreference.value,
            )
            if (outcome == PluginOutcome.NeedsNewerApp) {
                outdatedFor = PluginHost.readName(source, java.util.Locale.getDefault().language) ?: name
            }
            if (outcome !is PluginOutcome.Replace) continue
            val (stripped, at) = stripPluginCursorMarker(outcome.text, outcome.text.length)
            text = stripped
            cursor = at.coerceIn(0, text.length)
        }
        return NewNoteTemplate(text, cursor, outdatedFor)
    }
}
