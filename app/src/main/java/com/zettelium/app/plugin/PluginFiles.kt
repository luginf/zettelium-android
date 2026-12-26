package com.zettelium.app.plugin

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.zettelium.app.data.Repository
import com.zettelium.app.data.storage.AppSettings
import com.zettelium.app.data.storage.SafRepositoryAccess
import java.util.Locale

/** Greffons d'un seul dépôt (gestion depuis les réglages) ; bloquant, hors thread principal. */
object PluginFiles {
    fun list(context: Context, repository: Repository): List<PluginEntry> =
        SafRepositoryAccess(context, Uri.parse(repository.treeUri)).listPluginFiles().map { file ->
            val source = runCatching { SafRepositoryAccess.readDocument(context, file.uri) }.getOrNull()
            PluginEntry(file.uri, file.name, source?.let { PluginHost.readName(it, Locale.getDefault().language) } ?: file.name, declaresPluginOptions(source), source != null && PluginApi.needsNewerApp(source))
        }

    fun install(context: Context, repository: Repository, fileName: String, source: String): Boolean =
        SafRepositoryAccess(context, Uri.parse(repository.treeUri)).installPlugin(fileName, source)

    /** Remplace le contenu d'un greffon installé (mise à jour depuis la liste en ligne). */
    fun update(context: Context, plugin: PluginEntry, source: String): Boolean =
        runCatching { SafRepositoryAccess.writeDocument(context, plugin.uri, source) }.isSuccess

    fun readSource(context: Context, plugin: PluginEntry): String =
        runCatching { SafRepositoryAccess.readDocument(context, plugin.uri) }.getOrDefault("")

    fun delete(context: Context, plugin: PluginEntry): Boolean =
        runCatching { DocumentFile.fromSingleUri(context, plugin.uri)?.delete() == true }.getOrDefault(false)

    /** Réglages du greffon retiré oubliés (thread principal) : une réinstallation repart à zéro. */
    fun forget(context: Context, fileName: String) {
        val settings = AppSettings.getInstance(context)
        settings.setPluginDisabled(fileName, false)
        settings.setPluginOrder(settings.pluginOrder.value - fileName)
        settings.setPluginColor(fileName, null)
    }
}
