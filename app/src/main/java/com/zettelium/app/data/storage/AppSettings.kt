package com.zettelium.app.data.storage

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.mutableStateOf
import androidx.core.os.LocaleListCompat
import com.zettelium.app.data.AppDatabase
import com.zettelium.app.parser.ZettelkastenLinks
import com.zettelium.app.ui.EditorColorScheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Ordre d'affichage des notes dans `BrowserScreen`. */
enum class NoteSortOrder { NAME, LAST_MODIFIED }

/**
 * Langue de l'interface (PLAN.md phase 6ter) — [tag] est le code de langue
 * BCP 47 passé à [AppCompatDelegate.setApplicationLocales], `null` pour
 * "Système" (suit la langue de l'appareil). D'autres langues s'ajouteront
 * ici plus tard (liste volontairement ouverte, pas figée par design).
 */
enum class AppLanguage(val tag: String?) { SYSTEM(null), FRENCH("fr"), ENGLISH("en"), SPANISH("es"), GERMAN("de") }

/**
 * Réglages applicatifs globaux, sans portée par dépôt (thème, couleur
 * dynamique, sauvegarde automatique) — voir PLAN.md phase 6. Stockage
 * `SharedPreferences` : ce sont des préférences UI, pas des données métier,
 * donc hors du principe "Room = projection reconstructible" (CLAUDE.md),
 * cohérent avec l'exception déjà documentée pour les favoris.
 *
 * Les propriétés sont des `mutableStateOf` pour que les composables
 * observent les changements (singleton partagé via [getInstance], comme
 * `AppDatabase`) — pas de `Flow`/`DataStore`, inutile pour trois réglages
 * scalaires lus/écrits depuis le thread principal.
 */
