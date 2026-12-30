package com.zettelium.app.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import android.app.Application
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.zettelium.app.R
import com.zettelium.app.data.AppDatabase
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
    AppLanguage.SPANISH -> "Español"
    AppLanguage.GERMAN -> "Deutsch"
}

/** Curseur de grossissement ; appliqué au relâchement (l'activité est alors recréée). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun UiScaleSetting(value: Float, onChange: (Float) -> Unit) {
    var shown by remember(value) { mutableStateOf(value) }
    // Le changement de taille décale toute la page : ramener le curseur à l'écran pour continuer
    // à l'ajuster (Android : l'activité est recréée, d'où rememberSaveable).
    val view = remember { BringIntoViewRequester() }
    var applied by rememberSaveable { mutableStateOf(value) }
    LaunchedEffect(value) {
        if (applied != value) {
            applied = value
            repeat(2) { withFrameNanos { } }
            view.bringIntoView()
        }
    }
    Column(Modifier.bringIntoViewRequester(view).fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.settings_ui_scale, String.format(Locale.getDefault(), "%.1f", shown)),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            if (value != 1f) TextButton(onClick = { onChange(1f) }) { Text(stringResource(R.string.settings_ui_scale_reset)) }
        }
        Slider(
            value = shown,
            onValueChange = { shown = (it * 10).roundToInt() / 10f },
            onValueChangeFinished = { onChange(shown) },
            valueRange = AppSettings.UI_SCALE_MIN..AppSettings.UI_SCALE_MAX,
        )
    }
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
    val keepScreenOnEnabled by settings.keepScreenOnEnabled
    val idPattern by settings.idPattern
    val idPatternValid = runCatching { Regex(idPattern) }.isSuccess
    val idGenerationFormat by settings.idGenerationFormat
    val noteExtensions by settings.noteExtensions
    val noteExtensionsFilterDisabled by settings.noteExtensionsFilterDisabled
    val searchAccentSensitive by settings.searchAccentSensitive
    val editorFontFamily by settings.editorFontFamily
    val editorFontSizeSp by settings.editorFontSizeSp
    val editorMarginHorizontalDp by settings.editorMarginHorizontalDp
    val editorMarginVerticalDp by settings.editorMarginVerticalDp
    val editorLineSpacing by settings.editorLineSpacing
    val previewFontFamily by settings.previewFontFamily
    val previewFontSizeSp by settings.previewFontSizeSp
    val previewHeadingScale by settings.previewHeadingScale
    val previewLineSpacing by settings.previewLineSpacing
    val previewMarginHorizontalDp by settings.previewMarginHorizontalDp
    val previewTextIndentDp by settings.previewTextIndentDp
    val previewHeadingSpacingDp by settings.previewHeadingSpacingDp
    val editorColorScheme by settings.editorColorScheme
    val customEditorSchemes by settings.customEditorSchemes
    val appLanguage by settings.appLanguage
    val globalPluginsRepositoryId by settings.globalPluginsRepositoryId
    val repositories by remember { AppDatabase.getInstance(application).repositoryDao().observeAll() }
        .collectAsState(initial = emptyList())
    var showFontMenu by remember { mutableStateOf(false) }
    var showPreviewFontMenu by remember { mutableStateOf(false) }
    var customFonts by remember { mutableStateOf(CustomFonts.list(application)) }
    var importTargetIsPreview by remember { mutableStateOf(false) }
    val importFontLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val name = CustomFonts.import(application, uri)
        if (name == null) {
            Toast.makeText(application, R.string.settings_font_import_failed, Toast.LENGTH_LONG).show()
        } else {
            customFonts = CustomFonts.list(application)
            if (importTargetIsPreview) settings.setPreviewFontFamily(CustomFonts.familyName(name))
            else settings.setEditorFontFamily(CustomFonts.familyName(name))
        }
    }
    fun deleteCustomFont(fileName: String) {
        CustomFonts.delete(application, fileName)
        customFonts = CustomFonts.list(application)
        if (settings.editorFontFamily.value == CustomFonts.familyName(fileName)) settings.setEditorFontFamily("monospace")
        if (settings.previewFontFamily.value == CustomFonts.familyName(fileName)) settings.setPreviewFontFamily("")
    }
    @Composable
    fun fontLabel(family: String): String = when {
        family.isEmpty() -> stringResource(R.string.settings_preview_font_default)
        family.startsWith(CustomFonts.PREFIX) -> CustomFonts.label(family.removePrefix(CustomFonts.PREFIX))
        else -> EDITOR_FONTS.find { it.familyName == family }?.let { stringResource(it.labelRes) } ?: family
    }
    var showThemeMenu by remember { mutableStateOf(false) }
    var showLanguageMenu by remember { mutableStateOf(false) }
    var showGlobalPluginsMenu by remember { mutableStateOf(false) }

    // Insets du bas gérés par le contenu défilant (padding de fin, voir `windowInsetsPadding`).
    // Sous-page "Éditeur et aperçu" ; "retour" revient d'abord à la page principale.
    var editorPage by rememberSaveable { mutableStateOf(false) }
    val mainScroll = rememberScrollState()
    val editorScroll = rememberScrollState()
    BackHandler(enabled = editorPage) { editorPage = false }

    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Horizontal),
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(if (editorPage) R.string.settings_editor_page else R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = { if (editorPage) editorPage = false else onBack() }) {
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
                .verticalScroll(if (editorPage) editorScroll else mainScroll)
                .padding(vertical = 8.dp)
                // Fin du contenu défilant : hauteur du clavier s'il est ouvert (il englobe la barre
                // de navigation), sinon celle de la barre de navigation - jamais les deux.
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
        ) {
            if (!editorPage) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { editorPage = true }.padding(16.dp),
            ) {
                Text(stringResource(R.string.settings_editor_page), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            }
            HorizontalDivider()
            Text(
                stringResource(R.string.settings_startup_header),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val startupMode by settings.startupMode
            listOf(
                "last_note" to R.string.settings_startup_note,
                "last_repo" to R.string.settings_startup_repo,
                "home" to R.string.settings_startup_home,
            ).forEach { (mode, label) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { settings.setStartupMode(mode) }.padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    RadioButton(selected = startupMode == mode, onClick = null)
                    Text(stringResource(label), modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp))
                }
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            ImageSettings(settings)
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

            // --- Thème : mode (système/clair/sombre), couleur dynamique, palette de
            // l'éditeur + modification des couleurs — tout ce qui touche à
            // l'apparence regroupé en un seul endroit (demande explicite : la palette
            // et "modifier les couleurs" faisaient auparavant partie de la section
            // Éditeur, déplacées ici).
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

            UiScaleSetting(settings.uiScale.value) { settings.setUiScale(it) }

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
                                settings.choosePalette("material")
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
                                    settings.choosePalette(schemeKey)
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

            }
            if (editorPage) {
            // --- Éditeur : police, taille, marges, interligne, sauvegarde
            // automatique — tout ce qui touche à la frappe/l'affichage du texte,
            // plus rien sur la couleur (déplacée ci-dessus). Taille/marges/
            // interligne acceptent maintenant une saisie directe de la valeur
            // (`IntStepperRow`/`FloatStepperRow`), pas seulement +/- (demande
            // explicite : "il faut pouvoir entrer une valeur").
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
                            fontLabel(editorFontFamily),
                        )
                    }
                    DropdownMenu(expanded = showFontMenu, onDismissRequest = { showFontMenu = false }) {
                        FontMenuItems(
                            selected = editorFontFamily,
                            includeDefault = false,
                            customFonts = customFonts,
                            onSelect = { settings.setEditorFontFamily(it); showFontMenu = false },
                            onImport = { showFontMenu = false; importTargetIsPreview = false; importFontLauncher.launch(arrayOf("*/*")) },
                            onDelete = { deleteCustomFont(it) },
                        )
                    }
                }
            }
            IntStepperRow(
                label = stringResource(R.string.settings_font_size),
                value = editorFontSizeSp,
                min = MIN_FONT_SIZE_SP,
                max = MAX_FONT_SIZE_SP,
                onChange = { settings.setEditorFontSizeSp(it) },
            )
            IntStepperRow(
                label = stringResource(R.string.settings_margin_horizontal),
                value = editorMarginHorizontalDp,
                min = MIN_MARGIN_DP,
                max = MAX_MARGIN_DP,
                step = MARGIN_STEP_DP,
                onChange = { settings.setEditorMarginHorizontalDp(it) },
            )
            IntStepperRow(
                label = stringResource(R.string.settings_margin_vertical),
                value = editorMarginVerticalDp,
                min = MIN_MARGIN_DP,
                max = MAX_MARGIN_DP,
                step = MARGIN_STEP_DP,
                onChange = { settings.setEditorMarginVerticalDp(it) },
            )
            FloatStepperRow(
                label = stringResource(R.string.settings_line_spacing),
                value = editorLineSpacing,
                min = MIN_LINE_SPACING,
                max = MAX_LINE_SPACING,
                step = LINE_SPACING_STEP,
                onChange = { settings.setEditorLineSpacing(it) },
            )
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Column {
                    Text(stringResource(R.string.settings_keep_screen_on), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.settings_keep_screen_on_desc),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(checked = keepScreenOnEnabled, onCheckedChange = { settings.setKeepScreenOnEnabled(it) })
            }
            val tabsEnabled by settings.tabsEnabled
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Text(stringResource(R.string.settings_tabs_enabled), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = tabsEnabled, onCheckedChange = { settings.setTabsEnabled(it) })
            }
            val ageTint by settings.ageTint
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Text(stringResource(R.string.settings_age_tint), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = ageTint, onCheckedChange = { settings.setAgeTint(it) })
            }
            if (ageTint) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    val labels = listOf(R.string.settings_age_day1, R.string.settings_age_day2, R.string.settings_age_day3)
                    val values = listOf(settings.ageDay1.value, settings.ageDay2.value, settings.ageDay3.value)
                    for (i in 0..2) {
                        var text by remember(values[i]) { mutableStateOf(values[i].toString()) }
                        OutlinedTextField(
                            value = text,
                            onValueChange = { t ->
                                val digits = t.filter { c -> c.isDigit() }.take(4)
                                text = digits
                                digits.toIntOrNull()?.let { settings.setAgeDay(i + 1, it) }
                            },
                            label = { Text(stringResource(labels[i])) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            val editorToolbar by settings.editorToolbar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Text(stringResource(R.string.settings_editor_toolbar), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = editorToolbar, onCheckedChange = { settings.setEditorToolbar(it) })
            }
            val distractionMargin by settings.distractionMarginFactor
            IntStepperRow(
                label = stringResource(R.string.settings_distraction_margin),
                value = distractionMargin, min = 1, max = 5,
                onChange = { settings.setDistractionMarginFactor(it) },
            )

            // --- Aperçu : rendu de la prévisualisation, indépendant de l'éditeur.
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text(
                stringResource(R.string.settings_preview_header),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val previewLinkTitles by settings.previewLinkTitles
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Text(stringResource(R.string.settings_preview_link_titles), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(checked = previewLinkTitles, onCheckedChange = { settings.setPreviewLinkTitles(it) })
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Text(stringResource(R.string.settings_font), style = MaterialTheme.typography.bodyLarge)
                Box {
                    TextButton(onClick = { showPreviewFontMenu = true }) {
                        Text(
                            fontLabel(previewFontFamily),
                        )
                    }
                    DropdownMenu(expanded = showPreviewFontMenu, onDismissRequest = { showPreviewFontMenu = false }) {
                        FontMenuItems(
                            selected = previewFontFamily,
                            includeDefault = true,
                            customFonts = customFonts,
                            onSelect = { settings.setPreviewFontFamily(it); showPreviewFontMenu = false },
                            onImport = { showPreviewFontMenu = false; importTargetIsPreview = true; importFontLauncher.launch(arrayOf("*/*")) },
                            onDelete = { deleteCustomFont(it) },
                        )
                    }
                }
            }
            IntStepperRow(
                label = stringResource(R.string.settings_font_size),
                value = previewFontSizeSp,
                min = MIN_FONT_SIZE_SP,
                max = MAX_FONT_SIZE_SP,
                onChange = { settings.setPreviewFontSizeSp(it) },
            )
            FloatStepperRow(
                label = stringResource(R.string.settings_preview_heading_scale),
                value = previewHeadingScale,
                min = MIN_HEADING_SCALE,
                max = MAX_HEADING_SCALE,
                step = LINE_SPACING_STEP,
                onChange = { settings.setPreviewHeadingScale(it) },
            )
            FloatStepperRow(
                label = stringResource(R.string.settings_line_spacing),
                value = previewLineSpacing,
                min = MIN_LINE_SPACING,
                max = MAX_LINE_SPACING,
                step = LINE_SPACING_STEP,
                onChange = { settings.setPreviewLineSpacing(it) },
            )
            IntStepperRow(
                label = stringResource(R.string.settings_margin_horizontal),
                value = previewMarginHorizontalDp,
                min = MIN_MARGIN_DP,
                max = MAX_MARGIN_DP,
                step = MARGIN_STEP_DP,
                onChange = { settings.setPreviewMarginHorizontalDp(it) },
            )
            IntStepperRow(
                label = stringResource(R.string.settings_preview_text_indent),
                value = previewTextIndentDp,
                min = MIN_MARGIN_DP,
                max = MAX_MARGIN_DP,
                step = MARGIN_STEP_DP,
                onChange = { settings.setPreviewTextIndentDp(it) },
            )
            IntStepperRow(
                label = stringResource(R.string.settings_preview_heading_spacing),
                value = previewHeadingSpacingDp,
                min = 0,
                max = 64,
                step = 2,
                onChange = { settings.setPreviewHeadingSpacingDp(it) },
            )

            }
            if (!editorPage) {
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
                // La première extension de la liste est celle des nouvelles notes : choisir la déplace en tête.
                var showExtensionMenu by remember { mutableStateOf(false) }
                val extensions = remember(noteExtensions) { settings.noteExtensionsList().map { it.removePrefix(".") } }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.settings_default_extension), modifier = Modifier.weight(1f))
                    Box {
                        TextButton(onClick = { showExtensionMenu = true }) { Text("." + extensions.first()) }
                        DropdownMenu(expanded = showExtensionMenu, onDismissRequest = { showExtensionMenu = false }) {
                            (extensions + listOf("txt", "md", "t2t")).distinct().forEach { extension ->
                                DropdownMenuItem(
                                    text = { Text(".$extension") },
                                    onClick = {
                                        showExtensionMenu = false
                                        settings.setNoteExtensions((listOf(extension) + (extensions - extension)).joinToString(", "))
                                    },
                                )
                            }
                        }
                    }
                }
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

            Text(
                stringResource(R.string.settings_markup_header),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
            )
            val markup by settings.markupPreference
            listOf("txt2tags", "markdown", "custom").forEach { option ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { settings.setMarkupPreference(option) }.padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    RadioButton(selected = markup == option, onClick = null)
                    Text(
                        when (option) {
                            "markdown" -> "Markdown"
                            "custom" -> stringResource(R.string.settings_markup_custom)
                            else -> option
                        },
                        modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                    )
                }
            }
            if (markup == "custom") {
                val encoded by settings.customSyntax
                val custom = com.zettelium.app.parser.CustomSyntaxConfig.decode(encoded)
                fun save(c: com.zettelium.app.parser.CustomSyntaxConfig) = settings.setCustomSyntax(c.encode())
                Text(
                    stringResource(R.string.custom_hint),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                @Composable
                fun field(label: Int, value: String, onChange: (String) -> Unit) = OutlinedTextField(
                    value = value, onValueChange = onChange, singleLine = true, label = { Text(stringResource(label)) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                )
                field(R.string.custom_bold, custom.bold) { save(custom.copy(bold = it.trim())) }
                field(R.string.custom_italic, custom.italic) { save(custom.copy(italic = it.trim())) }
                field(R.string.custom_underline, custom.underline) { save(custom.copy(underline = it.trim())) }
                field(R.string.custom_strike, custom.strike) { save(custom.copy(strike = it.trim())) }
                field(R.string.custom_mono, custom.mono) { save(custom.copy(mono = it.trim())) }
                field(R.string.custom_heading_marker, custom.headingMarker) { save(custom.copy(headingMarker = it.trim())) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Switch(checked = custom.headingPrefix, onCheckedChange = { save(custom.copy(headingPrefix = it)) })
                    Text(stringResource(R.string.custom_heading_prefix), modifier = Modifier.padding(start = 12.dp))
                }
                field(R.string.custom_comment, custom.comment) { save(custom.copy(comment = it.trim())) }
                custom.validate()?.let { key ->
                    val msg = when (key) {
                        "custom.errSpace" -> R.string.custom_err_space
                        "custom.errDuplicate" -> R.string.custom_err_duplicate
                        else -> R.string.custom_err_heading
                    }
                    Text(
                        stringResource(msg),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text(
                stringResource(R.string.settings_search_header),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_search_accent_sensitive), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.settings_search_accent_sensitive_desc),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Switch(
                    checked = searchAccentSensitive,
                    onCheckedChange = { settings.setSearchAccentSensitive(it) },
                )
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
                if (idPattern != ZettelkastenLinks.DEFAULT_ID_REGEX.pattern) {
                    TextButton(onClick = { settings.setIdPattern(ZettelkastenLinks.DEFAULT_ID_REGEX.pattern) }) {
                        Text(stringResource(R.string.settings_id_default, ZettelkastenLinks.DEFAULT_ID_REGEX.pattern))
                    }
                }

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
                if (idGenerationFormat != ZettelkastenLinks.DEFAULT_ID_FORMAT) {
                    TextButton(onClick = { settings.setIdGenerationFormat(ZettelkastenLinks.DEFAULT_ID_FORMAT) }) {
                        Text(stringResource(R.string.settings_id_default, ZettelkastenLinks.DEFAULT_ID_FORMAT))
                    }
                }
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

            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text(
                stringResource(R.string.settings_plugins_header),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.settings_plugins_global_repo_label), style = MaterialTheme.typography.bodyLarge)
                    Text(
                        stringResource(R.string.settings_plugins_global_repo_help),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                val noneLabel = stringResource(R.string.settings_plugins_global_repo_none)
                Box {
                    TextButton(onClick = { showGlobalPluginsMenu = true }) {
                        Text(repositories.find { it.id == globalPluginsRepositoryId }?.displayName ?: noneLabel)
                    }
                    DropdownMenu(expanded = showGlobalPluginsMenu, onDismissRequest = { showGlobalPluginsMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(noneLabel) },
                            leadingIcon = { if (globalPluginsRepositoryId == null) Icon(Icons.Filled.Check, contentDescription = null) },
                            onClick = {
                                settings.setGlobalPluginsRepositoryId(null)
                                showGlobalPluginsMenu = false
                            },
                        )
                        repositories.forEach { repo ->
                            DropdownMenuItem(
                                text = { Text(repo.displayName) },
                                leadingIcon = { if (globalPluginsRepositoryId == repo.id) Icon(Icons.Filled.Check, contentDescription = null) },
                                onClick = {
                                    settings.setGlobalPluginsRepositoryId(repo.id)
                                    showGlobalPluginsMenu = false
                                },
                            )
                        }
                    }
                }
            }
            PluginsManagerButton(application, repositories, globalPluginsRepositoryId)
            }
        }
    }
}

