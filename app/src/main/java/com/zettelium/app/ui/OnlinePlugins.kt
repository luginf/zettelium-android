package com.zettelium.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zettelium.app.R
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import com.zettelium.app.plugin.PluginApi
import com.zettelium.app.plugin.PluginCatalog
import com.zettelium.app.plugin.PluginEntry
import com.zettelium.app.plugin.PluginFiles
import com.zettelium.app.plugin.PluginVersion
import kotlinx.coroutines.launch
import com.zettelium.app.plugin.RemotePlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Greffons publiés en ligne ; [installed] = greffons présents (nom de fichier = déjà installé). */
@Composable
fun OnlinePlugins(
    installed: List<PluginEntry>,
    onInstall: (RemotePlugin, (Boolean) -> Unit) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<Result<List<RemotePlugin>>?>(null) }
    var failed by remember { mutableStateOf(false) }
    // Nom de fichier -> source locale, relue avec la liste.
    var local by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var pendingUpdate by remember { mutableStateOf<RemotePlugin?>(null) }
    var pendingAll by remember { mutableStateOf<List<RemotePlugin>>(emptyList()) }
    LaunchedEffect(Unit) {
        val lang = java.util.Locale.getDefault().language
        result = withContext(Dispatchers.IO) {
            local = installed.associate { it.fileName to PluginFiles.readSource(context, it) }
            runCatching { PluginCatalog.fetch(lang) }
        }
    }
    if (pendingAll.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = { pendingAll = emptyList() },
            title = { Text(stringResource(R.string.plugins_update_all, pendingAll.size)) },
            text = { Text(stringResource(R.string.plugins_update_all_confirm) + "\n\n" + pendingAll.joinToString("\n") { it.fileName }) },
            confirmButton = {
                TextButton(onClick = {
                    val targets = pendingAll
                    pendingAll = emptyList()
                    failed = false
                    scope.launch {
                        for (plugin in targets) {
                            val entry = installed.firstOrNull { it.fileName == plugin.fileName }
                            val ok = entry != null && withContext(Dispatchers.IO) { PluginFiles.update(context, entry, plugin.source) }
                            if (ok) local = local + (plugin.fileName to plugin.source) else failed = true
                        }
                    }
                }) { Text(stringResource(R.string.plugins_online_update)) }
            },
            dismissButton = { TextButton(onClick = { pendingAll = emptyList() }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
    pendingUpdate?.let { plugin ->
        AlertDialog(
            onDismissRequest = { pendingUpdate = null },
            title = { Text(stringResource(R.string.plugins_update_title)) },
            text = { Text(stringResource(R.string.plugins_update_confirm, plugin.fileName, PluginVersion.read(plugin.source) ?: "?", local[plugin.fileName]?.let { PluginVersion.read(it) } ?: "?")) },
            confirmButton = {
                TextButton(onClick = {
                    pendingUpdate = null
                    val entry = installed.firstOrNull { it.fileName == plugin.fileName }
                    scope.launch {
                        val ok = entry != null && withContext(Dispatchers.IO) { PluginFiles.update(context, entry, plugin.source) }
                        if (ok) local = local + (plugin.fileName to plugin.source) else failed = true
                    }
                }) { Text(stringResource(R.string.plugins_online_update)) }
            },
            dismissButton = { TextButton(onClick = { pendingUpdate = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
    Column(Modifier.fillMaxWidth()) {
        TextButton(onClick = onBack, modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(stringResource(R.string.plugins_online_back))
        }
        Text(
            stringResource(R.string.plugins_online_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        val plugins = result?.getOrNull()
        val status = when {
            result == null -> R.string.plugins_online_loading
            plugins == null -> R.string.plugins_online_error
            failed -> R.string.plugins_online_install_failed
            else -> null
        }
        if (status != null) Text(stringResource(status), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        if (plugins != null) {
            val updatable = plugins.filter { p ->
                local[p.fileName]?.let { PluginVersion.updateAvailable(it, p.source) } == true && !PluginApi.needsNewerApp(p.source)
            }
            if (updatable.isNotEmpty()) {
                TextButton(onClick = { pendingAll = updatable }, modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(stringResource(R.string.plugins_update_all, updatable.size))
                }
            }
            LazyColumn {
                items(plugins, key = { it.fileName }) { plugin ->
                    ListItem(
                        headlineContent = { Text(plugin.name) },
                        supportingContent = {
                            val file = listOfNotNull(plugin.fileName, PluginVersion.read(plugin.source)).joinToString("  ")
                            Text(if (plugin.description.isEmpty()) file else plugin.description + "\n" + file)
                        },
                        trailingContent = {
                            val localSource = local[plugin.fileName]
                            when {
                                // Ni installation ni mise à jour : la copie locale, qui marche, est gardée.
                                localSource?.replace("\r\n", "\n") != plugin.source.replace("\r\n", "\n") && PluginApi.needsNewerApp(plugin.source) ->
                                    Text(
                                        stringResource(R.string.plugins_needs_newer_app_short),
                                        Modifier.widthIn(max = 140.dp),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                localSource == null ->
                                    TextButton(onClick = { onInstall(plugin) { ok -> failed = !ok } }) {
                                        Text(stringResource(R.string.plugins_online_install))
                                    }
                                PluginVersion.updateAvailable(localSource, plugin.source) ->
                                    TextButton(onClick = { pendingUpdate = plugin }) { Text(stringResource(R.string.plugins_online_update)) }
                                else -> Text(stringResource(R.string.plugins_online_installed))
                            }
                        },
                    )
                }
            }
        }
    }
}
