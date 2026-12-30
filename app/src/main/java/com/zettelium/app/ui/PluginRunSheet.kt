package com.zettelium.app.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zettelium.app.R
import com.zettelium.app.plugin.PluginEntry
import com.zettelium.app.plugin.SCOPE_NOTE
import com.zettelium.app.plugin.SCOPE_REPOSITORY
import com.zettelium.app.plugin.SCOPE_SELECTION
import com.zettelium.app.plugin.pluginScopeAllows
import androidx.compose.ui.graphics.Color
import com.zettelium.app.plugin.RemotePlugin

/**
 * Greffons JS disponibles dans le sous-dossier `plugins/` du dépôt (voir
 * `~/src/zettelium/zettelium-plugins/CLAUDE.md` et `EditorViewModel.loadPlugins`) — tap
 * pour exécuter sur le contenu actuel de la note (voir `EditorViewModel.runPlugin`).
 *
 * L'icône de réglage bascule en mode "gérer" : une case à cocher par greffon pour l'activer ou
 * le désactiver (un greffon désactivé reste installé mais disparaît de la liste, voir
 * `AppSettings.disabledPlugins`).
 *
 * `LazyColumn`, pas un `Column` + `forEach` : même correction que `TocPanel`/
 * `BacklinksPanel`/`BackupRestoreSheet` — un `Column` simple ne défile pas dans
 * `ModalBottomSheet`.
 */