class AppSettings private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // Miroir durable dans le dépôt primaire (round 11, "un .ini comme writhdeck, pour ne
    // pas tout perdre à la désinstallation" — voir DurableConfigSync) : déclenché après
    // chaque écriture de réglage scalaire (pas après `customEditorSchemes`/`appLanguage`,
    // hors du sous-ensemble exporté — voir DurableConfigSync.exportSettings).
    private fun scheduleDurableExport() = DurableConfigSync.scheduleSettingsExport(appContext)

    // Scope dédié (même principe que DurableConfigSync) — utilisé uniquement pour
    // déclencher une réindexation complète de tous les dépôts quand `idPattern` change
    // (voir setIdPattern) : contourne le cache incrémental par mtime de l'indexeur,
    // sinon les notes déjà indexées gardent un `zkId` figé, calculé avec l'ancien motif,
    // tant que leur fichier n'est pas modifié — bug réel rapporté (round 12, motif custom
    // "ignoré" pour des notes déjà indexées).
    private val reindexScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var reindexJob: Job? = null

    // Débounce (500 ms) : `setIdPattern` est appelé à chaque frappe dans le champ de
    // Réglages (pas de bouton "valider" séparé, comme le reste des réglages texte) —
    // sans ça, taper un motif de 20 caractères déclencherait 20 réindexations complètes
    // de tous les dépôts, exactement le coût que le cache incrémental par mtime existe
    // pour éviter.
    private fun scheduleFullReindexAllRepositories() {
        reindexJob?.cancel()
        reindexJob = reindexScope.launch {
            delay(500)
            val database = AppDatabase.getInstance(appContext)
            val indexer = Indexer(appContext)
            database.repositoryDao().getAllOnce().forEach { repository ->
                runCatching { indexer.indexRepository(repository, forceFull = true) }
            }
        }
    }

    /**
     * Auto-guérison (round 12bis) : le déclenchement ci-dessus ne couvre que le cas où
     * l'utilisateur retape le motif *après* avoir mis à jour l'appli — si le motif était
     * déjà configuré avant ce correctif, `setIdPattern` n'est jamais rappelé, donc jamais
     * réindexé (bug réel constaté : 6 notes sur 362 avaient un `zkId`, les liens vers les
     * 356 autres ne se résolvaient jamais). `Indexer.indexRepository` compare le motif
     * actuel au motif utilisé lors de la dernière réindexation *complète* de CE dépôt
     * (par repositoryId, pas global — plusieurs dépôts ne doivent pas se marquer "à jour"
     * l'un pour l'autre) et force une passe complète si ça diverge, à la prochaine
     * ouverture, sans action de l'utilisateur.
     */
    fun needsIdPatternReindex(repositoryId: Long): Boolean = lastIndexedIdPattern(repositoryId) != idPattern.value

    fun markIdPatternIndexed(repositoryId: Long, pattern: String) {
        val raw = prefs.getString(KEY_LAST_INDEXED_ID_PATTERN, null)
        val json = runCatching { if (raw != null) JSONObject(raw) else JSONObject() }.getOrElse { JSONObject() }
        json.put(repositoryId.toString(), pattern)
        prefs.edit().putString(KEY_LAST_INDEXED_ID_PATTERN, json.toString()).apply()
    }

    private fun lastIndexedIdPattern(repositoryId: Long): String? {
        val raw = prefs.getString(KEY_LAST_INDEXED_ID_PATTERN, null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val key = repositoryId.toString()
            if (json.has(key)) json.getString(key) else null
        }.getOrNull()
    }

    var themeMode = mutableStateOf(
        ThemeMode.entries.find { it.name == prefs.getString(KEY_THEME_MODE, null) } ?: ThemeMode.SYSTEM,
    )
        private set

    var dynamicColorEnabled = mutableStateOf(
        prefs.getBoolean(KEY_DYNAMIC_COLOR, (prefs.getString(KEY_EDITOR_SCHEME, null) ?: "material") == "material"),
    )
        private set

    // Défaut à `false` (pas `true`) : un retour d'usage réel a montré que la sauvegarde
    // automatique périodique surprend plus qu'elle n'aide une fois qu'on a déjà le bouton
    // "Enregistrer" manuel ET la confirmation de sortie sur modifications non
    // enregistrées (voir CLAUDE.md) — l'utilisateur veut garder le contrôle explicite de
    // quand le fichier est écrit. Le réglage reste disponible pour qui la préfère activée.
    var autosaveEnabled = mutableStateOf(prefs.getBoolean(KEY_AUTOSAVE, false))
        private set

    var noteSortOrder = mutableStateOf(
        NoteSortOrder.entries.find { it.name == prefs.getString(KEY_SORT_ORDER, null) } ?: NoteSortOrder.NAME,
    )
        private set

    /** Favoris en tête de la liste des notes, quel que soit [noteSortOrder]. */
    var noteSortFavoritesFirst = mutableStateOf(prefs.getBoolean(KEY_SORT_FAVORITES_FIRST, false))
        private set

    fun setNoteSortFavoritesFirst(enabled: Boolean) {
        noteSortFavoritesFirst.value = enabled
        prefs.edit().putBoolean(KEY_SORT_FAVORITES_FIRST, enabled).apply()
        scheduleDurableExport()
    }

    fun setNoteSortOrder(order: NoteSortOrder) {
        noteSortOrder.value = order
        prefs.edit().putString(KEY_SORT_ORDER, order.name).apply()
        scheduleDurableExport()
    }

    /** Recherche (nom/contenu/tag) sensible à la casse ET aux accents si `true` — par défaut
     *  `false` (insensible : "depart" trouve "départ"), voir `SearchScreen.foldForSearch`. */
    var searchAccentSensitive = mutableStateOf(prefs.getBoolean(KEY_SEARCH_ACCENT_SENSITIVE, false))
        private set

    fun setSearchAccentSensitive(enabled: Boolean) {
        searchAccentSensitive.value = enabled
        prefs.edit().putBoolean(KEY_SEARCH_ACCENT_SENSITIVE, enabled).apply()
        scheduleDurableExport()
    }

    /**
     * Motif (regex) de détection des ID Zettelkasten dans le nom de fichier/le
     * contenu — configurable, comme dans `zettelkasten.qml` de QOwnNotes, car
     * le format d'ID n'est pas universel (ex. un ID généré par
     * `id%Y%M%Dx%h%m%s` contient des lettres, pas seulement des chiffres, et
     * ne matcherait pas le motif par défaut `\d{14}`).
     */
    // `.trim()` au chargement (round 12ter, retour utilisateur "il ne veut plus suivre les
    // liens") : un espace en début/fin de motif est quasi invisible dans le champ de
    // Réglages mais rend le motif inopérant (`" id\d{8}x\d{6}"` exige un espace littéral
    // juste avant "id" dans le texte scanné, qui n'existe jamais en pratique — un ID est
    // en début de ligne, précédé d'un saut de ligne, pas d'une espace). Trim ici *et* dans
    // `setIdPattern` ci-dessous, pour que le motif déjà enregistré avec l'espace parasite
    // se corrige tout seul au prochain lancement, sans que l'utilisateur ait besoin de
    // retaper quoi que ce soit dans Réglages.
    var idPattern = mutableStateOf((prefs.getString(KEY_ID_PATTERN, null) ?: ZettelkastenLinks.DEFAULT_ID_REGEX.pattern).trim())
        private set

    fun setIdPattern(pattern: String) {
        val trimmed = pattern.trim()
        idPattern.value = trimmed
        prefs.edit().putString(KEY_ID_PATTERN, trimmed).apply()
        scheduleDurableExport()
        scheduleFullReindexAllRepositories()
    }

    /** Compile [idPattern], ou retombe silencieusement sur le motif par défaut si ce n'est pas une regex valide. */
    fun compiledIdRegex(): Regex = runCatching { Regex(idPattern.value) }.getOrElse { ZettelkastenLinks.DEFAULT_ID_REGEX }

    /**
     * Format de génération d'un nouvel ID (`ZettelkastenLinks.generateId`, tokens
     * `%Y%M%D%h%m%s`) — distinct d'[idPattern] (une regex de DÉTECTION) : avant ce réglage,
     * "insérer un ID" produisait toujours un horodatage nu à 14 chiffres, sans lien avec le
     * motif de détection configuré, cassant potentiellement la résolution des backlinks de
     * la note qui vient de recevoir son propre ID (retour utilisateur explicite).
     */
    var idGenerationFormat = mutableStateOf((prefs.getString(KEY_ID_GENERATION_FORMAT, null) ?: ZettelkastenLinks.DEFAULT_ID_FORMAT).trim())
        private set

    fun setIdGenerationFormat(format: String) {
        val trimmed = format.trim()
        idGenerationFormat.value = trimmed
        prefs.edit().putString(KEY_ID_GENERATION_FORMAT, trimmed).apply()
        scheduleDurableExport()
    }

    /**
     * Extensions de fichier reconnues comme notes (navigateur, indexation, création) —
     * liste libre séparée par des virgules et/ou espaces (ex. "txt, t2t, md"). Porté du
     * principe de `AppConfig.browserFilter` de writhdeck-android (là-bas un glob complet ;
     * ici de simples suffixes, cohérent avec le mécanisme `endsWith` déjà en place dans
     * `SafRepositoryAccess`) — retour utilisateur explicite : la liste était codée en dur
     * (`.txt`/`.t2t`/`.md`), sans aucun champ pour l'étendre (ex. `.text`, `.zettel`).
     */
    var noteExtensions = mutableStateOf(prefs.getString(KEY_NOTE_EXTENSIONS, null) ?: DEFAULT_NOTE_EXTENSIONS)
        private set

    fun setNoteExtensions(value: String) {
        noteExtensions.value = value
        prefs.edit().putString(KEY_NOTE_EXTENSIONS, value).apply()
        scheduleDurableExport()
        // Même raisonnement que `setIdPattern` : un fichier auparavant filtré (extension pas
        // encore reconnue) doit apparaître dès la prochaine ouverture, pas seulement à sa
        // prochaine modification — contourne le cache incrémental par mtime de l'indexeur.
        scheduleFullReindexAllRepositories()
    }

    /**
     * [noteExtensions] normalisé : suffixes en minuscules avec point de tête (ex. ".txt"),
     * entrées vides ignorées, jamais une liste vide (retombe sur le défaut historique plutôt
     * que de filtrer TOUS les fichiers si l'utilisateur vide le champ par erreur).
     */
    fun noteExtensionsList(): List<String> {
        val parsed = noteExtensions.value.split(',', ' ', '\n', '\t')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { if (it.startsWith(".")) it.lowercase() else ".${it.lowercase()}" }
            .distinct()
        return parsed.ifEmpty { DEFAULT_NOTE_EXTENSIONS_LIST }
    }

    /**
     * Désactive complètement le filtre d'extensions (`noteExtensions` ci-dessus) : tous les
     * fichiers d'un dépôt (hors `backups/`) sont alors considérés comme des notes, quelle que
     * soit leur extension — demande explicite utilisateur, en plus du champ existant plutôt
     * qu'à sa place (un dépôt partagé avec des fichiers non-note qu'on veut filtrer reste un
     * cas d'usage valide). Consulté par [SafRepositoryAccess.isNoteFileName].
     */
    var noteExtensionsFilterDisabled = mutableStateOf(prefs.getBoolean(KEY_NOTE_EXTENSIONS_FILTER_DISABLED, false))
        private set

    fun setNoteExtensionsFilterDisabled(enabled: Boolean) {
        noteExtensionsFilterDisabled.value = enabled
        prefs.edit().putBoolean(KEY_NOTE_EXTENSIONS_FILTER_DISABLED, enabled).apply()
        scheduleDurableExport()
        // Même raisonnement que `setNoteExtensions` : bascule ce qui compte comme "note" dans
        // tout le dépôt, doit se refléter dès la prochaine ouverture.
        scheduleFullReindexAllRepositories()
    }

    /**
     * Dépôt dont le sous-dossier `plugins/` est proposé en plus de celui du dépôt courant
     * (voir `EditorViewModel.loadPlugins`) — évite de dupliquer un greffon dans chaque dépôt.
     * `null` = pas de dépôt partagé désigné.
     */
    var globalPluginsRepositoryId = mutableStateOf(
        prefs.getLong(KEY_GLOBAL_PLUGINS_REPO_ID, -1L).takeIf { it != -1L },
    )
        private set

    /**
     * Noms de fichier (`.js`) des greffons désactivés : ils restent installés mais n'apparaissent
     * plus dans le menu "Greffons" tant qu'ils ne sont pas recochés (voir `PluginRunSheet`).
     * Clé = nom de fichier, donc valable pour tous les dépôts.
     */
    var disabledPlugins = mutableStateOf(prefs.getStringSet(KEY_DISABLED_PLUGINS, null)?.toSet() ?: emptySet())
        private set

    fun setPluginDisabled(fileName: String, disabled: Boolean) {
        val updated = if (disabled) disabledPlugins.value + fileName else disabledPlugins.value - fileName
        disabledPlugins.value = updated
        prefs.edit().putStringSet(KEY_DISABLED_PLUGINS, HashSet(updated)).apply()
    }

    /** Ordre choisi des greffons (noms de fichier) ; un greffon absent de la liste vient après, par nom. */
    var pluginOrder = mutableStateOf(prefs.getString(KEY_PLUGIN_ORDER, "")!!.split("\n").filter { it.isNotEmpty() })
        private set

    fun setPluginOrder(order: List<String>) {
        pluginOrder.value = order
        prefs.edit().putString(KEY_PLUGIN_ORDER, order.joinToString("\n")).apply()
    }

    /** Puce de couleur par greffon : nom de fichier -> couleur hex (voir `REPOSITORY_COLOR_SWATCHES`). */
    var pluginColors = mutableStateOf(
        prefs.getString(KEY_PLUGIN_COLORS, "")!!.split("\n").mapNotNull { line ->
            line.split("\t").takeIf { it.size == 2 }?.let { it[0] to it[1] }
        }.toMap(),
    )
        private set

    /** [hex] `null` = pas de puce. */
    fun setPluginColor(fileName: String, hex: String?) {
        val updated = if (hex == null) pluginColors.value - fileName else pluginColors.value + (fileName to hex)
        pluginColors.value = updated
        prefs.edit().putString(KEY_PLUGIN_COLORS, updated.entries.joinToString("\n") { it.key + "\t" + it.value }).apply()
    }

    /** Dernière note ouverte, rouverte au lancement (la position du curseur vient de [NoteCursorStore]). */
    data class LastOpenedNote(val repositoryId: Long, val documentUri: String, val documentName: String)

    fun lastOpenedNote(): LastOpenedNote? {
        val repositoryId = prefs.getLong(KEY_LAST_NOTE_REPO_ID, -1L).takeIf { it != -1L } ?: return null
        val uri = prefs.getString(KEY_LAST_NOTE_URI, null) ?: return null
        return LastOpenedNote(repositoryId, uri, prefs.getString(KEY_LAST_NOTE_NAME, null) ?: uri)
    }

    fun setLastOpenedNote(repositoryId: Long, documentUri: String, documentName: String) {
        prefs.edit()
            .putLong(KEY_LAST_NOTE_REPO_ID, repositoryId)
            .putString(KEY_LAST_NOTE_URI, documentUri)
            .putString(KEY_LAST_NOTE_NAME, documentName)
            .apply()
    }

    fun clearLastOpenedNote() {
        prefs.edit().remove(KEY_LAST_NOTE_REPO_ID).remove(KEY_LAST_NOTE_URI).remove(KEY_LAST_NOTE_NAME).apply()
    }

    /** Au lancement : `"last_note"` (défaut), `"last_repo"` ou `"home"`. */
    var startupMode = mutableStateOf(prefs.getString(KEY_STARTUP_MODE, null) ?: "last_note")
        private set

    fun setStartupMode(mode: String) {
        startupMode.value = mode
        prefs.edit().putString(KEY_STARTUP_MODE, mode).apply()
        scheduleDurableExport()
    }

    /** Balisage inséré par le menu d'appui long : `"txt2tags"` (défaut) ou `"markdown"`. */
    var markupPreference = mutableStateOf(prefs.getString(KEY_MARKUP, null) ?: "txt2tags")
        private set

    val markdownPreferred: Boolean get() = markupPreference.value == "markdown"

    /** Table du balisage `custom`, voir `CustomSyntaxConfig.encode`. */
    var customSyntax = mutableStateOf(prefs.getString(KEY_CUSTOM_SYNTAX, null) ?: com.zettelium.app.parser.CustomSyntaxConfig().encode())
        private set

    fun setCustomSyntax(encoded: String) {
        customSyntax.value = encoded
        prefs.edit().putString(KEY_CUSTOM_SYNTAX, encoded).apply()
        applyCustomSyntax()
        scheduleDurableExport()
    }

    private fun applyCustomSyntax() = com.zettelium.app.parser.CustomSyntax.set(
        if (markupPreference.value == "custom") com.zettelium.app.parser.CustomSyntaxConfig.decode(customSyntax.value) else null,
    )

    init { applyCustomSyntax() }

    fun setMarkupPreference(markup: String) {
        markupPreference.value = markup
        prefs.edit().putString(KEY_MARKUP, markup).apply()
        applyCustomSyntax()
        scheduleDurableExport()
    }

    fun lastRepositoryId(): Long? = prefs.getLong(KEY_LAST_REPOSITORY_ID, -1L).takeIf { it != -1L }

    fun setLastRepositoryId(id: Long) {
        prefs.edit().putLong(KEY_LAST_REPOSITORY_ID, id).apply()
    }

    /** Choix explicite d'une palette : les couleurs dynamiques, qui la masqueraient, sont coupées. */
    fun choosePalette(schemeKey: String) {
        setEditorColorScheme(schemeKey)
        setDynamicColorEnabled(false)
    }

    fun setGlobalPluginsRepositoryId(id: Long?) {
        globalPluginsRepositoryId.value = id
        prefs.edit().putLong(KEY_GLOBAL_PLUGINS_REPO_ID, id ?: -1L).apply()
    }

    fun setThemeMode(mode: ThemeMode) {
        themeMode.value = mode
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        scheduleDurableExport()
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        dynamicColorEnabled.value = enabled
        prefs.edit().putBoolean(KEY_DYNAMIC_COLOR, enabled).apply()
        scheduleDurableExport()
    }

    fun setAutosaveEnabled(enabled: Boolean) {
        autosaveEnabled.value = enabled
        prefs.edit().putBoolean(KEY_AUTOSAVE, enabled).apply()
        scheduleDurableExport()
    }

    /**
     * Empêche la mise en veille de l'écran (`FLAG_KEEP_SCREEN_ON`, appliqué par
     * `MainActivity` sur toute l'appli — porté du même réglage dans l'appli scores). Utile
     * en lecture/édition prolongée d'une note. Accessible depuis Réglages ET depuis le menu
     * "Plus d'actions" d'une fiche (demande explicite), les deux reflètent le même réglage
     * global — pas un état par note.
     */
    var keepScreenOnEnabled = mutableStateOf(prefs.getBoolean(KEY_KEEP_SCREEN_ON, false))
        private set

    /** Grossissement de toute l'interface, propre à cet appareil (non exporté) ; appliqué par `MainActivity`. */
    var uiScale = mutableStateOf(prefs.getFloat("ui_scale", 1f).coerceIn(UI_SCALE_MIN, UI_SCALE_MAX))
        private set

    fun setUiScale(scale: Float) {
        uiScale.value = scale.coerceIn(UI_SCALE_MIN, UI_SCALE_MAX)
        prefs.edit().putFloat("ui_scale", uiScale.value).apply()
    }

    // --- Images jointes (voir `Attachments`) ---
    var listImages = mutableStateOf(prefs.getBoolean("list_images", false))
        private set

    fun setListImages(enabled: Boolean) {
        listImages.value = enabled
        prefs.edit().putBoolean("list_images", enabled).apply()
        scheduleDurableExport()
    }

    /** Image affichée sous sa ligne dans l'éditeur (hors aperçu). */
    var editorImagePreview = mutableStateOf(prefs.getBoolean("editor_image_preview", false))
        private set

    fun setEditorImagePreview(enabled: Boolean) {
        editorImagePreview.value = enabled
        prefs.edit().putBoolean("editor_image_preview", enabled).apply()
        scheduleDurableExport()
    }

    /** `note` (dossier de la note) ou `media` (un `media/` à la racine du dépôt). */
    var imageLocation = mutableStateOf(prefs.getString("image_location", null) ?: "note")
        private set

    fun setImageLocation(value: String) {
        imageLocation.value = value
        prefs.edit().putString("image_location", value).apply()
        scheduleDurableExport()
    }

    /** `original` (nom d'origine) ou `id` (ID de la note courante + indice). */
    var imageNaming = mutableStateOf(prefs.getString("image_naming", null) ?: "original")
        private set

    fun setImageNaming(value: String) {
        imageNaming.value = value
        prefs.edit().putString("image_naming", value).apply()
        scheduleDurableExport()
    }

    /** Au-delà (en Ko), un redimensionnement est proposé à l'import ; 0 = jamais. */
    var imageMaxKb = mutableStateOf(prefs.getInt("image_max_kb", 0))
        private set

    fun setImageMaxKb(value: Int) {
        imageMaxKb.value = value.coerceAtLeast(0)
        prefs.edit().putInt("image_max_kb", imageMaxKb.value).apply()
        scheduleDurableExport()
    }

    /** Teinte des notes selon l'ancienneté : interrupteur et trois seuils en jours. */
    var ageTint = mutableStateOf(prefs.getBoolean("age_tint", true))
        private set
    var ageDay1 = mutableStateOf(prefs.getInt("age_day1", 7))
        private set
    var ageDay2 = mutableStateOf(prefs.getInt("age_day2", 30))
        private set
    var ageDay3 = mutableStateOf(prefs.getInt("age_day3", 180))
        private set

    fun setAgeTint(value: Boolean) {
        ageTint.value = value
        prefs.edit().putBoolean("age_tint", value).apply()
        scheduleDurableExport()
    }

    /** [index] 1 à 3. */
    fun setAgeDay(index: Int, value: Int) {
        val v = value.coerceIn(0, 9999)
        val (state, key) = when (index) {
            1 -> ageDay1 to "age_day1"
            2 -> ageDay2 to "age_day2"
            else -> ageDay3 to "age_day3"
        }
        state.value = v
        prefs.edit().putInt(key, v).apply()
        scheduleDurableExport()
    }

    /** Onglets de notes ; désactivés, une seule note est retenue (voir [OpenTabsStore]). */
    var tabsEnabled = mutableStateOf(prefs.getBoolean(KEY_TABS_ENABLED, true))
        private set

    fun setTabsEnabled(enabled: Boolean) {
        tabsEnabled.value = enabled
        prefs.edit().putBoolean(KEY_TABS_ENABLED, enabled).apply()
        scheduleDurableExport()
    }

    /** Barre de mise en forme au-dessus du clavier, dans l'éditeur. */
    var editorToolbar = mutableStateOf(prefs.getBoolean(KEY_EDITOR_TOOLBAR, false))
        private set

    fun setEditorToolbar(enabled: Boolean) {
        editorToolbar.value = enabled
        prefs.edit().putBoolean(KEY_EDITOR_TOOLBAR, enabled).apply()
        scheduleDurableExport()
    }

    /** Multiplicateur des marges en mode sans distraction (1 à 5). */
    var distractionMarginFactor = mutableStateOf(prefs.getInt("distraction_margin_factor", 1).coerceIn(1, 5))
        private set

    fun setDistractionMarginFactor(value: Int) {
        distractionMarginFactor.value = value.coerceIn(1, 5)
        prefs.edit().putInt("distraction_margin_factor", distractionMarginFactor.value).apply()
        scheduleDurableExport()
    }

    /** Table des matières épinglée à droite de la note. */
    var tocPinned = mutableStateOf(prefs.getBoolean(KEY_TOC_PINNED, false))
        private set

    fun setTocPinned(enabled: Boolean) {
        tocPinned.value = enabled
        prefs.edit().putBoolean(KEY_TOC_PINNED, enabled).apply()
        scheduleDurableExport()
    }

    /** Table épinglée masquée par le bouton TOC (non persisté). */
    val tocHidden = mutableStateOf(false)

    /** Aperçu : titre de la note liée devant un lien Zettelkasten. */
    var previewLinkTitles = mutableStateOf(prefs.getBoolean(KEY_PREVIEW_LINK_TITLES, true))
        private set

    fun setPreviewLinkTitles(enabled: Boolean) {
        previewLinkTitles.value = enabled
        prefs.edit().putBoolean(KEY_PREVIEW_LINK_TITLES, enabled).apply()
        scheduleDurableExport()
    }

    fun setKeepScreenOnEnabled(enabled: Boolean) {
        keepScreenOnEnabled.value = enabled
        prefs.edit().putBoolean(KEY_KEEP_SCREEN_ON, enabled).apply()
        scheduleDurableExport()
    }

    /** Alias de police générique (ex. "monospace") — voir `ui/EditorFonts.kt` pour la liste proposée. */
    var editorFontFamily = mutableStateOf(prefs.getString(KEY_FONT_FAMILY, null) ?: "monospace")
        private set

    var editorFontSizeSp = mutableStateOf(prefs.getInt(KEY_FONT_SIZE, 16))
        private set

    fun setEditorFontFamily(familyName: String) {
        editorFontFamily.value = familyName
        prefs.edit().putString(KEY_FONT_FAMILY, familyName).apply()
        scheduleDurableExport()
    }

    fun setEditorFontSizeSp(sizeSp: Int) {
        editorFontSizeSp.value = sizeSp
        prefs.edit().putInt(KEY_FONT_SIZE, sizeSp).apply()
        scheduleDurableExport()
    }

    /** Correcteur orthographique natif de l'éditeur — bascule depuis le menu contextuel (long appui), pas depuis Réglages. */
    var spellCheckEnabled = mutableStateOf(prefs.getBoolean(KEY_SPELLCHECK, true))
        private set

    fun setSpellCheckEnabled(enabled: Boolean) {
        spellCheckEnabled.value = enabled
        prefs.edit().putBoolean(KEY_SPELLCHECK, enabled).apply()
        scheduleDurableExport()
    }

    /**
     * Mode aperçu de l'éditeur - global, pas un état par note (retour utilisateur : "le mode
     * prévisualisation devrait rester fixe même lorsqu'on change de page ou de note, il faut
     * la décocher explicitement"). Avant ce réglage, `previewMode` était un simple `remember`
     * local à `EditorScreen`, retombant sur `false` à chaque nouvelle note ouverte (nouvelle
     * instance de composable/ViewModel) - ouvrir une autre note ou revenir depuis le
     * navigateur repassait donc toujours en mode édition, même juste après avoir basculé en
     * aperçu. Persisté comme `spellCheckEnabled`/`keepScreenOnEnabled` : un simple
     * `SharedPreferences` global suffit, pas besoin d'un `Flow`/état par dépôt.
     */
    var previewModeEnabled = mutableStateOf(prefs.getBoolean(KEY_PREVIEW_MODE, false))
        private set

    fun setPreviewModeEnabled(enabled: Boolean) {
        previewModeEnabled.value = enabled
        prefs.edit().putBoolean(KEY_PREVIEW_MODE, enabled).apply()
        scheduleDurableExport()
    }

    /** Marges horizontale/verticale de l'éditeur (dp) — porté depuis `AppConfig.kt` de writhdeck-android. */
    var editorMarginHorizontalDp = mutableStateOf(prefs.getInt(KEY_MARGIN_H, 16))
        private set
    var editorMarginVerticalDp = mutableStateOf(prefs.getInt(KEY_MARGIN_V, 16))
        private set

    fun setEditorMarginHorizontalDp(dp: Int) {
        editorMarginHorizontalDp.value = dp
        prefs.edit().putInt(KEY_MARGIN_H, dp).apply()
        scheduleDurableExport()
    }

    fun setEditorMarginVerticalDp(dp: Int) {
        editorMarginVerticalDp.value = dp
        prefs.edit().putInt(KEY_MARGIN_V, dp).apply()
        scheduleDurableExport()
    }

    /** Multiplicateur d'interligne (`EditText.setLineSpacing`) — porté depuis `AppConfig.kt` de writhdeck-android. */
    var editorLineSpacing = mutableStateOf(prefs.getFloat(KEY_LINE_SPACING, 1.5f))
        private set

    fun setEditorLineSpacing(multiplier: Float) {
        editorLineSpacing.value = multiplier
        prefs.edit().putFloat(KEY_LINE_SPACING, multiplier).apply()
        scheduleDurableExport()
    }

    /**
     * Rendu de l'aperçu (indépendant de l'éditeur). Les défauts reproduisent le rendu d'origine :
     * police système (`""`), 14 sp, titres x1,0, interligne x1,0, marge horizontale 16 dp.
     */
    var previewFontFamily = mutableStateOf(prefs.getString(KEY_PREVIEW_FONT_FAMILY, null) ?: "")
        private set
    var previewFontSizeSp = mutableStateOf(prefs.getInt(KEY_PREVIEW_FONT_SIZE, 14))
        private set
    var previewHeadingScale = mutableStateOf(prefs.getFloat(KEY_PREVIEW_HEADING_SCALE, 1.0f))
        private set
    var previewLineSpacing = mutableStateOf(prefs.getFloat(KEY_PREVIEW_LINE_SPACING, 1.0f))
        private set
    var previewMarginHorizontalDp = mutableStateOf(prefs.getInt(KEY_PREVIEW_MARGIN_H, 16))
        private set
    var previewTextIndentDp = mutableStateOf(prefs.getInt(KEY_PREVIEW_TEXT_INDENT, 0))
        private set
    var previewHeadingSpacingDp = mutableStateOf(prefs.getInt(KEY_PREVIEW_HEADING_SPACING, 8))
        private set

    fun setPreviewFontFamily(familyName: String) {
        previewFontFamily.value = familyName
        prefs.edit().putString(KEY_PREVIEW_FONT_FAMILY, familyName).apply()
        scheduleDurableExport()
    }

    fun setPreviewFontSizeSp(sizeSp: Int) {
        previewFontSizeSp.value = sizeSp
        prefs.edit().putInt(KEY_PREVIEW_FONT_SIZE, sizeSp).apply()
        scheduleDurableExport()
    }

    fun setPreviewHeadingScale(scale: Float) {
        previewHeadingScale.value = scale
        prefs.edit().putFloat(KEY_PREVIEW_HEADING_SCALE, scale).apply()
        scheduleDurableExport()
    }

    fun setPreviewLineSpacing(multiplier: Float) {
        previewLineSpacing.value = multiplier
        prefs.edit().putFloat(KEY_PREVIEW_LINE_SPACING, multiplier).apply()
        scheduleDurableExport()
    }

    fun setPreviewTextIndentDp(dp: Int) {
        previewTextIndentDp.value = dp
        prefs.edit().putInt(KEY_PREVIEW_TEXT_INDENT, dp).apply()
        scheduleDurableExport()
    }

    fun setPreviewHeadingSpacingDp(dp: Int) {
        previewHeadingSpacingDp.value = dp
        prefs.edit().putInt(KEY_PREVIEW_HEADING_SPACING, dp).apply()
        scheduleDurableExport()
    }

    fun setPreviewMarginHorizontalDp(dp: Int) {
        previewMarginHorizontalDp.value = dp
        prefs.edit().putInt(KEY_PREVIEW_MARGIN_H, dp).apply()
        scheduleDurableExport()
    }

    /**
     * Thème de couleurs de l'éditeur : `"material"` (défaut, sentinelle) suit les
     * couleurs Material3 de l'appli (comportement historique) ; sinon, une clé de
     * [com.zettelium.app.ui.EDITOR_COLOR_SCHEMES] (palettes fixes portées de
     * writhdeck-android, voir `EditorColorSchemes.kt`).
     */
    var editorColorScheme = mutableStateOf(prefs.getString(KEY_EDITOR_SCHEME, null) ?: "material")
        private set

    fun setEditorColorScheme(schemeKey: String) {
        editorColorScheme.value = schemeKey
        prefs.edit().putString(KEY_EDITOR_SCHEME, schemeKey).apply()
        scheduleDurableExport()
    }

    /**
     * Thèmes de couleurs d'éditeur créés par l'utilisateur (round 10bis, "rajoute aussi
     * la création de thèmes perso" — voir `EditorThemesScreen.kt`, port de
     * `writhdeck-android/SchemeConfigScreen.kt`). Persisté en JSON (`org.json`, dans le
     * SDK Android, pas de dépendance à ajouter) plutôt qu'une table Room : ce sont des
     * préférences UI comme le reste d'`AppSettings`, pas une donnée métier — même
     * raisonnement que documenté en tête de fichier.
     */
    var customEditorSchemes = mutableStateOf(loadCustomEditorSchemes(prefs))
        private set

    fun saveCustomEditorScheme(name: String, scheme: EditorColorScheme) {
        val updated = customEditorSchemes.value + (name to scheme)
        customEditorSchemes.value = updated
        persistCustomEditorSchemes(updated)
    }

    /** Si le thème supprimé est actif, retombe sur la sentinelle "material" — un nom disparu ne doit jamais rester sélectionné. */
    fun deleteCustomEditorScheme(name: String) {
        val updated = customEditorSchemes.value - name
        customEditorSchemes.value = updated
        persistCustomEditorSchemes(updated)
        if (editorColorScheme.value == name) setEditorColorScheme("material")
    }

    private fun persistCustomEditorSchemes(schemes: Map<String, EditorColorScheme>) {
        val json = JSONObject()
        schemes.forEach { (name, scheme) -> json.put(name, scheme.toJson()) }
        prefs.edit().putString(KEY_CUSTOM_EDITOR_SCHEMES_PREF, json.toString()).apply()
    }

    /**
     * Langue de l'interface. Contrairement aux autres réglages, la valeur
     * n'est **pas** persistée dans `prefs` ici : `AppCompatDelegate` gère
     * lui-même la persistance (et, sur Android 13+, la synchronise avec
     * Réglages système > Langues de l'appli) — `appLanguage` n'est qu'un
     * miroir observable en Compose de son état actuel.
     */
    var appLanguage = mutableStateOf(currentAppLanguageFromDelegate())
        private set

    fun setAppLanguage(language: AppLanguage) {
        appLanguage.value = language
        val locales = if (language.tag == null) {
            LocaleListCompat.getEmptyLocaleList()
        } else {
            LocaleListCompat.forLanguageTags(language.tag)
        }
        AppCompatDelegate.setApplicationLocales(locales)
    }

    private fun currentAppLanguageFromDelegate(): AppLanguage {
        val current = AppCompatDelegate.getApplicationLocales()
        if (current.isEmpty) return AppLanguage.SYSTEM
        val language = current[0]?.language
        return AppLanguage.entries.find { it.tag == language } ?: AppLanguage.SYSTEM
    }

    companion object {
        private const val PREFS_NAME = "zettelium_settings"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_AUTOSAVE = "autosave_enabled"
        const val UI_SCALE_MIN = 0.8f
        const val UI_SCALE_MAX = 2f
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on_enabled"
        private const val KEY_TABS_ENABLED = "tabs_enabled"
        private const val KEY_EDITOR_TOOLBAR = "editor_toolbar"
        private const val KEY_TOC_PINNED = "toc_pinned"
        private const val KEY_ID_PATTERN = "id_pattern"
        private const val KEY_ID_GENERATION_FORMAT = "id_generation_format"
        private const val KEY_SORT_ORDER = "note_sort_order"
        private const val KEY_SEARCH_ACCENT_SENSITIVE = "search_accent_sensitive"
        private const val KEY_FONT_FAMILY = "editor_font_family"
        private const val KEY_FONT_SIZE = "editor_font_size_sp"
        private const val KEY_SPELLCHECK = "editor_spellcheck_enabled"
        private const val KEY_PREVIEW_MODE = "editor_preview_mode_enabled"
        private const val KEY_MARGIN_H = "editor_margin_horizontal_dp"
        private const val KEY_MARGIN_V = "editor_margin_vertical_dp"
        private const val KEY_LINE_SPACING = "editor_line_spacing"
        private const val KEY_PREVIEW_FONT_FAMILY = "preview_font_family"
        private const val KEY_PREVIEW_FONT_SIZE = "preview_font_size_sp"
        private const val KEY_PREVIEW_HEADING_SCALE = "preview_heading_scale"
        private const val KEY_PREVIEW_LINE_SPACING = "preview_line_spacing"
        private const val KEY_SORT_FAVORITES_FIRST = "note_sort_favorites_first"
        private const val KEY_PREVIEW_MARGIN_H = "preview_margin_horizontal_dp"
        private const val KEY_PREVIEW_TEXT_INDENT = "preview_text_indent_dp"
        private const val KEY_PREVIEW_HEADING_SPACING = "preview_heading_spacing_dp"
        private const val KEY_EDITOR_SCHEME = "editor_color_scheme"
        private const val KEY_LAST_INDEXED_ID_PATTERN = "last_indexed_id_pattern"
        private const val KEY_NOTE_EXTENSIONS = "note_extensions"
        private const val KEY_NOTE_EXTENSIONS_FILTER_DISABLED = "note_extensions_filter_disabled"
        private const val KEY_GLOBAL_PLUGINS_REPO_ID = "global_plugins_repository_id"
        private const val KEY_DISABLED_PLUGINS = "disabled_plugins"
        private const val KEY_PLUGIN_ORDER = "plugin_order"
        private const val KEY_PLUGIN_COLORS = "plugin_colors"
        private const val KEY_LAST_NOTE_REPO_ID = "last_note_repository_id"
        private const val KEY_LAST_NOTE_URI = "last_note_uri"
        private const val KEY_LAST_NOTE_NAME = "last_note_name"
        private const val KEY_STARTUP_MODE = "startup_mode"
        private const val KEY_MARKUP = "markup_preference"
        private const val KEY_CUSTOM_SYNTAX = "custom_syntax"
        private const val KEY_PREVIEW_LINK_TITLES = "preview_link_titles"
        private const val KEY_LAST_REPOSITORY_ID = "last_repository_id"
        const val DEFAULT_NOTE_EXTENSIONS = "txt, t2t, md"
        private val DEFAULT_NOTE_EXTENSIONS_LIST = listOf(".txt", ".t2t", ".md")

        @Volatile
        private var instance: AppSettings? = null

        fun getInstance(context: Context): AppSettings =
            instance ?: synchronized(this) {
                instance ?: AppSettings(context).also { instance = it }
            }
    }
}

