package com.zettelium.app.data.storage

import android.content.Context
import android.net.Uri
import android.util.Log
import android.provider.DocumentsContract
import com.zettelium.app.data.AppDatabase
import com.zettelium.app.data.Repository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "DurableConfigSync"
private const val INI_FILE_NAME = "zettelium.ini"
private const val STATE_FILE_NAME = "zettelium_state.json"

/**
 * Miroir durable des réglages (`AppSettings`, format `.ini` — voir [IniConfigStore]) et
 * de l'état (positions de curseur, liste des dépôts connus, format JSON) dans le dépôt
 * "primaire" (le premier dépôt ajouté, [com.zettelium.app.data.RepositoryDao.getFirst])
 * — survit à une désinstallation puisque c'est un fichier dans un dossier SAF choisi
 * par l'utilisateur, contrairement à `SharedPreferences`/Room qui sont effacés avec
 * l'appli (vécu directement round 10, test du build release). Retour utilisateur
 * explicite, round 11 : "il faudrait que cela soit dans un .ini comme writhdeck, cela
 * éviterait de tout perdre en cas de désinstallation".
 *
 * **Limite non contournable** : les permissions SAF elles-mêmes sont TOUJOURS révoquées
 * à la désinstallation (contrainte de la plateforme Android, aucune appli ne peut y
 * échapper) — restaurer depuis ce fichier redonne les réglages et la liste des dépôts à
 * re-proposer, mais chaque dossier doit être ré-autorisé une fois via le sélecteur
 * système (voir `RepositoryPickerScreen`, dialogue "Dépôts précédemment connus").
 */
object DurableConfigSync {
    // Scope dédié, vit aussi longtemps que le process (comme les singletons AppSettings/
    // AppDatabase) — écriture best-effort en arrière-plan, jamais bloquante pour l'UI qui
    // déclenche l'export (changement de réglage, sauvegarde de curseur, ajout de dépôt).
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Débounce (500 ms) + un seul job en vol par fichier : `scheduleSettingsExport` est
    // appelé à chaque frappe dans un champ de Réglages texte (motif d'ID, format de
    // génération...), pas seulement au changement d'un interrupteur — sans ce debounce,
    // plusieurs coroutines d'écriture pouvaient être lancées en même temps pour le MÊME
    // fichier. `writeRootFile` faisait alors un `findFile` (fichier pas encore créé par
    // l'écriture précédente, encore en vol) suivi d'un `createFile` dans CHAQUE coroutine
    // concurrente : la plupart des `DocumentsProvider` refusent d'écraser un fichier
    // existant du même nom lors d'un `createFile` et suffixent silencieusement
    // `" (1)"`, `" (2)"`, ... — bug réel constaté (une dizaine de `zettelium (N).ini` créés
    // dans la même minute). Le [writeMutex] ci-dessous protège en plus le chemin
    // find-or-create lui-même : la fenêtre de course existerait encore entre deux exports
    // de fichiers DIFFÉRENTS (settings + state) déclenchés au même instant, sans lien avec
    // le debounce (qui n'agit que par fichier).
    private var settingsExportJob: Job? = null
    private var stateExportJob: Job? = null
    private val writeMutex = Mutex()

    fun scheduleSettingsExport(context: Context) {
        settingsExportJob?.cancel()
        settingsExportJob = scope.launch {
            delay(500)
            runCatching { exportSettings(context) }
        }
    }

    fun scheduleStateExport(context: Context) {
        stateExportJob?.cancel()
        stateExportJob = scope.launch {
            delay(500)
            runCatching { exportState(context) }
        }
    }

    private suspend fun primaryRepository(context: Context): Repository? =
        AppDatabase.getInstance(context).repositoryDao().getFirst()

