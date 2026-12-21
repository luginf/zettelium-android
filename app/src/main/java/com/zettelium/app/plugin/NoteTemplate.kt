package com.zettelium.app.plugin

import android.app.Application
import android.net.Uri
import com.zettelium.app.data.storage.AppSettings
import com.zettelium.app.data.storage.SafRepositoryAccess
import com.zettelium.app.ui.stripPluginCursorMarker

/** Contenu initial d'une nouvelle note et position du curseur (décalage de caractère). */
data class NewNoteTemplate(val text: String, val cursor: Int)

object NoteTemplate {
    /**
     * Applique à la suite, sur un texte vide, les greffons cochés "à la création" et actifs, dans
     * l'ordre du gestionnaire (dépôt courant, puis dépôt de greffons partagés). Seuls les
     * résultats texte comptent. À appeler hors thread principal.
     */
    fun build(app: Application, treeUri: String, globalTreeUri: String?, noteName: String): NewNoteTemplate {
        val settings = AppSettings.getInstance(app)
        val chosen = settings.templatePlugins.value
        if (chosen.isEmpty()) return NewNoteTemplate("", 0)
        val local = SafRepositoryAccess(app, Uri.parse(treeUri)).listPluginFiles()
        val remote = globalTreeUri?.let { SafRepositoryAccess(app, Uri.parse(it)).listPluginFiles() }.orEmpty()
        val localNames = local.map { it.name }.toSet()
        val order = settings.pluginOrder.value
        val files = (local + remote.filter { it.name !in localNames })
            .filter { it.name in chosen && it.name !in settings.disabledPlugins.value }
            .sortedBy { order.indexOf(it.name).takeIf { i -> i >= 0 } ?: Int.MAX_VALUE }
        var text = ""
        var cursor = 0
        for (file in files) {
            val source = runCatching { SafRepositoryAccess.readDocument(app, file.uri) }.getOrNull() ?: continue
            val outcome = PluginHost.runAction(source, text, text.length, "", "", java.util.Locale.getDefault().language, noteName)
                as? PluginOutcome.Replace ?: continue
            val (stripped, at) = stripPluginCursorMarker(outcome.text, outcome.text.length)
            text = stripped
            cursor = at.coerceIn(0, text.length)
        }
        return NewNoteTemplate(text, cursor)
    }
}