private const val KEY_CUSTOM_EDITOR_SCHEMES_PREF = "editor_custom_color_schemes"

private fun loadCustomEditorSchemes(prefs: android.content.SharedPreferences): Map<String, EditorColorScheme> {
    val raw = prefs.getString(KEY_CUSTOM_EDITOR_SCHEMES_PREF, null) ?: return emptyMap()
    return runCatching {
        val json = JSONObject(raw)
        json.keys().asSequence().associateWith { name -> json.getJSONObject(name).toEditorColorScheme() }
    }.getOrElse { emptyMap() }
}

private fun EditorColorScheme.toJson(): JSONObject = JSONObject().apply {
    put("background", background)
    put("text", text)
    put("selection", selection)
    put("heading", heading)
    put("comment", comment)
    put("markup", markup)
    put("backgroundAlt", backgroundAlt)
    put("textAlt", textAlt)
    put("selectionAlt", selectionAlt)
    put("headingAlt", headingAlt)
    put("commentAlt", commentAlt)
    put("markupAlt", markupAlt)
}

private fun JSONObject.toEditorColorScheme(): EditorColorScheme = EditorColorScheme(
    background = getString("background"),
    text = getString("text"),
    selection = getString("selection"),
    heading = getString("heading"),
    comment = getString("comment"),
    markup = getString("markup"),
    backgroundAlt = getString("backgroundAlt"),
    textAlt = getString("textAlt"),
    selectionAlt = getString("selectionAlt"),
    headingAlt = getString("headingAlt"),
    commentAlt = getString("commentAlt"),
    markupAlt = getString("markupAlt"),
)
