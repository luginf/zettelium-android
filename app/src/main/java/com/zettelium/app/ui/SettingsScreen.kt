package com.zettelium.app.ui

import android.app.Application
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.unit.dp
import com.zettelium.app.R
import com.zettelium.app.data.storage.AppLanguage
import com.zettelium.app.data.storage.AppSettings
import com.zettelium.app.data.storage.ThemeMode
import com.zettelium.app.parser.ZettelkastenLinks
import java.util.Locale
import kotlin.math.roundToInt

/** Libellé affiché pour chaque mode de thème — pas de `.name` brut dans l'UI. */
@Composable
private fun ThemeMode.label(): String = when (this) {
    ThemeMode.SYSTEM -> stringResource(R.string.common_system)
    ThemeMode.LIGHT -> stringResource(R.string.theme_light)
    ThemeMode.DARK -> stringResource(R.string.theme_dark)
}

/**
 * Nom natif de la langue ("Français", "English") — volontairement **pas**
 * traduit : dans un sélecteur de langue, chaque option s'affiche dans sa
 * propre langue (convention universelle) pour rester reconnaissable même si
 * l'utilisateur ne lit pas la langue actuellement affichée.
 */
private fun AppLanguage.nativeLabel(systemLabel: String): String = when (this) {
    AppLanguage.SYSTEM -> systemLabel
    AppLanguage.FRENCH -> "Français"
    AppLanguage.ENGLISH -> "English"
}

