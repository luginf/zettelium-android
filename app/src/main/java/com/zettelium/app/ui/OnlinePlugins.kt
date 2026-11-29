package com.zettelium.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import com.zettelium.app.plugin.PluginCatalog
import com.zettelium.app.plugin.RemotePlugin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Greffons publiés en ligne ; [installed] = noms de fichiers déjà présents. */
@Composable
fun OnlinePlugins(
    installed: Set<String>,
    onInstall: (RemotePlugin, (Boolean) -> Unit) -> Unit,
    onBack: () -> Unit,
) {
    var result by remember { mutableStateOf<Result<List<RemotePlugin>>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        val lang = java.util.Locale.getDefault().language
        result = withContext(Dispatchers.IO) { runCatching { PluginCatalog.fetch(lang) } }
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
            LazyColumn {
                items(plugins, key = { it.fileName }) { plugin ->
                    ListItem(
                        headlineContent = { Text(plugin.name) },
                        supportingContent = {
                            Text(if (plugin.description.isEmpty()) plugin.fileName else plugin.description + "\n" + plugin.fileName)
                        },
                        trailingContent = {
                            if (plugin.fileName in installed) {
                                Text(stringResource(R.string.plugins_online_installed))
                            } else {
                                TextButton(onClick = { onInstall(plugin) { ok -> failed = !ok } }) {
                                    Text(stringResource(R.string.plugins_online_install))
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}
