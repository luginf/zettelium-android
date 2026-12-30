package com.zettelium.app.ui

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.zettelium.app.R
import com.zettelium.app.data.AppDatabase
import com.zettelium.app.data.storage.AppSettings
import com.zettelium.app.data.storage.SafRepositoryAccess
import com.zettelium.app.plugin.PluginChoice
import com.zettelium.app.plugin.PluginApi
import com.zettelium.app.plugin.PluginEntry
import com.zettelium.app.plugin.PluginFiles
import com.zettelium.app.plugin.PluginHost
import com.zettelium.app.plugin.PluginOutcome
import com.zettelium.app.plugin.PluginSettings
import com.zettelium.app.plugin.SCOPE_GLOBAL
import com.zettelium.app.plugin.SCOPE_REPOSITORY
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Demande d'ouverture de la liste hors de l'éditeur (menus, Ctrl+G d'un clavier physique). */
object GlobalPluginsRequest {
    var pending by mutableStateOf(false)
}

private data class Place(val repository: com.zettelium.app.data.Repository, val shared: com.zettelium.app.data.Repository?, val context: String)

/**
 * Greffons sans note ouverte : [repositoryId] = dépôt affiché, sinon `null` (greffons partagés,
 * sinon dernier dépôt). Aucun texte à remplacer : seuls les greffons applicables se lancent.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalPlugins(application: Application, repositoryId: Long?) {
    val settings = AppSettings.getInstance(application)
    val scope = rememberCoroutineScope()
    var place by remember { mutableStateOf<Place?>(null) }
    var plugins by remember { mutableStateOf<List<PluginEntry>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var choicePending by remember { mutableStateOf<Pair<PluginEntry, List<PluginChoice>>?>(null) }
    var display by remember { mutableStateOf<PluginOutcome.Display?>(null) }
    var html by remember { mutableStateOf<PluginOutcome.Html?>(null) }
    val noRepository = stringResource(R.string.plugins_no_repository)
    val failed = stringResource(R.string.plugins_failed)
    val needsNote = stringResource(R.string.plugins_needs_note)

    fun list(at: Place) {
        scope.launch {
            plugins = withContext(Dispatchers.IO) {
                val local = runCatching { PluginFiles.list(application, at.repository) }.getOrDefault(emptyList())
                val remote = at.shared?.let { runCatching { PluginFiles.list(application, it) }.getOrDefault(emptyList()) }.orEmpty()
                val names = local.map { it.fileName }.toSet()
                local + remote.filter { it.fileName !in names }
            }
        }
    }

    LaunchedEffect(GlobalPluginsRequest.pending) {
        if (!GlobalPluginsRequest.pending) return@LaunchedEffect
        GlobalPluginsRequest.pending = false
        // Dans [scope] : remettre `pending` à false change la clé et annulerait cet effet.
        scope.launch {
            val found = withContext(Dispatchers.IO) {
                val dao = AppDatabase.getInstance(application).repositoryDao()
                val shared = settings.globalPluginsRepositoryId.value?.let { dao.getById(it) }
                val here = repositoryId?.let { dao.getById(it) }
                val base = here ?: shared
                    ?: (settings.lastRepositoryId() ?: settings.lastOpenedNote()?.repositoryId)?.let { dao.getById(it) }
                    ?: dao.getFirst()
                base?.let { Place(it, shared?.takeIf { s -> s.id != it.id }, if (here != null) SCOPE_REPOSITORY else SCOPE_GLOBAL) }
            }
            if (found == null) message = noRepository else { place = found; list(found) }
        }
    }

    suspend fun options(plugin: PluginEntry, at: Place): Map<String, Any?> = runCatching {
        PluginSettings.read(application, PluginSettings.homeTreeUri(application, at.repository.treeUri)).options[plugin.fileName].orEmpty()
    }.getOrDefault(emptyMap())

    fun run(plugin: PluginEntry, at: Place, choice: String) {
        scope.launch {
            val (source, saved) = withContext(Dispatchers.IO) {
                runCatching { SafRepositoryAccess.readDocument(application, plugin.uri) }.getOrNull() to options(plugin, at)
            }
            if (source == null) { message = failed; return@launch }
            var selected = ""
            if (withContext(Dispatchers.Default) { PluginHost.usesClipboard(source) }) {
                val clipboard = application.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                selected = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(application)?.toString().orEmpty()
            }
            val outcome = withContext(Dispatchers.Default) {
                PluginHost.runAction(source, "", 0, selected, choice, Locale.getDefault().language, "", saved, settings.markupPreference.value)
            }
            when (outcome) {
                null -> message = failed
                PluginOutcome.NeedsNewerApp -> message = application.getString(R.string.plugins_needs_newer_app, plugin.displayName)
                is PluginOutcome.Message -> message = outcome.text
                is PluginOutcome.Timer -> PluginTimerState.start(outcome.spec)
                is PluginOutcome.Display -> display = outcome
                is PluginOutcome.Html -> html = outcome
                // Texte, images et nouvelle note : seulement depuis l'éditeur.
                is PluginOutcome.Replace, is PluginOutcome.RenameImages, is PluginOutcome.NewNote -> message = needsNote
            }
        }
    }

    val at = place
    val entries = plugins
    if (at != null && entries != null) {
        val close = { place = null; plugins = null }
        val holder = rememberPluginSettings(application, at.repository.treeUri)
        ModalBottomSheet(onDismissRequest = close) {
            PluginRunSheet(
                plugins = entries,
                disabled = settings.disabledPlugins.value,
                onToggleDisabled = { plugin, off -> settings.setPluginDisabled(plugin.fileName, off) },
                order = settings.pluginOrder.value,
                onReorder = { settings.setPluginOrder(it) },
                colors = settings.pluginColors.value,
                onColorChange = { plugin, hex -> settings.setPluginColor(plugin.fileName, hex) },
                onSelect = { uri ->
                    val plugin = entries.first { it.uri == uri }
                    close()
                    scope.launch {
                        val choices = withContext(Dispatchers.IO) {
                            runCatching { SafRepositoryAccess.readDocument(application, plugin.uri) }.getOrNull()
                                ?.takeIf { !PluginApi.needsNewerApp(it) }?.let { PluginHost.readChoices(it, Locale.getDefault().language, options(plugin, at)) }.orEmpty()
                        }
                        if (choices.size <= 1) run(plugin, at, choices.firstOrNull()?.id.orEmpty())
                        else { place = at; choicePending = plugin to choices }
                    }
                },
                onInstall = { plugin, done ->
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            PluginFiles.install(application, at.shared ?: at.repository, plugin.fileName, plugin.source)
                        }
                        if (ok) list(at)
                        done(ok)
                    }
                },
                onRemove = { plugin ->
                    scope.launch {
                        if (withContext(Dispatchers.IO) { PluginFiles.delete(application, plugin) }) {
                            PluginFiles.forget(application, plugin.fileName)
                            holder.settings.without(plugin.fileName).takeIf { it != holder.settings }?.let { holder.save(it) }
                        }
                        list(at)
                    }
                },
                subtitle = if (at.context == SCOPE_GLOBAL) stringResource(R.string.plugins_repository, at.repository.displayName) else null,
                settingsHolder = holder,
                context = at.context,
            )
        }
    }
    choicePending?.let { (plugin, choices) ->
        val where = place
        ModalBottomSheet(onDismissRequest = { choicePending = null; place = null }) {
            PluginChoiceSheet(
                title = plugin.displayName,
                choices = choices,
                onSelect = { choice ->
                    choicePending = null
                    place = null
                    where?.let { run(plugin, it, choice.id) }
                },
            )
        }
    }
    message?.let { text ->
        AlertDialog(
            onDismissRequest = { message = null },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { message = null }) { Text(stringResource(android.R.string.ok)) } },
        )
    }
    display?.let { PluginDisplayDialog(display = it, onDismiss = { display = null }) }
    html?.let { PluginHtmlOverlay(title = it.title, html = it.html, onDismiss = { html = null }) }
}
