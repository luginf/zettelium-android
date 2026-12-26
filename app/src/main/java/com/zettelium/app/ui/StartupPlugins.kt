package com.zettelium.app.ui

import android.app.Application
import android.net.Uri
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.zettelium.app.data.AppDatabase
import com.zettelium.app.data.storage.AppSettings
import com.zettelium.app.data.storage.SafRepositoryAccess
import com.zettelium.app.plugin.PluginHost
import com.zettelium.app.plugin.PluginOutcome
import com.zettelium.app.plugin.PluginSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Greffons de la liste "au démarrage" (zettelium.json), lancés dans l'ordre sans note : seuls les
 * résultats message, image, page et minuteur sont gardés. Dépôt de base : greffons partagés, sinon
 * dernier dépôt utilisé.
 */
private suspend fun startupPluginOutcomes(app: Application): List<PluginOutcome> = withContext(Dispatchers.IO) {
    val settings = AppSettings.getInstance(app)
    val dao = AppDatabase.getInstance(app).repositoryDao()
    val shared = settings.globalPluginsRepositoryId.value?.let { dao.getById(it) }
    val last = (settings.lastRepositoryId() ?: settings.lastOpenedNote()?.repositoryId)?.let { dao.getById(it) }
    val home = shared ?: last ?: return@withContext emptyList()
    val pluginSettings = PluginSettings.read(app, home.treeUri)
    if (pluginSettings.startup.isEmpty()) return@withContext emptyList()
    val local = last?.let { SafRepositoryAccess(app, Uri.parse(it.treeUri)).listPluginFiles() }.orEmpty()
    val remote = shared?.let { SafRepositoryAccess(app, Uri.parse(it.treeUri)).listPluginFiles() }.orEmpty()
    val localNames = local.map { it.name }.toSet()
    val all = local + remote.filter { it.name !in localNames }
    pluginSettings.startup.mapNotNull { name ->
        val file = all.firstOrNull { it.name == name }?.takeIf { name !in settings.disabledPlugins.value } ?: return@mapNotNull null
        val source = runCatching { SafRepositoryAccess.readDocument(app, file.uri) }.getOrNull() ?: return@mapNotNull null
        PluginHost.runAction(source, "", 0, "", "", java.util.Locale.getDefault().language, "", pluginSettings.options[name].orEmpty(), settings.markupPreference.value)
            ?.let {
                if (it != PluginOutcome.NeedsNewerApp) it
                else PluginOutcome.Message(app.getString(com.zettelium.app.R.string.plugins_needs_newer_app, PluginHost.readName(source, java.util.Locale.getDefault().language) ?: name))
            }
            ?.takeIf { it is PluginOutcome.Message || it is PluginOutcome.Display || it is PluginOutcome.Html || it is PluginOutcome.Timer }
    }
}

/** Lance les greffons de démarrage une fois par démarrage à froid, puis présente leurs résultats l'un après l'autre. */
@Composable
fun StartupPlugins(application: Application) {
    var started by rememberSaveable { mutableStateOf(false) }
    var queue by remember { mutableStateOf<List<PluginOutcome>>(emptyList()) }
    LaunchedEffect(Unit) {
        if (started) return@LaunchedEffect
        started = true
        queue = runCatching { startupPluginOutcomes(application) }.getOrDefault(emptyList())
    }
    val next = { queue = queue.drop(1) }
    when (val head = queue.firstOrNull()) {
        is PluginOutcome.Message -> AlertDialog(
            onDismissRequest = next,
            text = { Text(head.text) },
            confirmButton = { TextButton(onClick = next) { Text(stringResource(android.R.string.ok)) } },
        )
        is PluginOutcome.Display -> PluginDisplayDialog(display = head, onDismiss = next)
        is PluginOutcome.Html -> PluginHtmlOverlay(title = head.title, html = head.html, onDismiss = next)
        is PluginOutcome.Timer -> LaunchedEffect(head) {
            PluginTimerState.start(head.spec)
            next()
        }
        else -> {}
    }
}