/**
 * Ligne réglage numérique entier avec +/- ET saisie directe de la valeur
 * (demande explicite : "il faut pouvoir entrer une valeur" — jusqu'ici,
 * seuls les boutons +/- existaient, une valeur éloignée de l'actuelle (ex.
 * passer de 16sp à 28sp) demandait de nombreux taps). Le champ se
 * resynchronise sur `value` (via `remember(value)`) à chaque changement
 * externe (bouton +/-, ou validation du champ lui-même) ; la saisie n'est
 * appliquée qu'à la validation (touche Entrée/Terminé ou perte du focus),
 * pas à chaque frappe — une valeur incomplète en cours de frappe (ex. "1"
 * avant de taper "16") ne doit pas être appliquée/clampée prématurément.
 */
@Composable
private fun IntStepperRow(label: String, value: Int, min: Int, max: Int, step: Int = 1, unit: String = "", onChange: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    fun commit() {
        val parsed = text.toIntOrNull()
        val clamped = (parsed ?: value).coerceIn(min, max)
        if (parsed != null) onChange(clamped)
        text = clamped.toString()
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(enabled = value > min, onClick = { onChange((value - step).coerceAtLeast(min)) }) {
                Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.action_decrease))
            }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { commit() }),
                modifier = Modifier.width(72.dp).onFocusChanged { if (!it.isFocused) commit() },
            )
            if (unit.isNotEmpty()) Text(unit, modifier = Modifier.padding(start = 4.dp))
            IconButton(enabled = value < max, onClick = { onChange((value + step).coerceAtMost(max)) }) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_increase))
            }
        }
    }
}