    private suspend fun exportSettings(context: Context) {
        val repository = primaryRepository(context) ?: return
        val settings = AppSettings.getInstance(context)
        val values = linkedMapOf(
            "theme_mode" to settings.themeMode.value.name,
            "dynamic_color" to IniConfigStore.yesNo(settings.dynamicColorEnabled.value),
            "autosave_enabled" to IniConfigStore.yesNo(settings.autosaveEnabled.value),
            "keep_screen_on_enabled" to IniConfigStore.yesNo(settings.keepScreenOnEnabled.value),
            "note_sort_order" to settings.noteSortOrder.value.name,
            "startup_mode" to settings.startupMode.value,
            "tabs_enabled" to IniConfigStore.yesNo(settings.tabsEnabled.value),
            "editor_toolbar" to IniConfigStore.yesNo(settings.editorToolbar.value),
            "distraction_margin_factor" to settings.distractionMarginFactor.value.toString(),
            "toc_pinned" to IniConfigStore.yesNo(settings.tocPinned.value),
            "markup_preference" to settings.markupPreference.value,
            "custom_syntax" to settings.customSyntax.value,
            "list_images" to IniConfigStore.yesNo(settings.listImages.value),
            "editor_image_preview" to IniConfigStore.yesNo(settings.editorImagePreview.value),
            "image_location" to settings.imageLocation.value,
            "image_naming" to settings.imageNaming.value,
            "image_max_kb" to settings.imageMaxKb.value.toString(),
            "age_tint" to IniConfigStore.yesNo(settings.ageTint.value),
            "age_day1" to settings.ageDay1.value.toString(),
            "age_day2" to settings.ageDay2.value.toString(),
            "age_day3" to settings.ageDay3.value.toString(),
            "note_sort_favorites_first" to IniConfigStore.yesNo(settings.noteSortFavoritesFirst.value),
            "id_pattern" to settings.idPattern.value,
            "id_generation_format" to settings.idGenerationFormat.value,
            "editor_font_family" to settings.editorFontFamily.value,
            "editor_font_size_sp" to settings.editorFontSizeSp.value.toString(),
            "editor_spellcheck_enabled" to IniConfigStore.yesNo(settings.spellCheckEnabled.value),
            "editor_preview_mode_enabled" to IniConfigStore.yesNo(settings.previewModeEnabled.value),
            "editor_margin_horizontal_dp" to settings.editorMarginHorizontalDp.value.toString(),
            "editor_margin_vertical_dp" to settings.editorMarginVerticalDp.value.toString(),
            "editor_line_spacing" to settings.editorLineSpacing.value.toString(),
            "preview_font_family" to settings.previewFontFamily.value,
            "preview_font_size_sp" to settings.previewFontSizeSp.value.toString(),
            "preview_heading_scale" to settings.previewHeadingScale.value.toString(),
            "preview_line_spacing" to settings.previewLineSpacing.value.toString(),
            "preview_margin_horizontal_dp" to settings.previewMarginHorizontalDp.value.toString(),
            "preview_text_indent_dp" to settings.previewTextIndentDp.value.toString(),
            "preview_heading_spacing_dp" to settings.previewHeadingSpacingDp.value.toString(),
            "preview_link_titles" to IniConfigStore.yesNo(settings.previewLinkTitles.value),
            "editor_color_scheme" to settings.editorColorScheme.value,
            "note_extensions" to settings.noteExtensions.value,
            "note_extensions_filter_disabled" to IniConfigStore.yesNo(settings.noteExtensionsFilterDisabled.value),
            "search_accent_sensitive" to IniConfigStore.yesNo(settings.searchAccentSensitive.value),
        )
        writeRootFile(context, Uri.parse(repository.treeUri), INI_FILE_NAME, IniConfigStore.write(values))
    }

    private suspend fun exportState(context: Context) {
        val repository = primaryRepository(context) ?: return
        val cursors = NoteCursorStore.getInstance(context).snapshot()
        val favorites = NoteFavoritesStore.getInstance(context).snapshot()
        val repositories = AppDatabase.getInstance(context).repositoryDao().getAllOnce()

        val cursorsJson = JSONObject()
        cursors.forEach { (uri, offset) -> cursorsJson.put(uri, offset) }

        val favoritesJson = JSONArray()
        favorites.forEach { uri -> favoritesJson.put(uri) }

        val reposJson = JSONArray()
        repositories.forEach { repo -> reposJson.put(JSONObject().put("name", repo.displayName)) }

        val json = JSONObject()
        json.put("cursors", cursorsJson)
        json.put("favorites", favoritesJson)
        json.put("repositories", reposJson)
        writeRootFile(context, Uri.parse(repository.treeUri), STATE_FILE_NAME, json.toString(2))
    }

