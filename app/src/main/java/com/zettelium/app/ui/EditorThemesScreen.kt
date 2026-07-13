package com.zettelium.app.ui

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zettelium.app.R
import com.zettelium.app.data.storage.AppSettings
import com.zettelium.app.ui.theme.resolveDarkTheme

private val COLOR_LABEL_KEYS = listOf(
    R.string.scheme_color_label_background,
    R.string.scheme_color_label_text,
    R.string.scheme_color_label_selection,
    R.string.scheme_color_label_heading,
    R.string.scheme_color_label_comment,
    R.string.scheme_color_label_markup,
)

private fun EditorColorScheme.darkList() = listOf(background, text, selection, heading, comment, markup)
private fun EditorColorScheme.lightList() = listOf(backgroundAlt, textAlt, selectionAlt, headingAlt, commentAlt, markupAlt)

private fun schemeFromLists(dark: List<String>, light: List<String>) = EditorColorScheme(
    background = dark[0], text = dark[1], selection = dark[2],
    heading = dark[3], comment = dark[4], markup = dark[5],
    backgroundAlt = light[0], textAlt = light[1], selectionAlt = light[2],
    headingAlt = light[3], commentAlt = light[4], markupAlt = light[5],
)

private fun parseHex(hex: String): Color? {
    val s = hex.trim().removePrefix("#")
    return try {
        if (s.length != 6) null else Color(0xFF000000.toInt() or s.toInt(16))
    } catch (_: Exception) {
        null
    }
}

/**
 * Gestion des thèmes de couleurs de l'éditeur (liste + éditeur) — porté de
 * `writhdeck-android/SchemeConfigScreen.kt` (retour utilisateur explicite : rapprocher
 * l'UI de zettelium de celle de writhdeck-android pour cet écran), adapté au modèle à 6
 * couleurs de [EditorColorScheme] (pas 8 : zettelium n'a pas de barre d'outils
 * thématisée séparément, voir `EditorColorSchemes.kt`) et à [AppSettings] (pas de
 * `WrithdeckViewModel`/`StateFlow` ici — état observable partagé comme le reste
 * d'`AppSettings`).
 */