/** Même principe que [IntStepperRow] mais pour un réglage décimal (interligne, un chiffre après la virgule). */
@Composable
private fun FloatStepperRow(label: String, value: Float, min: Float, max: Float, step: Float, onChange: (Float) -> Unit) {
    var text by remember(value) { mutableStateOf(String.format(Locale.getDefault(), "%.1f", value)) }
    fun commit() {
        val parsed = text.replace(',', '.').toFloatOrNull()
        val clamped = (parsed ?: value).coerceIn(min, max)
        if (parsed != null) onChange(clamped)
        text = String.format(Locale.getDefault(), "%.1f", clamped)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                enabled = value > min,
                onClick = { onChange(((value - step).coerceAtLeast(min) * 10).roundToInt() / 10f) },
            ) { Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.action_decrease)) }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { commit() }),
                modifier = Modifier.width(72.dp).onFocusChanged { if (!it.isFocused) commit() },
            )
            IconButton(
                enabled = value < max,
                onClick = { onChange(((value + step).coerceAtMost(max) * 10).roundToInt() / 10f) },
            ) { Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.action_increase)) }
        }
    }
}

/** Entrées du menu de police : [Par défaut], polices génériques, polices importées (avec suppression), import. */
@Composable
private fun FontMenuItems(
    selected: String,
    includeDefault: Boolean,
    customFonts: List<String>,
    onSelect: (String) -> Unit,
    onImport: () -> Unit,
    onDelete: (String) -> Unit,
) {
    @Composable
    fun entry(label: String, family: String, trailing: (@Composable () -> Unit)? = null) {
        DropdownMenuItem(
            text = { Text(label) },
            leadingIcon = { if (family == selected) Icon(Icons.Filled.Check, contentDescription = null) },
            trailingIcon = trailing,
            onClick = { onSelect(family) },
        )
    }
    if (includeDefault) entry(stringResource(R.string.settings_preview_font_default), "")
    EDITOR_FONTS.forEach { entry(stringResource(it.labelRes), it.familyName) }
    customFonts.forEach { fileName ->
        entry(CustomFonts.label(fileName), CustomFonts.familyName(fileName)) {
            IconButton(onClick = { onDelete(fileName) }) {
                Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.settings_font_delete_desc))
            }
        }
    }
    HorizontalDivider()
    DropdownMenuItem(
        text = { Text(stringResource(R.string.settings_font_import)) },
        leadingIcon = { Icon(Icons.Filled.Add, contentDescription = null) },
        onClick = onImport,
    )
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