/**
 * Réglages globaux de l'appli (PLAN.md phase 6/6bis/6ter) : thème, couleur
 * dynamique, sauvegarde automatique, police de l'éditeur, motif d'ID
 * Zettelkasten, langue. Pas de ViewModel — [AppSettings] est déjà un état
 * observable partagé (singleton `mutableStateOf`), lu/écrit directement ici.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(application: Application, onBack: () -> Unit, onNavigateToEditorThemes: () -> Unit) {
    val settings = AppSettings.getInstance(application)
    val themeMode by settings.themeMode
    val dynamicColorEnabled by settings.dynamicColorEnabled
    val autosaveEnabled by settings.autosaveEnabled
    val idPattern by settings.idPattern
    val idPatternValid = runCatching { Regex(idPattern) }.isSuccess
    val idGenerationFormat by settings.idGenerationFormat
    val noteExtensions by settings.noteExtensions
    val noteExtensionsFilterDisabled by settings.noteExtensionsFilterDisabled
    val editorFontFamily by settings.editorFontFamily
    val editorFontSizeSp by settings.editorFontSizeSp
    val editorMarginHorizontalDp by settings.editorMarginHorizontalDp
    val editorMarginVerticalDp by settings.editorMarginVerticalDp
    val editorLineSpacing by settings.editorLineSpacing
    val editorColorScheme by settings.editorColorScheme
    val customEditorSchemes by settings.customEditorSchemes
    val appLanguage by settings.appLanguage
    var showFontMenu by remember { mutableStateOf(false) }
    var showThemeMenu by remember { mutableStateOf(false) }
    var showLanguageMenu by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        // `verticalScroll` : sans lui, le contenu déborde silencieusement en bas de l'écran
        // dès qu'il y a plus de réglages que de hauteur d'écran disponible (retour
        // utilisateur : "impossible de descendre en bas du menu") — encore pire une fois le
        // clavier ouvert (`OutlinedTextField` du motif d'ID), qui réduit d'autant la hauteur
        // utile sous `adjustResize`.
        // `imePadding()` : sans lui, sous `adjustResize` + edge-to-edge (`decorFitsSystemWindows
        // = false`), la fenêtre ne se redimensionne pas automatiquement avec le clavier (même
        // constat que l'éditeur, round 2) — le champ motif d'ID restait recouvert par le clavier
        // virtuel même une fois le `verticalScroll` ajouté (round 9), car rien ne signalait au
        // scroll jusqu'où descendre.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(vertical = 8.dp)
                .imePadding(),
        ) {
            Text(
                stringResource(R.string.settings_theme_header),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            ThemeMode.entries.forEach { mode ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { settings.setThemeMode(mode) }
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    RadioButton(selected = themeMode == mode, onClick = { settings.setThemeMode(mode) })
                    Text(mode.label(), modifier = Modifier.padding(start = 8.dp))
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Column {
                        Text(stringResource(R.string.settings_dynamic_color), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.settings_dynamic_color_desc),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(checked = dynamicColorEnabled, onCheckedChange = { settings.setDynamicColorEnabled(it) })
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Column {
                    Text(stringResource(R.string.settings_autosave), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.settings_autosave_desc),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(checked = autosaveEnabled, onCheckedChange = { settings.setAutosaveEnabled(it) })
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text(
                stringResource(R.string.settings_editor_header),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Text(stringResource(R.string.settings_font), style = MaterialTheme.typography.bodyLarge)
                Box {
                    TextButton(onClick = { showFontMenu = true }) {
                        Text(
                            EDITOR_FONTS.find { it.familyName == editorFontFamily }
                                ?.let { stringResource(it.labelRes) }
                                ?: editorFontFamily,
                        )
                    }
                    DropdownMenu(expanded = showFontMenu, onDismissRequest = { showFontMenu = false }) {
                        EDITOR_FONTS.forEach { font ->
                            DropdownMenuItem(
                                text = { Text(stringResource(font.labelRes)) },
                                leadingIcon = {
                                    if (font.familyName == editorFontFamily) {
                                        Icon(Icons.Filled.Check, contentDescription = null)
                                    }
                                },
                                onClick = {
                                    settings.setEditorFontFamily(font.familyName)
                                    showFontMenu = false
                                },
                            )
                        }
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Text(stringResource(R.string.settings_font_size), style = MaterialTheme.typography.bodyLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        enabled = editorFontSizeSp > MIN_FONT_SIZE_SP,
                        onClick = { settings.setEditorFontSizeSp((editorFontSizeSp - 1).coerceAtLeast(MIN_FONT_SIZE_SP)) },
                    ) {
                        Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.settings_font_size_decrease_desc))
                    }
                    Text("${editorFontSizeSp}sp", modifier = Modifier.padding(horizontal = 4.dp))
                    IconButton(
                        enabled = editorFontSizeSp < MAX_FONT_SIZE_SP,
                        onClick = { settings.setEditorFontSizeSp((editorFontSizeSp + 1).coerceAtMost(MAX_FONT_SIZE_SP)) },
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.settings_font_size_increase_desc))
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Text(stringResource(R.string.settings_margin_horizontal), style = MaterialTheme.typography.bodyLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        enabled = editorMarginHorizontalDp > MIN_MARGIN_DP,
                        onClick = { settings.setEditorMarginHorizontalDp((editorMarginHorizontalDp - MARGIN_STEP_DP).coerceAtLeast(MIN_MARGIN_DP)) },
                    ) {
                        Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.action_decrease))
                    }
                    Text("${editorMarginHorizontalDp}dp", modifier = Modifier.padding(horizontal = 4.dp))
                    IconButton(
                        enabled = editorMarginHorizontalDp < MAX_MARGIN_DP,
                        onClick = { settings.setEditorMarginHorizontalDp((editorMarginHorizontalDp + MARGIN_STEP_DP).coerceAtMost(MAX_MARGIN_DP)) },
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_increase))
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Text(stringResource(R.string.settings_margin_vertical), style = MaterialTheme.typography.bodyLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        enabled = editorMarginVerticalDp > MIN_MARGIN_DP,
                        onClick = { settings.setEditorMarginVerticalDp((editorMarginVerticalDp - MARGIN_STEP_DP).coerceAtLeast(MIN_MARGIN_DP)) },
                    ) {
                        Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.action_decrease))
                    }
                    Text("${editorMarginVerticalDp}dp", modifier = Modifier.padding(horizontal = 4.dp))
                    IconButton(
                        enabled = editorMarginVerticalDp < MAX_MARGIN_DP,
                        onClick = { settings.setEditorMarginVerticalDp((editorMarginVerticalDp + MARGIN_STEP_DP).coerceAtMost(MAX_MARGIN_DP)) },
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_increase))
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Text(stringResource(R.string.settings_line_spacing), style = MaterialTheme.typography.bodyLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        enabled = editorLineSpacing > MIN_LINE_SPACING,
                        onClick = { settings.setEditorLineSpacing(((editorLineSpacing - LINE_SPACING_STEP).coerceAtLeast(MIN_LINE_SPACING) * 10).roundToInt() / 10f) },
                    ) {
                        Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.action_decrease))
                    }
                    Text(String.format(Locale.getDefault(), "%.1f", editorLineSpacing), modifier = Modifier.padding(horizontal = 4.dp))
                    IconButton(
                        enabled = editorLineSpacing < MAX_LINE_SPACING,
                        onClick = { settings.setEditorLineSpacing(((editorLineSpacing + LINE_SPACING_STEP).coerceAtMost(MAX_LINE_SPACING) * 10).roundToInt() / 10f) },
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_increase))
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Text(stringResource(R.string.settings_editor_theme), style = MaterialTheme.typography.bodyLarge)
                val materialLabel = stringResource(R.string.settings_editor_theme_material)
                Box {
                    TextButton(onClick = { showThemeMenu = true }) {
                        Text(if (editorColorScheme == "material") materialLabel else editorColorScheme.replaceFirstChar { it.uppercase() })
                    }
                    DropdownMenu(expanded = showThemeMenu, onDismissRequest = { showThemeMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(materialLabel) },
                            leadingIcon = { if (editorColorScheme == "material") Icon(Icons.Filled.Check, contentDescription = null) },
                            onClick = {
                                settings.setEditorColorScheme("material")
                                showThemeMenu = false
                            },
                        )
                        (EDITOR_COLOR_SCHEMES.keys + customEditorSchemes.keys).forEach { schemeKey ->
                            DropdownMenuItem(
                                text = { Text(schemeKey.replaceFirstChar { it.uppercase() }) },
                                leadingIcon = {
                                    if (editorColorScheme == schemeKey) Icon(Icons.Filled.Check, contentDescription = null)
                                },
                                onClick = {
                                    settings.setEditorColorScheme(schemeKey)
                                    showThemeMenu = false
                                },
                            )
                        }
                    }
                }
            }
            // Aperçu sombre/clair du thème sélectionné + accès à l'éditeur de thèmes
            // (`EditorThemesScreen`, liste + création/modification/duplication/suppression)
            // — porté de la disposition `SchemesTab` de writhdeck-android/SettingsScreen.kt
            // (retour utilisateur explicite : rapprocher l'UI de zettelium de celle-ci).
            val previewScheme = (EDITOR_COLOR_SCHEMES + customEditorSchemes)[editorColorScheme]
            if (previewScheme != null) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        stringResource(R.string.scheme_tab_dark),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    )
                    Spacer(Modifier.width(4.dp))
                    listOf(previewScheme.background, previewScheme.text, previewScheme.selection, previewScheme.heading, previewScheme.comment, previewScheme.markup)
                        .forEach { SchemePreviewSwatch(it) }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        stringResource(R.string.scheme_tab_light),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                    )
                    Spacer(Modifier.width(4.dp))
                    listOf(previewScheme.backgroundAlt, previewScheme.textAlt, previewScheme.selectionAlt, previewScheme.headingAlt, previewScheme.commentAlt, previewScheme.markupAlt)
                        .forEach { SchemePreviewSwatch(it) }
                }
            }
            OutlinedButton(
                onClick = onNavigateToEditorThemes,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Text(stringResource(R.string.settings_editor_theme_edit_colors))
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Text(stringResource(R.string.settings_language_header), style = MaterialTheme.typography.bodyLarge)
                val systemLabel = stringResource(R.string.common_system)
                Box {
                    TextButton(onClick = { showLanguageMenu = true }) {
                        Text(appLanguage.nativeLabel(systemLabel))
                    }
                    DropdownMenu(expanded = showLanguageMenu, onDismissRequest = { showLanguageMenu = false }) {
                        AppLanguage.entries.forEach { language ->
                            DropdownMenuItem(
                                text = { Text(language.nativeLabel(systemLabel)) },
                                leadingIcon = {
                                    if (language == appLanguage) Icon(Icons.Filled.Check, contentDescription = null)
                                },
                                onClick = {
                                    settings.setAppLanguage(language)
                                    showLanguageMenu = false
                                },
                            )
                        }
                    }
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text(
                stringResource(R.string.settings_files_header),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                OutlinedTextField(
                    value = noteExtensions,
                    onValueChange = { settings.setNoteExtensions(it) },
                    singleLine = true,
                    enabled = !noteExtensionsFilterDisabled,
                    label = { Text(stringResource(R.string.settings_note_extensions_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.settings_note_extensions_help),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(R.string.settings_note_extensions_filter_disabled), style = MaterialTheme.typography.bodyLarge)
                        Text(
                            stringResource(R.string.settings_note_extensions_filter_disabled_desc),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(
                        checked = noteExtensionsFilterDisabled,
                        onCheckedChange = { settings.setNoteExtensionsFilterDisabled(it) },
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text(
                stringResource(R.string.settings_zettelkasten_header),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                OutlinedTextField(
                    value = idPattern,
                    onValueChange = { settings.setIdPattern(it) },
                    singleLine = true,
                    isError = !idPatternValid,
                    label = { Text(stringResource(R.string.settings_id_pattern_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    if (idPatternValid) {
                        stringResource(R.string.settings_id_pattern_help)
                    } else {
                        stringResource(R.string.settings_id_pattern_invalid, DEFAULT_ID_PATTERN_HINT)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp),
                )

                OutlinedTextField(
                    value = idGenerationFormat,
                    onValueChange = { settings.setIdGenerationFormat(it) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.settings_id_generation_format_label)) },
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                )
                Text(
                    stringResource(R.string.settings_id_generation_format_help, "%Y", "%M", "%D", "%h", "%m", "%s"),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
                // Aperçu en direct : les deux réglages sont des mécanismes différents (motif de
                // détection = regex arbitraire, format de génération = substitution de tokens)
                // qui ne peuvent pas se déduire l'un de l'autre — ce rappel visuel aide
                // l'utilisateur à les garder cohérents lui-même (voir doc de `generateId`).
                val previewId = remember(idGenerationFormat) {
                    runCatching { ZettelkastenLinks.generateId(format = idGenerationFormat) }.getOrElse { "" }
                }
                val previewMatches = remember(previewId, idPattern, idPatternValid) {
                    previewId.isNotEmpty() && idPatternValid && runCatching { Regex(idPattern).containsMatchIn(previewId) }.getOrDefault(false)
                }
                if (previewId.isNotEmpty()) {
                    Text(
                        stringResource(R.string.settings_id_generation_preview, previewId) + " — " + stringResource(
                            if (previewMatches) R.string.settings_id_generation_preview_match else R.string.settings_id_generation_preview_mismatch,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
}

/** Pastille de couleur pour l'aperçu sombre/clair du thème d'éditeur sélectionné — porté de `SchemePreviewSwatch` (writhdeck-android/SettingsScreen.kt). */
@Composable
private fun SchemePreviewSwatch(hex: String) {
    val color = remember(hex) {
        val s = hex.trim().removePrefix("#")
        try {
            if (s.length != 6) Color.Gray else Color(0xFF000000.toInt() or s.toInt(16))
        } catch (_: Exception) {
            Color.Gray
        }
    }
    Box(Modifier.size(18.dp).background(color).border(0.5.dp, Color.Gray.copy(alpha = 0.4f)))
}

private const val DEFAULT_ID_PATTERN_HINT = "\\d{14}"
private const val MIN_FONT_SIZE_SP = 10
private const val MAX_FONT_SIZE_SP = 32
private const val MIN_MARGIN_DP = 0
private const val MAX_MARGIN_DP = 200
private const val MARGIN_STEP_DP = 4
private const val MIN_LINE_SPACING = 0.8f
private const val MAX_LINE_SPACING = 3.0f
private const val LINE_SPACING_STEP = 0.1f