    /**
     * Cherche `zettelium.ini`/`zettelium_state.json` à la racine de [treeUri] (dossier
     * qu'on vient d'accorder via le sélecteur SAF) — appelé depuis
     * `RepositoryPickerViewModel.addRepository` juste après l'octroi de la permission.
     * `null` si aucun des deux fichiers n'est présent (dossier neuf, pas un ancien
     * dépôt primaire). Ne recrée jamais de `Repository` pour les noms retrouvés — un
     * `treeUri` restauré sans permission SAF valide serait inutilisable ; l'utilisateur
     * les re-ajoute normalement via "+", nom en main.
     */
    suspend fun importIfAvailable(context: Context, treeUri: Uri): RestoreResult? {
        val iniText = readRootFile(context, treeUri, INI_FILE_NAME)
        val stateText = readRootFile(context, treeUri, STATE_FILE_NAME)
        if (iniText == null && stateText == null) return null

        if (iniText != null) applySettings(context, IniConfigStore.parse(iniText))

        var restoredCursors = 0
        var restoredFavorites = 0
        var repositoryNames: List<String> = emptyList()
        if (stateText != null) {
            runCatching {
                val json = JSONObject(stateText)
                val cursorsJson = json.optJSONObject("cursors")
                if (cursorsJson != null) {
                    val cursors = cursorsJson.keys().asSequence().associateWith { cursorsJson.getInt(it) }
                    NoteCursorStore.getInstance(context).mergeRestored(cursors)
                    restoredCursors = cursors.size
                }
                val favoritesJson = json.optJSONArray("favorites")
                if (favoritesJson != null) {
                    val favorites = (0 until favoritesJson.length()).map { favoritesJson.getString(it) }.toSet()
                    NoteFavoritesStore.getInstance(context).mergeRestored(favorites)
                    restoredFavorites = favorites.size
                    // Best-effort : ne résoudra que les favoris dont la note appartient à un
                    // dépôt déjà réindexé à cet instant (typiquement seulement CE dépôt, qui
                    // vient d'être ajouté/indexé juste avant cet appel — voir
                    // `RepositoryPickerViewModel.addRepository`) — les favoris d'un autre dépôt
                    // pas encore re-ajouté obtiendront leur raccourci à la prochaine mutation de
                    // favori une fois ce dépôt réindexé.
                    NoteShortcuts.refreshFavoriteShortcuts(context)
                }
                val reposJson = json.optJSONArray("repositories")
                if (reposJson != null) {
                    repositoryNames = (0 until reposJson.length()).map { reposJson.getJSONObject(it).getString("name") }
                }
            }
        }
        return RestoreResult(restoredCursors, restoredFavorites, repositoryNames)
    }

    data class RestoreResult(val restoredCursorCount: Int, val restoredFavoriteCount: Int, val knownRepositoryNames: List<String>)