private const val DEFAULT_ID_PATTERN_HINT = "id\\d{8}x\\d{6}|\\d{14}"
private const val MIN_FONT_SIZE_SP = 10
private const val MAX_FONT_SIZE_SP = 32
private const val MIN_MARGIN_DP = 0
private const val MAX_MARGIN_DP = 200
private const val MARGIN_STEP_DP = 4
private const val MIN_LINE_SPACING = 0.8f
private const val MAX_LINE_SPACING = 3.0f
private const val LINE_SPACING_STEP = 0.1f
private const val MIN_HEADING_SCALE = 0.5f
private const val MAX_HEADING_SCALE = 3.0f

/** Gestion des greffons d'un dépôt : partagés, sinon dernier dépôt ouvert, sinon le premier. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PluginsManagerButton(
    application: Application,
    repositories: List<com.zettelium.app.data.Repository>,
    globalPluginsRepositoryId: Long?,
) {
    val settings = AppSettings.getInstance(application)
    val repository = repositories.find { it.id == globalPluginsRepositoryId }
        ?: settings.lastOpenedNote()?.let { last -> repositories.find { it.id == last.repositoryId } }
        ?: repositories.firstOrNull()
        ?: return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var plugins by remember { mutableStateOf<List<com.zettelium.app.plugin.PluginEntry>?>(null) }
    fun reload() {
        scope.launch {
            plugins = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.zettelium.app.plugin.PluginFiles.list(application, repository)
            }
        }
    }
    TextButton(onClick = { reload() }, modifier = Modifier.padding(horizontal = 4.dp)) {
        Text(stringResource(R.string.editor_plugins_manage))
    }
    val pluginSettingsHolder = rememberPluginSettings(application, repository.treeUri)
    plugins?.let { list ->
        androidx.compose.material3.ModalBottomSheet(onDismissRequest = { plugins = null }) {
            PluginRunSheet(
                settingsHolder = pluginSettingsHolder,
                plugins = list,
                disabled = settings.disabledPlugins.value,
                onToggleDisabled = { plugin, off -> settings.setPluginDisabled(plugin.fileName, off) },
                order = settings.pluginOrder.value,
                onReorder = { settings.setPluginOrder(it) },
                colors = settings.pluginColors.value,
                onColorChange = { plugin, hex -> settings.setPluginColor(plugin.fileName, hex) },
                onSelect = {},
                onInstall = { plugin, done ->
                    scope.launch {
                        val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            com.zettelium.app.plugin.PluginFiles.install(application, repository, plugin.fileName, plugin.source)
                        }
                        if (ok) reload()
                        done(ok)
                    }
                },
                onRemove = { plugin ->
                    scope.launch {
                        val ok = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            com.zettelium.app.plugin.PluginFiles.delete(application, plugin)
                        }
                        if (ok) {
                            com.zettelium.app.plugin.PluginFiles.forget(application, plugin.fileName)
                            pluginSettingsHolder.settings.without(plugin.fileName).takeIf { it != pluginSettingsHolder.settings }?.let { pluginSettingsHolder.save(it) }
                        }
                        reload()
                    }
                },
                manageOnly = true,
                subtitle = stringResource(R.string.plugins_repository, repository.displayName),
            )
        }
    }
}