@Composable
fun PluginRunSheet(
    plugins: List<PluginEntry>,
    disabled: Set<String>,
    onToggleDisabled: (PluginEntry, Boolean) -> Unit,
    order: List<String>,
    onReorder: (List<String>) -> Unit,
    colors: Map<String, String>,
    onColorChange: (PluginEntry, String?) -> Unit,
    onSelect: (Uri) -> Unit,
    onInstall: (RemotePlugin, (Boolean) -> Unit) -> Unit,
    onRemove: (PluginEntry) -> Unit,
    modifier: Modifier = Modifier,
    // Réglages : gestion seule, sans lancement ; [subtitle] = dépôt concerné.
    manageOnly: Boolean = false,
    subtitle: String? = null,
    // Listes "au démarrage" / "à la création" et options, dans zettelium.json (mode gérer).
    settingsHolder: PluginSettingsHolder? = null,
    // Où l'on se trouve : les greffons non applicables sont grisés.
    context: String = SCOPE_NOTE,
    hasSelection: Boolean = false,
) {
    var manage by remember { mutableStateOf(manageOnly) }
    var listKind by remember { mutableStateOf<String?>(null) }
    var optionsFor by remember { mutableStateOf<PluginEntry?>(null) }
    if (settingsHolder != null) {
        PluginSettingsDialogs(listKind, { listKind = null }, optionsFor, { optionsFor = null }, plugins, settingsHolder)
    }
    var pendingRemove by remember { mutableStateOf<PluginEntry?>(null) }
    pendingRemove?.let { plugin ->
        AlertDialog(
            onDismissRequest = { pendingRemove = null },
            title = { Text(stringResource(R.string.plugins_remove_title)) },
            text = { Text(stringResource(R.string.plugins_remove_confirm, plugin.displayName, plugin.fileName)) },
            confirmButton = {
                TextButton(onClick = { pendingRemove = null; onRemove(plugin) }) { Text(stringResource(R.string.plugins_remove)) }
            },
            dismissButton = { TextButton(onClick = { pendingRemove = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
    var online by remember { mutableStateOf(false) }
    if (online) {
        OnlinePlugins(plugins, onInstall) { online = false }
        return
    }
    val sorted = plugins.sortedWith(
        compareBy<PluginEntry> { order.indexOf(it.fileName).takeIf { i -> i >= 0 } ?: Int.MAX_VALUE }.thenBy { it.displayName },
    )
    val visible = if (manage) sorted else sorted.filter { it.fileName !in disabled }
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                stringResource(if (manage) R.string.editor_plugins_manage_title else R.string.editor_plugins_title),
                style = MaterialTheme.typography.titleMedium,
            )
            if (plugins.isNotEmpty() && !manageOnly) {
                if (manage) {
                    TextButton(onClick = { manage = false }) { Text(stringResource(R.string.editor_plugins_manage_done)) }
                } else {
                    IconButton(onClick = { manage = true }) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.editor_plugins_manage))
                    }
                }
            }
        }
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
        }
        if (plugins.isEmpty()) {
            Text(
                stringResource(R.string.editor_plugins_empty),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        } else if (visible.isEmpty()) {
            Text(
                stringResource(R.string.editor_plugins_all_disabled),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        } else {
            LazyColumn(Modifier.weight(1f, fill = false)) {
                items(visible, key = { it.uri }) { plugin ->
                    val enabled = plugin.fileName !in disabled
                    val allowed = manage || pluginScopeAllows(plugin.scope, context, hasSelection)
                    val reason = if (allowed) null else stringResource(
                        when (plugin.scope) {
                            SCOPE_REPOSITORY -> R.string.plugins_needs_repo
                            SCOPE_SELECTION -> R.string.plugins_needs_selection
                            else -> R.string.plugins_needs_note
                        }
                    )
                    ListItem(
                        headlineContent = {
                            Text(plugin.displayName, color = if (allowed) Color.Unspecified else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f))
                        },
                        supportingContent = if (manage || plugin.needsNewerApp) ({
                            Column {
                                if (manage) Text(plugin.fileName)
                                if (plugin.needsNewerApp) {
                                    Text(stringResource(R.string.plugins_needs_newer_app_short), color = MaterialTheme.colorScheme.error)
                                }
                                if (manage && plugin.hasOptions && settingsHolder != null) {
                                    TextButton(onClick = { optionsFor = plugin }) { Text(stringResource(R.string.plugins_options)) }
                                }
                            }
                        }) else reason?.let { { Text(it) } },
                        leadingContent = colors[plugin.fileName]?.let { hex ->
                            { PluginDot(hex, if (manage) ({ onColorChange(plugin, nextSwatch(hex)) }) else null) }
                        } ?: if (manage) ({ PluginDot(null) { onColorChange(plugin, nextSwatch(null)) } }) else null,
                        trailingContent = if (manage) ({
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val names = sorted.map { it.fileName }
                                val index = names.indexOf(plugin.fileName)
                                fun move(delta: Int) {
                                    val reordered = names.toMutableList()
                                    reordered.add(index + delta, reordered.removeAt(index))
                                    onReorder(reordered)
                                }
                                IconButton(onClick = { move(-1) }, enabled = index > 0) {
                                    Icon(Icons.Filled.KeyboardArrowUp, contentDescription = stringResource(R.string.editor_plugins_move_up))
                                }
                                IconButton(onClick = { move(1) }, enabled = index < names.lastIndex) {
                                    Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.editor_plugins_move_down))
                                }
                                Checkbox(checked = enabled, onCheckedChange = { onToggleDisabled(plugin, !it) })
                                IconButton(onClick = { pendingRemove = plugin }) {
                                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.plugins_remove))
                                }
                            }
                        }) else null,
                        modifier = Modifier.clickable {
                            if (manage) onToggleDisabled(plugin, enabled) else if (allowed) onSelect(plugin.uri)
                        },
                    )
                }
            }
        }
        if (manage && settingsHolder != null) {
            Row(Modifier.padding(horizontal = 4.dp)) {
                TextButton(onClick = { listKind = "startup" }) { Text(stringResource(R.string.plugins_startup)) }
                TextButton(onClick = { listKind = "onCreate" }) { Text(stringResource(R.string.plugins_on_create_list)) }
            }
        }
        if (manage || plugins.isEmpty()) {
            TextButton(onClick = { online = true }, modifier = Modifier.padding(horizontal = 4.dp)) {
                Text(stringResource(R.string.plugins_search_online))
            }
        }
    }
}

/** Couleur suivante dans la palette : aucune -> 8 teintes -> aucune. */
private fun nextSwatch(current: String?): String? =
    REPOSITORY_COLOR_SWATCHES.getOrNull((current?.let { REPOSITORY_COLOR_SWATCHES.indexOf(it) } ?: -1) + 1)

/** Puce de couleur ; [hex] `null` = contour vide (mode gérer, pour en choisir une). */
@Composable
private fun PluginDot(hex: String?, onClick: (() -> Unit)? = null) {
    val base = Modifier.size(20.dp).clip(CircleShape)
    val shaped = if (hex != null) base.background(parseColorTag(hex)) else base.border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
    Box(if (onClick != null) shaped.clickable(onClick = onClick) else shaped)
}
