package com.zettelium.app.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zettelium.app.R
import com.zettelium.app.plugin.PluginEntry
import com.zettelium.app.plugin.PluginOption
import com.zettelium.app.plugin.PluginSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Réglages des greffons lus dans le `zettelium.json` du dépôt maison de [currentTreeUri] ; [save] réécrit ce fichier. */
class PluginSettingsHolder(val settings: PluginSettings, val save: (PluginSettings) -> Unit, val failed: Boolean, val dismissFailure: () -> Unit)

@Composable
fun rememberPluginSettings(application: Application, currentTreeUri: String?): PluginSettingsHolder {
    var settings by remember(currentTreeUri) { mutableStateOf(PluginSettings()) }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(currentTreeUri) {
        if (currentTreeUri == null) return@LaunchedEffect
        settings = withContext(Dispatchers.IO) {
            runCatching { PluginSettings.read(application, PluginSettings.homeTreeUri(application, currentTreeUri)) }.getOrDefault(PluginSettings())
        }
    }
    return PluginSettingsHolder(
        settings = settings,
        save = { updated ->
            if (currentTreeUri != null) scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching { PluginSettings.write(application, PluginSettings.homeTreeUri(application, currentTreeUri), updated) }.getOrDefault(false)
                }
                if (ok) settings = updated else failed = true
            }
        },
        failed = failed,
        dismissFailure = { failed = false },
    )
}

/** Valeurs effectives des [options] : celles enregistrées dans [saved], sinon le défaut du greffon. */
fun resolvePluginOptions(options: List<PluginOption>, saved: Map<String, Any?>): Map<String, Any?> =
    options.associate { o ->
        val v = saved[o.key]
        o.key to when (o.type) {
            "bool" -> v as? Boolean ?: o.default
            "choice" -> (v as? String)?.takeIf { id -> o.choices.any { it.first == id } } ?: o.default
            else -> v as? String ?: o.default
        }
    }

/** Liste ordonnée de greffons (démarrage / création) : ajout, retrait, monter, descendre. */
@Composable
fun PluginListDialog(
    title: String,
    hint: String,
    names: List<String>,
    available: List<PluginEntry>,
    onChange: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val nameOf = { file: String -> available.firstOrNull { it.fileName == file }?.displayName ?: file }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(hint, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 8.dp))
                Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                    if (names.isEmpty()) Text(stringResource(R.string.plugins_list_empty))
                    names.forEachIndexed { index, file ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("${index + 1}. ${nameOf(file)}", modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = { onChange(names.toMutableList().apply { add(index - 1, removeAt(index)) }) },
                                enabled = index > 0,
                            ) { Icon(Icons.Filled.KeyboardArrowUp, contentDescription = stringResource(R.string.editor_plugins_move_up)) }
                            IconButton(
                                onClick = { onChange(names.toMutableList().apply { add(index + 1, removeAt(index)) }) },
                                enabled = index < names.lastIndex,
                            ) { Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.editor_plugins_move_down)) }
                            IconButton(onClick = { onChange(names - file) }) {
                                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.plugins_remove))
                            }
                        }
                    }
                }
                val candidates = available.filter { it.fileName !in names }
                if (candidates.isNotEmpty()) {
                    Text(stringResource(R.string.plugins_list_add), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 8.dp))
                    Column(Modifier.heightIn(max = 140.dp).verticalScroll(rememberScrollState())) {
                        candidates.forEach { plugin ->
                            TextButton(onClick = { onChange(names + plugin.fileName) }) { Text("+ ${plugin.displayName}") }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.ok)) } },
    )
}

/** Formulaire généré depuis `Plugin.options` ; [onSave] reçoit toutes les valeurs. */
@Composable
fun PluginOptionsDialog(
    title: String,
    options: List<PluginOption>,
    saved: Map<String, Any?>,
    onSave: (Map<String, Any?>) -> Unit,
    onDismiss: () -> Unit,
) {
    val values = remember { mutableStateMapOf<String, Any?>().apply { putAll(resolvePluginOptions(options, saved)) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                options.forEach { o ->
                    when (o.type) {
                        "bool" -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = values[o.key] as? Boolean ?: false, onCheckedChange = { values[o.key] = it })
                            Text(o.label)
                        }
                        "choice" -> Column(Modifier.padding(vertical = 4.dp)) {
                            Text(o.label, style = MaterialTheme.typography.labelMedium)
                            o.choices.forEach { (id, label) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(selected = values[o.key] == id, onClick = { values[o.key] = id })
                                    Text(label)
                                }
                            }
                        }
                        else -> OutlinedTextField(
                            value = values[o.key] as? String ?: "",
                            onValueChange = { values[o.key] = it },
                            label = { Text(o.label) },
                            singleLine = o.type != "longtext",
                            minLines = if (o.type == "longtext") 6 else 1,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(values.toMap()) }) { Text(stringResource(R.string.plugins_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

/** Dialogues des réglages de greffons ouverts depuis la feuille de gestion (listes, options, échec d'écriture). */
@Composable
fun PluginSettingsDialogs(
    listKind: String?,
    onCloseList: () -> Unit,
    optionsFor: PluginEntry?,
    onCloseOptions: () -> Unit,
    plugins: List<PluginEntry>,
    holder: PluginSettingsHolder,
) {
    val settings = holder.settings
    listKind?.let { kind ->
        val startup = kind == "startup"
        PluginListDialog(
            title = stringResource(if (startup) R.string.plugins_startup else R.string.plugins_on_create_list),
            hint = stringResource(if (startup) R.string.plugins_startup_hint else R.string.plugins_on_create_hint),
            names = if (startup) settings.startup else settings.onCreate,
            available = plugins,
            onChange = { names -> holder.save(if (startup) settings.copy(startup = names) else settings.copy(onCreate = names)) },
            onDismiss = onCloseList,
        )
    }
    optionsFor?.let { plugin ->
        val app = LocalContext.current.applicationContext as Application
        var declared by remember(plugin) { mutableStateOf<List<PluginOption>?>(null) }
        LaunchedEffect(plugin) {
            declared = withContext(Dispatchers.IO) {
                com.zettelium.app.plugin.PluginHost.readOptions(
                    com.zettelium.app.plugin.PluginFiles.readSource(app, plugin), java.util.Locale.getDefault().language,
                )
            }
        }
        declared?.let { list ->
            if (list.isEmpty()) onCloseOptions() else PluginOptionsDialog(
                title = stringResource(R.string.plugins_options_title, plugin.displayName),
                options = list,
                saved = settings.options[plugin.fileName].orEmpty(),
                onSave = { values ->
                    holder.save(settings.copy(options = settings.options + (plugin.fileName to values)))
                    onCloseOptions()
                },
                onDismiss = onCloseOptions,
            )
        }
    }
    if (holder.failed) {
        AlertDialog(
            onDismissRequest = holder.dismissFailure,
            text = { Text(stringResource(R.string.plugins_settings_failed)) },
            confirmButton = { TextButton(onClick = holder.dismissFailure) { Text(stringResource(android.R.string.ok)) } },
        )
    }
}