@Composable
fun EditorThemesScreen(application: Application, onBack: () -> Unit) {
    val settings = AppSettings.getInstance(application)
    val customSchemes by settings.customEditorSchemes
    val activeScheme by settings.editorColorScheme

    // null = liste ; non-null = Pair(nomOriginal, couleurs) — nomOriginal="" signifie nouveau thème.
    var editing by remember { mutableStateOf<Pair<String, EditorColorScheme>?>(null) }

    // Présélectionne l'onglet Sombre/Clair de l'éditeur selon le mode de thème effectif
    // actuel (retour utilisateur explicite) — même résolution que `EditorScreen`/
    // `ZetteliumTheme`, pas de `when` dupliqué.
    val useDarkTheme = resolveDarkTheme(settings)

    val editState = editing
    if (editState != null) {
        val (origName, baseColors) = editState
        EditorThemeEditor(
            originalName = origName,
            initialColors = baseColors,
            initialTab = if (useDarkTheme) 0 else 1,
            onSave = { newName, colors ->
                if (origName.isNotEmpty() && origName !in EDITOR_COLOR_SCHEMES && origName != newName) {
                    settings.deleteCustomEditorScheme(origName)
                }
                settings.saveCustomEditorScheme(newName, colors)
                editing = null
            },
            onCancel = { editing = null },
        )
    } else {
        EditorThemeList(
            allSchemes = EDITOR_COLOR_SCHEMES + customSchemes,
            customSchemeNames = customSchemes.keys,
            activeScheme = activeScheme,
            onSelect = { settings.setEditorColorScheme(it) },
            onEdit = { name ->
                val base = customSchemes[name] ?: EDITOR_COLOR_SCHEMES[name] ?: EDITOR_COLOR_SCHEMES.getValue("default")
                editing = name to base
            },
            onNew = { editing = "" to EDITOR_COLOR_SCHEMES.getValue("default") },
            onDuplicate = { name, colors -> settings.saveCustomEditorScheme(name, colors) },
            onDelete = { settings.deleteCustomEditorScheme(it) },
            onBack = onBack,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorThemeList(
    allSchemes: Map<String, EditorColorScheme>,
    customSchemeNames: Set<String>,
    activeScheme: String,
    onSelect: (String) -> Unit,
    onEdit: (String) -> Unit,
    onNew: () -> Unit,
    onDuplicate: (String, EditorColorScheme) -> Unit,
    onDelete: (String) -> Unit,
    onBack: () -> Unit,
) {
    var duplicating by remember { mutableStateOf<Pair<String, EditorColorScheme>?>(null) }
    var dupName by remember { mutableStateOf("") }
    var dupError by remember { mutableStateOf("") }

    val nameEmptyError = stringResource(R.string.scheme_duplicate_error_empty)
    val nameExistsErrorTemplate = stringResource(R.string.scheme_duplicate_error_exists)

    duplicating?.let { (origName, origColors) ->
        AlertDialog(
            onDismissRequest = { duplicating = null },
            title = { Text(stringResource(R.string.scheme_duplicate_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        String.format(stringResource(R.string.scheme_duplicate_prompt), origName),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = dupName,
                        onValueChange = { dupName = it; dupError = "" },
                        singleLine = true,
                        isError = dupError.isNotEmpty(),
                        supportingText = if (dupError.isNotEmpty()) { { Text(dupError) } } else null,
                        textStyle = TextStyle(fontFamily = FontFamily.Monospace),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val n = dupName.trim()
                    when {
                        n.isEmpty() -> dupError = nameEmptyError
                        allSchemes.containsKey(n) -> dupError = String.format(nameExistsErrorTemplate, n)
                        else -> {
                            onDuplicate(n, origColors)
                            duplicating = null
                        }
                    }
                }) { Text(stringResource(R.string.scheme_duplicate_create)) }
            },
            dismissButton = {
                TextButton(onClick = { duplicating = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.scheme_list_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = onNew) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.scheme_new_desc))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
            items(allSchemes.entries.toList(), key = { it.key }) { (name, colors) ->
                EditorThemeRow(
                    name = name,
                    colors = colors,
                    isActive = name == activeScheme,
                    isCustom = name in customSchemeNames,
                    onSelect = { onSelect(name) },
                    onEdit = { onEdit(name) },
                    onDuplicate = { dupName = "${name}_copy"; dupError = ""; duplicating = name to colors },
                    onDelete = { onDelete(name) },
                )
                HorizontalDivider()
            }
        }
    }
}

@Composable
private fun EditorThemeRow(
    name: String,
    colors: EditorColorScheme,
    isActive: Boolean,
    isCustom: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else Color.Transparent,
            )
            .clickable(onClick = onSelect)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ColorSwatch(colors.background)
        Spacer(Modifier.width(3.dp))
        ColorSwatch(colors.heading)
        Spacer(Modifier.width(3.dp))
        ColorSwatch(colors.backgroundAlt)
        Spacer(Modifier.width(12.dp))
        Text(
            text = name.replaceFirstChar { it.uppercase() },
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
        )
        if (isActive) {
            Icon(
                Icons.Filled.Check,
                contentDescription = stringResource(R.string.scheme_active_desc),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        IconButton(onClick = onDuplicate, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.scheme_duplicate_desc), modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onEdit, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Filled.Edit, contentDescription = stringResource(R.string.scheme_edit_desc), modifier = Modifier.size(18.dp))
        }
        if (isCustom) {
            IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.scheme_delete_desc), modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun ColorSwatch(hex: String, size: Dp = 18.dp, onClick: (() -> Unit)? = null) {
    Box(
        modifier = Modifier
            .size(size)
            .background(parseHex(hex) ?: Color.Gray)
            .border(0.5.dp, Color.Gray.copy(alpha = 0.4f))
            .let { m -> if (onClick != null) m.clickable(onClick = onClick) else m },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditorThemeEditor(
    originalName: String,
    initialColors: EditorColorScheme,
    initialTab: Int,
    onSave: (name: String, colors: EditorColorScheme) -> Unit,
    onCancel: () -> Unit,
) {
    var nameField by remember(originalName) { mutableStateOf(originalName) }
    var darkFields by remember(originalName) { mutableStateOf(initialColors.darkList()) }
    var lightFields by remember(originalName) { mutableStateOf(initialColors.lightList()) }
    var selectedTab by remember(originalName) { mutableStateOf(initialTab) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        if (originalName.isEmpty()) stringResource(R.string.scheme_editor_title_new)
                        else String.format(stringResource(R.string.scheme_editor_title_edit), originalName),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_cancel))
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = nameField,
                onValueChange = { nameField = it },
                label = { Text(stringResource(R.string.scheme_name_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = { Text(stringResource(R.string.scheme_tab_dark)) },
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text(stringResource(R.string.scheme_tab_light)) },
                )
            }
            Column(
                modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 4.dp),
            ) {
                COLOR_LABEL_KEYS.forEachIndexed { i, labelKey ->
                    val value = if (selectedTab == 0) darkFields[i] else lightFields[i]
                    ColorField(
                        label = stringResource(labelKey),
                        value = value,
                        onValueChange = { v ->
                            if (selectedTab == 0) darkFields = darkFields.toMutableList().also { it[i] = v }
                            else lightFields = lightFields.toMutableList().also { it[i] = v }
                        },
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.action_cancel)) }
                // Icône de disquette (retour utilisateur explicite, round 10bis) : confirme
                // visuellement que le thème est bien enregistré, pas seulement fermé.
                Button(
                    onClick = { onSave(nameField.trim(), schemeFromLists(darkFields, lightFields)) },
                    enabled = nameField.isNotBlank(),
                ) {
                    Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.scheme_save))
                }
            }
        }
    }
}

@Composable
private fun ColorField(label: String, value: String, onValueChange: (String) -> Unit) {
    var showPicker by remember { mutableStateOf(false) }

    if (showPicker) {
        ColorPickerDialog(
            initialHex = value,
            onConfirm = { hex -> onValueChange(hex); showPicker = false },
            onDismiss = { showPicker = false },
        )
    }

    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text = label, modifier = Modifier.width(92.dp), style = MaterialTheme.typography.bodySmall)
        ColorSwatch(value, size = 28.dp, onClick = { showPicker = true })
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            modifier = Modifier.weight(1f),
            textStyle = TextStyle(fontFamily = FontFamily.Monospace),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
            isError = value.isNotEmpty() && parseHex(value) == null,
        )
    }
}