    private fun applySettings(context: Context, values: Map<String, String>) {
        val settings = AppSettings.getInstance(context)
        values["theme_mode"]?.let { name -> ThemeMode.entries.find { it.name == name }?.let(settings::setThemeMode) }
        IniConfigStore.bool(values["dynamic_color"])?.let(settings::setDynamicColorEnabled)
        IniConfigStore.bool(values["autosave_enabled"])?.let(settings::setAutosaveEnabled)
        IniConfigStore.bool(values["keep_screen_on_enabled"])?.let(settings::setKeepScreenOnEnabled)
        IniConfigStore.bool(values["note_sort_favorites_first"])?.let(settings::setNoteSortFavoritesFirst)
        values["startup_mode"]?.let(settings::setStartupMode)
        IniConfigStore.bool(values["tabs_enabled"])?.let(settings::setTabsEnabled)
        IniConfigStore.bool(values["editor_toolbar"])?.let(settings::setEditorToolbar)
        values["distraction_margin_factor"]?.toIntOrNull()?.let(settings::setDistractionMarginFactor)
        IniConfigStore.bool(values["toc_pinned"])?.let(settings::setTocPinned)
        values["custom_syntax"]?.let(settings::setCustomSyntax)
        values["markup_preference"]?.let(settings::setMarkupPreference)
        IniConfigStore.bool(values["list_images"])?.let(settings::setListImages)
        IniConfigStore.bool(values["editor_image_preview"])?.let(settings::setEditorImagePreview)
        values["image_location"]?.let(settings::setImageLocation)
        values["image_naming"]?.let(settings::setImageNaming)
        values["image_max_kb"]?.toIntOrNull()?.let(settings::setImageMaxKb)
        IniConfigStore.bool(values["age_tint"])?.let(settings::setAgeTint)
        for (i in 1..3) values["age_day$i"]?.toIntOrNull()?.let { settings.setAgeDay(i, it) }
        values["note_sort_order"]?.let { name -> NoteSortOrder.entries.find { it.name == name }?.let(settings::setNoteSortOrder) }
        values["id_pattern"]?.let(settings::setIdPattern)
        values["id_generation_format"]?.let(settings::setIdGenerationFormat)
        values["editor_font_family"]?.let(settings::setEditorFontFamily)
        values["editor_font_size_sp"]?.toIntOrNull()?.let(settings::setEditorFontSizeSp)
        IniConfigStore.bool(values["editor_spellcheck_enabled"])?.let(settings::setSpellCheckEnabled)
        IniConfigStore.bool(values["editor_preview_mode_enabled"])?.let(settings::setPreviewModeEnabled)
        values["editor_margin_horizontal_dp"]?.toIntOrNull()?.let(settings::setEditorMarginHorizontalDp)
        values["editor_margin_vertical_dp"]?.toIntOrNull()?.let(settings::setEditorMarginVerticalDp)
        values["editor_line_spacing"]?.toFloatOrNull()?.let(settings::setEditorLineSpacing)
        values["preview_font_family"]?.let(settings::setPreviewFontFamily)
        values["preview_font_size_sp"]?.toIntOrNull()?.let(settings::setPreviewFontSizeSp)
        values["preview_heading_scale"]?.toFloatOrNull()?.let(settings::setPreviewHeadingScale)
        values["preview_line_spacing"]?.toFloatOrNull()?.let(settings::setPreviewLineSpacing)
        values["preview_margin_horizontal_dp"]?.toIntOrNull()?.let(settings::setPreviewMarginHorizontalDp)
        values["preview_text_indent_dp"]?.toIntOrNull()?.let(settings::setPreviewTextIndentDp)
        values["preview_heading_spacing_dp"]?.toIntOrNull()?.let(settings::setPreviewHeadingSpacingDp)
        IniConfigStore.bool(values["preview_link_titles"])?.let(settings::setPreviewLinkTitles)
        values["editor_color_scheme"]?.let(settings::setEditorColorScheme)
        values["note_extensions"]?.let(settings::setNoteExtensions)
        IniConfigStore.bool(values["note_extensions_filter_disabled"])?.let(settings::setNoteExtensionsFilterDisabled)
        IniConfigStore.bool(values["search_accent_sensitive"])?.let(settings::setSearchAccentSensitive)
    }

    // `suspend` + [writeMutex] : sérialise le "trouve-ou-crée" avec toute autre écriture
    // durable en vol (settings ET state), pas seulement les appels au même fichier — voir
    // le commentaire sur [writeMutex] plus haut pour l'historique du bug que ça corrige.
    private suspend fun writeRootFile(context: Context, treeUri: Uri, fileName: String, content: String) = writeMutex.withLock {
        runCatching {
            val root = SafRepositoryAccess.rootDocumentUri(treeUri)
            val target = SafRepositoryAccess.findChild(context, root, fileName)?.first
                ?: DocumentsContract.createDocument(context.contentResolver, root, "application/octet-stream", fileName)
                ?: return@withLock
            context.contentResolver.openOutputStream(target, "wt")?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
        }.onFailure { Log.w(TAG, "Échec de l'export durable ($fileName)", it) }
    }

    private fun readRootFile(context: Context, treeUri: Uri, fileName: String): String? {
        return runCatching {
            val file = SafRepositoryAccess.findChild(context, SafRepositoryAccess.rootDocumentUri(treeUri), fileName)?.first
                ?: return null
            context.contentResolver.openInputStream(file)?.use { it.bufferedReader(Charsets.UTF_8).readText() }
        }.getOrNull()
    }
}
