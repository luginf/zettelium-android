package com.zettelium.app.ui

import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import com.zettelium.app.data.storage.ImageFiles
import com.zettelium.app.parser.CustomSyntax
import com.zettelium.app.parser.Attachments
import com.zettelium.app.ui.theme.dynamicColorsActive
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.net.Uri
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.view.ActionMode
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.inputmethod.EditorInfo
import android.webkit.MimeTypeMap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled._123
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tab
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.derivedStateOf
import com.zettelium.app.data.storage.OpenTabsStore
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Handyman
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zettelium.app.R
import com.zettelium.app.data.Note
import com.zettelium.app.data.storage.AppSettings
import com.zettelium.app.data.storage.NoteFile
import com.zettelium.app.parser.Heading
import com.zettelium.app.parser.Txt2TagsChecklist
import com.zettelium.app.parser.Txt2TagsParser
import com.zettelium.app.parser.Txt2TagsToc
import com.zettelium.app.parser.ZettelkastenLinks
import com.zettelium.app.ui.theme.resolveDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val BASE_EDITOR_INPUT_TYPE = android.text.InputType.TYPE_CLASS_TEXT or
    android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
    android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

// Porté de writhdeck-android : un clavier physique connecté peut quand même laisser
// l'EditText réclamer le clavier virtuel au focus, ce qui lui réserve de la place
// (adjustResize) même sans rien afficher — décale/rétrécit le viewport de DynamicLayout
// et fait "disparaître" le texte tant que "retour" (qui referme ce clavier fantôme) n'a
// pas été pressé. Désactiver `showSoftInputOnFocus` tant qu'un clavier physique est
// réellement présent (pas seulement replié) évite de jamais le réclamer.
internal fun hasPhysicalKeyboard(context: Context): Boolean {
    val cfg = context.resources.configuration
    return cfg.keyboard != Configuration.KEYBOARD_NOKEYS &&
        cfg.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
}

// Champs dont la réapplication native (`setTextColor`/`typeface`/`setLineSpacing`/...) force
// un relayout de l'EditText - regroupés pour n'être réappliqués qu'aux VRAIS changements,
// pas à chaque recomposition du bloc `update` de l'AndroidView (qui se relance à chaque
// frappe, voir plus bas). Porté de writhdeck-android (`EditorStyle`/`lastStyle`). La padding
// IME (`extraBottomPx`) reste trackée séparément (`lastImeBottomPx`, déjà existant) : elle
// doit rester réactive à l'animation du clavier sans dépendre du reste du style.
private data class EditorNativeStyle(
    val textColor: Int, val backgroundColor: Int, val highlightColor: Int,
    val padHorizontal: Int, val padVertical: Int,
    val lineSpacing: Float, val fontFamily: String, val fontSizeSp: Float
)

// Identifiants du menu contextuel du long appui (voir `AndroidView` de `EditorScreen`) —
// `Menu.NONE`/valeurs arbitraires distinctes, pas de signification au-delà de l'unicité.
// Même jeu d'actions que writhdeck-android (H1/H2/H3/Gras/Italique/Souligné/Barré/
// Commentaire/Correcteur), demande utilisateur explicite de parité — voir CLAUDE.md.
private val MENU_ID_SPELLCHECK = Menu.FIRST + 1
private val MENU_ID_H1 = Menu.FIRST + 2
private val MENU_ID_H2 = Menu.FIRST + 3
private val MENU_ID_H3 = Menu.FIRST + 4
private val MENU_ID_BOLD = Menu.FIRST + 5
private val MENU_ID_ITALIC = Menu.FIRST + 6
private val MENU_ID_UNDERLINE = Menu.FIRST + 7
private val MENU_ID_STRIKE = Menu.FIRST + 8
private val MENU_ID_COMMENT = Menu.FIRST + 9
private val MENU_ID_DATE = Menu.FIRST + 10
private val MENU_ID_FOLLOW_LINK = Menu.FIRST + 11
private val MENU_ID_EVAL_SEXPR = Menu.FIRST + 12
private val MENU_ID_LIST = Menu.FIRST + 13
private val MENU_ID_CHECKLIST = Menu.FIRST + 14
private val MENU_ID_INDENT = Menu.FIRST + 15
private val MENU_ID_DEDENT = Menu.FIRST + 16
private val MENU_ID_FOLLOW_LINK_TAB = Menu.FIRST + 17
private val MENU_ID_RENAME_IMAGE = Menu.FIRST + 18
private const val SYNC_SPANS_MAX_CHARS = 200_000

/**
 * Écran éditeur : chargement/sauvegarde SAF d'une note et coloration
 * syntaxique de base (voir SyntaxHighlighting.kt). Édition via
 * [FlingEditText], pas `BasicTextField` — voir CLAUDE.md.
 *
 * L'état et la logique (chargement, sauvegarde, conflits externes, backlinks)
 * vivent dans [EditorViewModel] (EditorViewModel.kt) ; les dialogues dans
 * EditorDialogs.kt.
 */
@OptIn(ExperimentalMaterial3Api::class, kotlinx.coroutines.FlowPreview::class)
@Composable
fun EditorScreen(
    repositoryId: Long,
    documentUri: Uri,
    documentName: String,
    application: Application,
    onBack: () -> Unit,
    onOpenNote: (Uri, String) -> Unit,
    // Onglets : ouverture dans un NOUVEL onglet (appui long sur un lien), bascule, fermeture.
    onOpenNoteInNewTab: (Uri, String) -> Unit,
    onSwitchTab: (OpenTabsStore.Tab) -> Unit,
    onCloseTab: (OpenTabsStore.Tab) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    // Graphe local des liens autour de cette note (menu Zettelkasten).
    onOpenGraph: () -> Unit = {},
    // `#tag` cliqué dans l'aperçu (demande explicite) — voir `PreviewContent.onOpenTag`.
    onOpenTagSearch: (String) -> Unit,
    // Non nul quand on arrive ici depuis un résultat de recherche de CONTENU
    // (SearchScreen) : la barre de recherche s'ouvre déjà pré-remplie et
    // saute directement à la première occurrence, plutôt que de laisser
    // l'utilisateur la retrouver à la main dans le texte.
    initialSearchQuery: String? = null,
    viewModel: EditorViewModel = viewModel(
        factory = EditorViewModel.Factory(application, repositoryId, documentUri, documentName),
    ),
) {
    val state = viewModel.state
    // Réglage global (pas un état par note, voir `AppSettings.previewModeEnabled`) - retour
    // utilisateur : "le mode prévisualisation devrait rester fixe même lorsqu'on change de
    // page ou de note, il faut la décocher explicitement". Déclaré ici (avant d'être utilisé
    // plus bas) plutôt qu'avec le reste du bloc `appSettings.*` : c'est le seul réglage lu
    // dès le haut de ce composable.
    val appSettings = AppSettings.getInstance(application)
    val previewMode by appSettings.previewModeEnabled
    var showBacklinks by remember { mutableStateOf(false) }
    val tabsStore = remember { OpenTabsStore.getInstance(application) }
    val tabsEnabled by AppSettings.getInstance(application).tabsEnabled
    var showTabList by remember { mutableStateOf(false) }
    // Id Zettelkasten d'un lien long-pressé dans l'aperçu : attend le choix onglet courant / nouvel onglet.
    var pendingLinkChoice by remember { mutableStateOf<String?>(null) }
    // Bande d'onglets masquée clavier ouvert (le compteur de la barre du haut prend le relais) ;
    // `derivedStateOf` : ne recompose qu'au changement du booléen, pas à chaque frame d'animation de l'IME.
    val imeInsetsForTabs = WindowInsets.ime
    val densityForTabs = LocalDensity.current
    val imeVisible by remember { derivedStateOf { imeInsetsForTabs.getBottom(densityForTabs) > 0 } }
    var showLinkPicker by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    // Sous-menu affiché dans le menu "⋮" : null (menu principal), "maintenance" ou "zettelkasten".
    var overflowPage by remember { mutableStateOf<String?>(null) }
    val rootView = LocalView.current
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var noteInfo by remember { mutableStateOf<Pair<Long, Long>?>(null) }

    // Notes chiffrées façon QOwnNotes (voir `NoteCrypto`/`EditorViewModel.unlock`/
    // `encryptNote`/`decryptNotePermanently`) — `passwordChecking` évite un double clic sur
    // "Déverrouiller" pendant la vérification (PBKDF2 à 300 000 itérations, pas instantané).
    var showEncryptDialog by remember { mutableStateOf(false) }
    var showDecryptConfirm by remember { mutableStateOf(false) }
    var passwordChecking by remember { mutableStateOf(false) }

    // Recherche dans le texte en cours d'édition (menu "Plus d'actions" ->
    // "Rechercher", ou pré-remplie via [initialSearchQuery]) — voir plus bas
    // pour les fonctions `runSearch`/`searchNext`/`searchPrev`/`closeSearch`.
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var searchMatches by remember { mutableStateOf<List<Int>>(emptyList()) }
    var searchMatchIndex by remember { mutableStateOf(-1) }
    val searchFocusRequester = remember { FocusRequester() }
    // Focus automatique du champ de recherche seulement à une ouverture "à vide"
    // (menu "Rechercher", requête encore non tapée) — une ouverture avec une
    // requête déjà présente vient forcément de `initialSearchQuery` (clic sur un
    // résultat de recherche de CONTENU), où le focus doit rester sur l'éditeur
    // (déjà donné par `jumpToMatch`), pas revenir sur le champ de recherche.
    LaunchedEffect(showSearch) {
        if (showSearch && searchQuery.isEmpty()) searchFocusRequester.requestFocus()
    }

    // Action de sortie en attente de la confirmation "Enregistrer les modifications ?" —
    // non nulle quand l'utilisateur tente de quitter la note avec des modifications non
    // enregistrées, quel que soit le chemin de sortie : retour (bouton/geste/flèche),
    // "suivre le lien" depuis le menu contextuel, lien Zettelkasten cliqué dans l'aperçu,
    // ou backlink. Avant, seule la sortie par "retour" était protégée (booléen dédié) —
    // suivre un lien avec des modifications en cours les perdait silencieusement (la
    // navigation remplace l'entrée éditeur de la pile, donc détruit ce ViewModel).
    var pendingLeaveAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var showToc by remember { mutableStateOf(false) }
    var showBackupRestore by remember { mutableStateOf(false) }
    // TOC épinglée : [tocCursor] suit le curseur pour surligner la section en cours.
    val tocPinned by appSettings.tocPinned
    var tocHidden by appSettings.tocHidden
    val tocPanelShown = tocPinned && !tocHidden
    val tocPanelWidth = (LocalConfiguration.current.screenWidthDp * 0.4f).coerceIn(140f, 220f).dp
    var tocCursor by remember { mutableIntStateOf(0) }
    var availableBackups by remember { mutableStateOf<List<NoteFile>>(emptyList()) }
    var showPluginRun by remember { mutableStateOf(false) }
    var tagPickerTags by remember { mutableStateOf<List<Pair<String, Int>>?>(null) }
    var availablePlugins by remember { mutableStateOf<List<com.zettelium.app.plugin.PluginEntry>>(emptyList()) }
    var pluginChoicePending by remember { mutableStateOf<Pair<com.zettelium.app.plugin.PluginEntry, List<com.zettelium.app.plugin.PluginChoice>>?>(null) }
    var imageRename by remember { mutableStateOf<ImageRenameRequest?>(null) }
    var bigImage by remember { mutableStateOf<PickedImage?>(null) }
    var pluginDisplay by remember { mutableStateOf<com.zettelium.app.plugin.PluginOutcome.Display?>(null) }
    var pluginNewNote by remember { mutableStateOf<androidx.compose.ui.text.input.TextFieldValue?>(null) }
    var pluginHtml by remember { mutableStateOf<com.zettelium.app.plugin.PluginOutcome.Html?>(null) }
    var linkPickerNotes by remember { mutableStateOf<List<Note>>(emptyList()) }
    val snackbarHostState = remember { SnackbarHostState() }
    val previewListState = rememberLazyListState()

    // Table des matières (PLAN.md phase 6quater, "voir writhdeck-android") : dérivée de la
    // même banque de regex que le parseur (`Txt2TagsToc`, pas un champ de position sur
    // `Heading` — casserait l'égalité structurelle des tests). `headingBlockIndices` fait
    // correspondre l'index d'une entrée de TOC à l'index de son bloc `Heading` dans `blocks`
    // (même ordre garanti par construction : même détection, même document), pour faire
    // défiler la preview jusqu'au bon bloc.
    val loadedContent = (state as? EditorState.Loaded)?.content
    val markupPreference by appSettings.markupPreference
    val markdown = markupPreference == "markdown"
    val customSyntaxKey by appSettings.customSyntax
    val customKey = if (markupPreference == "custom") customSyntaxKey else ""
    // Analyse complète pour l'aperçu seulement : pas à chaque frappe.
    val blocks = remember(loadedContent, markdown, customKey, previewMode) { loadedContent?.takeIf { previewMode }?.let { Txt2TagsParser.parse(it, keepBlankLines = true, markdown = markdown) } ?: emptyList() }
    val tocStarted = remember { booleanArrayOf(false) }
    val tocEntries by produceState(emptyList<com.zettelium.app.parser.TocEntry>(), loadedContent, markdown, customKey) {
        val content = loadedContent ?: return@produceState
        if (tocStarted[0]) delay(300)
        value = withContext(Dispatchers.Default) { Txt2TagsToc.build(content, markdown) }
        tocStarted[0] = true
    }
    val showLinkTitles by appSettings.previewLinkTitles
    val linkIds = remember(loadedContent, previewMode, showLinkTitles) { loadedContent?.takeIf { previewMode && showLinkTitles }?.let { c -> ZettelkastenLinks.findLinks(c).map { it.zkId }.toSet() } ?: emptySet() }
    var linkTitles by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    LaunchedEffect(linkIds, previewMode, showLinkTitles, markdown, customKey) {
        if (previewMode && showLinkTitles) viewModel.resolveLinkTitles(linkIds, markdown) { linkTitles = it } else linkTitles = emptyMap()
    }
    val headingBlockIndices = remember(blocks) { blocks.withIndex().filter { it.value is Heading }.map { it.index } }
    // Cases à cocher (round "listes") : indice de chaque item-case dans l'ordre du texte
    // source, voir la doc de `Txt2TagsChecklist.assignIndices` (calculé une fois sur l'AST
    // complet, pas pendant la composition paresseuse de la `LazyColumn` de l'aperçu).
    val checklistIndices = remember(blocks) { Txt2TagsChecklist.assignIndices(blocks) }
    // Rendu réel des images dans l'aperçu (voir `PreviewScreen`, doc de `PreviewContent`) :
    // résolution des chemins relatifs en URI SAF hors thread principal, mémoïsée par
    // contenu — pas recalculée à chaque recomposition. Refaite à chaque retour en aperçu seulement si les
    // chemins ont changé ou si une image manquait.
    val imagePaths = remember(blocks) { collectImagePaths(blocks) }
    var resolvedImages by remember { mutableStateOf<Map<String, Uri>>(emptyMap()) }
    LaunchedEffect(imagePaths, previewMode) {
        if (!previewMode || (imagePaths.isNotEmpty() && resolvedImages.size == imagePaths.size && imagePaths.all { it in resolvedImages })) return@LaunchedEffect
        if (imagePaths.isEmpty()) {
            resolvedImages = emptyMap()
        } else {
            viewModel.resolveImagePaths(imagePaths) { resolvedImages = it }
        }
    }
    // Résolus ici (contexte composable) — utilisés dans des callbacks exécutés en coroutine,
    // pas pendant la composition, où `stringResource` n'est pas appelable.
    val backupCreatedTemplate = stringResource(R.string.editor_backup_created)
    val backupFailedText = stringResource(R.string.editor_backup_failed)
    val saveFailedText = stringResource(R.string.editor_save_failed)
    val backupRestoredText = stringResource(R.string.editor_restore_backup_loaded)
    val pluginRanText = stringResource(R.string.editor_plugin_ran)
    val pluginFailedText = stringResource(R.string.editor_plugin_failed)
    val noNoteForIdTemplate = stringResource(R.string.editor_no_note_for_id)
    val goToIdNotInBodyText = stringResource(R.string.editor_goto_id_not_in_body)
    val goToIdNoneText = stringResource(R.string.editor_goto_id_none)
    val imageInsertFailedText = stringResource(R.string.editor_insert_image_failed)
    val imageMissingText = stringResource(R.string.image_missing)
    val imageRenamedTemplate = stringResource(R.string.image_renamed)
    val coroutineScope = rememberCoroutineScope()

    // Référence à la vue native — déclarée ici (avant `handleBack`, qui la lit) plutôt que
    // plus bas avec le reste du câblage `AndroidView`, Kotlin n'autorisant pas la référence
    // anticipée à un `val` local pas encore déclaré dans la même fonction.
    val editorRef = remember { arrayOfNulls<FlingEditText>(1) }
    // Images affichées dans l'éditeur (réglage `editor_image_preview`), par chemin tel qu'écrit.
    val editorImagePreview by appSettings.editorImagePreview
    var imageManager by remember { mutableStateOf<Triple<Uri, String, String>?>(null) }
    val editorBitmaps = remember { HashMap<String, android.graphics.Bitmap>() }
    val editorImageUris = remember { HashMap<String, Uri>() }
    var zoomedEditorImage by remember { mutableStateOf<Pair<Uri, String>?>(null) }
    // Dernière position de sélection connue, mise à jour à chaque déplacement du curseur
    // (`selectionChangeListener` de `FlingEditText`, câblé dans le `factory` plus bas) —
    // PAS relue directement sur `editorRef[0]` au moment de sauvegarder (voir
    // `DisposableEffect` de sauvegarde du curseur plus bas) : `onRelease` de l'`AndroidView`
    // (ajouté round 44 pour un tout autre bug) met `editorRef[0]` à `null` AVANT que cet
    // effet ne s'exécute — l'ordre de composition place l'`AndroidView` après ce
    // `DisposableEffect`, et Compose désenregistre les effets dans l'ordre inverse de leur
    // composition. Bug réel confirmé par log (round 54bis) : chaque sortie de l'éditeur
    // enregistrait la position 0, quel que soit l'endroit réel du curseur. Suivre la valeur
    // en continu ici évite de dépendre de la vue native encore vivante au moment de quitter.
    val lastKnownSelection = remember { intArrayOf(0) }
    // Dernier inset IME appliqué au padding de l'éditeur — pour ne déclencher la remontée
    // du curseur (voir le bloc `update` de l'AndroidView) qu'aux variations réelles du
    // clavier, pas à chaque recomposition.
    val lastImeBottomPx = remember { intArrayOf(-1) }
    // Dernier style natif effectivement appliqué (voir `EditorNativeStyle` plus haut) —
    // évite de refaire setTextColor/typeface/setLineSpacing à chaque frappe.
    val lastNativeStyle = remember { arrayOf(EditorNativeStyle(0, 0, 0, -1, -1, 0f, "", 0f)) }

    // Toute sortie de la note (retour, suivi de lien, backlink) passe par ici : demande
    // confirmation s'il y a des modifications non enregistrées plutôt que de sauvegarder
    // silencieusement puis quitter — l'utilisateur veut être consulté, pas surpris.
    // S'il n'y a rien à enregistrer (déjà sauvegardé, ex. par l'autosave), [action]
    // s'exécute tout de suite sans rien demander.
    //
    // Resynchronise d'abord le contenu depuis le widget natif avant de lire `dirty` :
    // un retour (surtout un geste bord d'écran) ferme aussi le clavier virtuel, ce qui peut
    // déclencher la finalisation IME du mot en cours (autocorrection/prédictif) au même
    // instant — sur certains claviers/appareils, ce commit final n'a pas encore atteint le
    // `TextWatcher` -> `viewModel.updateContent` quand cette fonction s'exécute, donc `dirty`
    // lu depuis la recomposition précédente peut encore valoir `false` alors que le widget
    // porte déjà du texte non enregistré. En relisant directement `editorRef[0].text` (la
    // source de vérité immédiate, jamais en retard) et en la poussant dans le ViewModel avant
    // de trancher, on élimine cette fenêtre de course plutôt que de dépendre du timing de la
    // recomposition Compose. `viewModel.state` (pas le `state` figé en haut de la fonction)
    // pour lire la valeur tout juste mise à jour. En mode aperçu, `editorRef[0]` est nul
    // (l'AndroidView est hors composition) et le contenu du ViewModel est déjà à jour.
    fun requestLeave(action: () -> Unit) {
        editorRef[0]?.text?.toString()?.let { viewModel.updateContent(it) }
        if ((viewModel.state as? EditorState.Loaded)?.dirty == true) pendingLeaveAction = action else action()
    }
    fun handleBack() = requestLeave(onBack)
    BackHandler(onBack = ::handleBack)
    fun openZkLink(zkId: String, newTab: Boolean) {
        viewModel.resolveZkLink(zkId) { note ->
            if (note != null) {
                val target = Uri.parse(note.documentUri)
                requestLeave { if (newTab) onOpenNoteInNewTab(target, note.fileName) else onOpenNote(target, note.fileName) }
            } else {
                coroutineScope.launch { snackbarHostState.showSnackbar(String.format(noNoteForIdTemplate, zkId)) }
            }
        }
    }

    // Détecte un fichier modifié par un processus externe (pas Zettelium) à la reprise de
    // l'activité — ex. l'utilisateur bascule vers un autre outil (synchronisation, éditeur
    // de texte externe), modifie le fichier, puis revient sur Zettelium. Pas seulement au
    // moment de sauvegarder : sans modification locale, rien à perdre à recharger tout de
    // suite plutôt que d'attendre que l'utilisateur déclenche une sauvegarde.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.checkForExternalChanges()
    }

    val editorFontFamily by appSettings.editorFontFamily
    val previewFontFamily by appSettings.previewFontFamily
    val previewFontSizeSp by appSettings.previewFontSizeSp
    val previewHeadingScale by appSettings.previewHeadingScale
    val previewLineSpacing by appSettings.previewLineSpacing
    val previewMarginHorizontalDp by appSettings.previewMarginHorizontalDp
    val previewTextIndentDp by appSettings.previewTextIndentDp
    val previewHeadingSpacingDp by appSettings.previewHeadingSpacingDp
    val editorFontSizeSp by appSettings.editorFontSizeSp
    val editorMarginHorizontalDp by appSettings.editorMarginHorizontalDp
    val editorMarginVerticalDp by appSettings.editorMarginVerticalDp
    val editorLineSpacing by appSettings.editorLineSpacing
    val editorColorSchemeKey by appSettings.editorColorScheme
    val spellCheckEnabled by appSettings.spellCheckEnabled
    val keepScreenOnEnabled by appSettings.keepScreenOnEnabled

    // Palette de thème d'éditeur (PLAN.md phase 6quinquies, "voir writhdeck-android") :
    // `"material"` (sentinelle par défaut) garde le comportement historique — couleurs
    // dérivées de `MaterialTheme.colorScheme`. Une palette fixe choisie dans Réglages
    // (voir `EditorColorSchemes.kt`) prend le pas, variante sombre/claire résolue par
    // [resolveDarkTheme] (même logique que `ZetteliumTheme`, sans dupliquer le `when`).
    val useDarkEditorTheme = resolveDarkTheme(appSettings)
    // Inclut les thèmes personnalisés de l'utilisateur (round 10bis) en plus des palettes
    // portées de writhdeck-android — sinon un thème perso sélectionné ne s'appliquerait jamais
    // à l'éditeur, le lookup retombant sur la sentinelle "material". `customEditorSchemes`
    // cherché EN PREMIER : modifier les couleurs d'un thème par défaut (ex. "default") sans le
    // renommer écrit sous la MÊME clé dans `customEditorSchemes` (voir `saveCustomEditorScheme`)
    // — chercher `EDITOR_COLOR_SCHEMES` en premier aurait toujours renvoyé la palette figée
    // d'origine, masquant silencieusement toute édition (bug corrigé : ne s'affichait que si le
    // thème était dupliqué sous un nouveau nom, jamais édité en place).
    val customEditorSchemes by appSettings.customEditorSchemes
    val customColorScheme = (customEditorSchemes[editorColorSchemeKey] ?: EDITOR_COLOR_SCHEMES[editorColorSchemeKey])
        ?.takeUnless { dynamicColorsActive(appSettings) }
    val headingColor = customColorScheme?.let { android.graphics.Color.parseColor(if (useDarkEditorTheme) it.heading else it.headingAlt) }
        ?: MaterialTheme.colorScheme.primary.toArgb()
    // Alpha réduit (retour utilisateur : les commentaires txt2tags — lignes commençant par
    // % — étaient trop visibles avec onSurfaceVariant plein) : le rendu (ForegroundColorSpan)
    // se fond visuellement sur le fond de l'éditeur, donnant un gris plus estompé qu'un ton
    // fixe supplémentaire n'aurait pas mieux garanti en clair comme en sombre.
    val commentColor = customColorScheme?.let { android.graphics.Color.parseColor(if (useDarkEditorTheme) it.comment else it.commentAlt) }
        ?: MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f).toArgb()
    val markupColor = customColorScheme?.let { android.graphics.Color.parseColor(if (useDarkEditorTheme) it.markup else it.markupAlt) }
        ?: MaterialTheme.colorScheme.secondary.toArgb()
    val textColor = customColorScheme?.let { android.graphics.Color.parseColor(if (useDarkEditorTheme) it.text else it.textAlt) }
        ?: MaterialTheme.colorScheme.onSurface.toArgb()
    // `.background` (pas `.surface`) pour la sentinelle "material" : c'est la couleur de
    // fond par défaut d'un `Scaffold` (`containerColor = MaterialTheme.colorScheme.background`),
    // donc celle que `BrowserScreen` affiche déjà — avant ce round, l'éditeur restait
    // TRANSPARENT (laissait `Scaffold` peindre lui-même), donc l'écart entre `.surface` et
    // `.background` ne se voyait jamais. Peindre `.surface` explicitement (nécessaire pour que
    // les thèmes de couleurs fixes affichent réellement leur fond) a rendu l'écart visible —
    // symptôme rapporté : "l'éditeur et le navigateur n'ont plus le même thème".
    val surfaceColor = customColorScheme?.let { android.graphics.Color.parseColor(if (useDarkEditorTheme) it.background else it.backgroundAlt) }
        ?: MaterialTheme.colorScheme.background.toArgb()
    val selectionColor = customColorScheme?.let { android.graphics.Color.parseColor(if (useDarkEditorTheme) it.selection else it.selectionAlt) }
        ?: MaterialTheme.colorScheme.primary.copy(alpha = 0.4f).toArgb()
    val density = LocalDensity.current
    val marginHorizontalPx = with(density) { editorMarginHorizontalDp.dp.roundToPx() }
    val marginVerticalPx = with(density) { editorMarginVerticalDp.dp.roundToPx() }

    // Rebâtis dans le bloc `update` (pas `factory`, qui ne s'exécute qu'une fois) pour
    // fermer sur l'état courant (sélection, `spellCheckEnabled`) à chaque recomposition —
    // même mécanisme que `writhdeck-android/EditorScreen.kt` pour le menu contextuel de
    // sélection de texte (long appui), voir le rapport de recherche associé.
    val contextMenuCreateRef = remember { arrayOfNulls<(Menu) -> Unit>(1) }
    val contextMenuClickRef = remember { arrayOfNulls<(MenuItem) -> Boolean>(1) }
    val ctxH1Label = stringResource(R.string.editor_ctx_h1)
    val ctxRenameImageLabel = stringResource(R.string.editor_ctx_rename_image)
    val ctxH2Label = stringResource(R.string.editor_ctx_h2)
    val ctxH3Label = stringResource(R.string.editor_ctx_h3)
    val ctxBoldLabel = stringResource(R.string.editor_ctx_bold)
    val ctxItalicLabel = stringResource(R.string.editor_ctx_italic)
    val ctxUnderlineLabel = stringResource(R.string.editor_ctx_underline)
    val ctxStrikeLabel = stringResource(R.string.editor_ctx_strike)
    val ctxCommentLabel = stringResource(R.string.editor_ctx_comment)
    val ctxDateLabel = stringResource(R.string.editor_ctx_date)
    val ctxFollowLinkLabel = stringResource(R.string.editor_ctx_follow_link)
    val ctxFollowLinkTabLabel = stringResource(R.string.editor_ctx_follow_link_tab)
    val ctxEvalSexprLabel = stringResource(R.string.editor_ctx_eval_sexpr)
    val ctxListLabel = stringResource(R.string.editor_ctx_list)
    val ctxChecklistLabel = stringResource(R.string.editor_ctx_checklist)
    val ctxIndentLabel = stringResource(R.string.editor_ctx_indent)
    val ctxDedentLabel = stringResource(R.string.editor_ctx_dedent)
    val evalSexprErrorTemplate = stringResource(R.string.editor_eval_sexpr_error)
    val ctxSpellCheckEnableLabel = stringResource(R.string.editor_ctx_spellcheck_enable)
    val ctxSpellCheckDisableLabel = stringResource(R.string.editor_ctx_spellcheck_disable)

    // Sauvegarde de la position du curseur (round 11, "comme writhdeck-android") — à
    // chaque sortie de l'écran, quelle qu'en soit la cause (retour, navigation vers une
    // autre note, changement de config) : porté de `DisposableEffect(Unit) { onDispose
    // { vm.saveCursor(...) } }` dans writhdeck-android/EditorScreen.kt.
    DisposableEffect(Unit) {
        onDispose { viewModel.saveCursorPosition(editorRef[0]?.selectionStart ?: lastKnownSelection[0]) }
    }
    // Rouvrir cette note (au même endroit) au prochain lancement. La position est aussi
    // enregistrée à la mise en pause : l'appli fermée depuis les récentes est tuée sans que
    // `onDispose` ne s'exécute.
    LaunchedEffect(documentUri) {
        tabsStore.open(OpenTabsStore.Tab(repositoryId, documentUri.toString(), documentName))
        appSettings.setLastOpenedNote(repositoryId, documentUri.toString(), documentName)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        if (viewModel.state is EditorState.Loaded) {
            viewModel.saveCursorPosition(editorRef[0]?.selectionStart ?: lastKnownSelection[0])
        }
    }

    // Insère [text] à la position du curseur (ou à la place de la sélection) dans
    // l'éditeur, puis replace le curseur juste après — mute l'Editable directement,
    // le TextWatcher existant propage le changement vers `viewModel.updateContent`.
    fun insertAtCursor(text: String) {
        val editor = editorRef[0] ?: return
        val editable = editor.editableText ?: return
        val start = editor.selectionStart.coerceIn(0, editable.length)
        val end = editor.selectionEnd.coerceIn(0, editable.length)
        val from = minOf(start, end)
        val to = maxOf(start, end)
        editable.replace(from, to, text)
        editor.setSelection(from + text.length)
    }

    // Sélecteur d'image système (menu "Plus d'actions", "Insérer une image") : Photo Picker,
    // sans permission de stockage. Le fichier est COPIÉ dans le dépôt (voir `ImageFiles.import`).
    // [maxKb] ou [maxSide] > 0 : réduire l'image avant de l'importer.
    fun insertPicked(image: PickedImage, maxKb: Int = 0, maxSide: Int = 0) {
        coroutineScope.launch {
            val shrunk = if (maxKb > 0 || maxSide > 0) {
                withContext(Dispatchers.IO) {
                    ImageFiles.shrink(image.bytes, image.ext == "png", maxKb * 1024, maxSide)
                } ?: return@launch run { snackbarHostState.showSnackbar(imageInsertFailedText) }
            } else {
                null
            }
            val ext = if (shrunk != null && image.ext != "png") "jpg" else image.ext
            val mime = when (ext) { "png" -> "image/png"; "gif" -> "image/gif"; else -> "image/jpeg" }
            viewModel.insertImage(shrunk ?: image.bytes, image.stem, ext, mime) { syntax ->
                if (syntax != null) {
                    insertAtCursor(syntax)
                } else {
                    coroutineScope.launch { snackbarHostState.showSnackbar(imageInsertFailedText) }
                }
            }
        }
    }

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch {
            val image = withContext(Dispatchers.IO) { readPickedImage(application, uri) }
            val maxKb = appSettings.imageMaxKb.value
            when {
                image == null -> snackbarHostState.showSnackbar(imageInsertFailedText)
                maxKb > 0 && image.bytes.size > maxKb * 1024 -> bigImage = image
                else -> insertPicked(image)
            }
        }
    }

    // Applique le résultat d'une fonction de `EditorFormatting` (menu contextuel du long
    // appui) : remplace tout le texte de l'`Editable` — le `TextWatcher` existant propage
    // le changement vers `viewModel.updateContent`, pas besoin de l'appeler ici en plus.
    fun applyFormatting(result: Triple<String, Int, Int>) {
        val editor = editorRef[0] ?: return
        val editable = editor.editableText ?: return
        val (newText, newStart, newEnd) = result
        // Seule la plage modifiée est remplacée : tout le texte relayé faisait sauter l'affichage.
        val oldLen = editable.length
        var prefix = 0
        val maxPrefix = minOf(oldLen, newText.length)
        while (prefix < maxPrefix && editable[prefix] == newText[prefix]) prefix++
        var suffix = 0
        val maxSuffix = maxPrefix - prefix
        while (suffix < maxSuffix && editable[oldLen - 1 - suffix] == newText[newText.length - 1 - suffix]) suffix++
        val scrollBefore = editor.scrollY
        editable.replace(prefix, oldLen - suffix, newText, prefix, newText.length - suffix)
        editor.scrollTo(editor.scrollX, scrollBefore)
        editor.setSelection(newStart.coerceIn(0, newText.length), newEnd.coerceIn(0, newText.length))
    }

    // Navigation depuis la table des matières : curseur et titre en haut de la vue (édition),
    // ou défilement jusqu'au bloc `Heading` correspondant (aperçu).
    fun navigateToToc(index: Int) {
        showToc = false
        val entry = tocEntries.getOrNull(index) ?: return
        if (previewMode) {
            val blockIndex = headingBlockIndices.getOrNull(index) ?: return
            coroutineScope.launch { previewListState.animateScrollToItem(blockIndex) }
        } else {
            val editor = editorRef[0] ?: return
            val target = entry.charOffset.coerceIn(0, editor.text?.length ?: 0)
            // Depuis la table épinglée, un clavier fermé le reste.
            if (tocPanelShown && ViewCompat.getRootWindowInsets(editor)?.isVisible(WindowInsetsCompat.Type.ime()) != true) {
                editor.suppressIme()
            }
            editor.requestFocus()
            editor.setSelection(target)
            // Titre en haut de la vue (dans la limite du défilement).
            editor.post {
                val layout = editor.layout ?: return@post
                val visible = editor.height - editor.totalPaddingTop - editor.totalPaddingBottom
                val max = (layout.height - visible).coerceAtLeast(0)
                editor.scrollTo(editor.scrollX, layout.getLineTop(layout.getLineForOffset(target)).coerceAtMost(max))
            }
        }
    }

    // Index du titre de la section en cours.
    val currentTocIndex: () -> Int = remember(tocEntries, headingBlockIndices, previewMode) {
        {
            if (previewMode) {
                val first = previewListState.firstVisibleItemIndex
                headingBlockIndices.indexOfLast { it <= first }.coerceAtMost(tocEntries.lastIndex)
            } else {
                tocEntries.indexOfLast { it.charOffset <= tocCursor }
            }
        }
    }

    // "Aller à l'ID Zettelkasten" (menu "Plus d'actions") : place le curseur sur la première
    // occurrence de l'ID PROPRE de la note dans le corps du texte (jamais appelable en mode
    // aperçu, `editorRef[0]` y est nul — même condition de visibilité que rechercher/insérer
    // ID/lien). Voir `EditorViewModel.goToId`/`GoToIdResult`.
    fun goToId() {
        viewModel.goToId { result ->
            when (result) {
                is EditorViewModel.GoToIdResult.Found -> {
                    val editor = editorRef[0] ?: return@goToId
                    editor.requestFocus()
                    editor.setSelection(result.start, result.end)
                    // `setSelection` seul ne fait pas défiler la vue.
                    editor.post { editor.bringPointIntoView(result.start) }
                }
                EditorViewModel.GoToIdResult.NotInBody -> {
                    coroutineScope.launch { snackbarHostState.showSnackbar(goToIdNotInBodyText) }
                }
                EditorViewModel.GoToIdResult.NoId -> {
                    coroutineScope.launch { snackbarHostState.showSnackbar(goToIdNoneText) }
                }
            }
        }
    }

    // --- Recherche dans le texte en cours d'édition -------------------------
    // Contrairement à zettelium-web (overlay `<pre>`, toutes les
    // correspondances surlignées via des spans `hl-search`), le
    // `FlingEditText` natif affiche déjà sa propre sélection en surbrillance
    // (`setHighlightColor`) — `jumpToMatch` se contente donc de déplacer la
    // sélection sur la correspondance courante. Correction : `EditText.setSelection`
    // ne fait PAS défiler tout seul jusqu'à la rendre visible (affirmation erronée
    // de ce commentaire jusqu'ici — bug réel rapporté) ; un
    // `bringPointIntoView` explicite est nécessaire.

    fun currentEditorText(): String =
        editorRef[0]?.text?.toString() ?: (viewModel.state as? EditorState.Loaded)?.content ?: ""

    // `focusEditor` : par défaut `false` — ne PAS voler le focus au champ de
    // recherche. `runSearch` appelle `jumpToMatch` à CHAQUE frappe
    // (`onQueryChange`) ; un `requestFocus()` inconditionnel sur l'éditeur ici
    // déplaçait le focus texte du composable Compose (`OutlinedTextField`) vers
    // la vue native (`FlingEditText`) après chaque lettre tapée — un
    // changement de cible pour l'IME, qui fermait le clavier virtuel au lieu
    // de continuer à afficher les suggestions pour la frappe suivante (bug
    // remonté). `EditText.setSelection` fait déjà défiler jusqu'à rendre la
    // correspondance visible sans avoir besoin du focus. Seul le saut initial
    // depuis une recherche de CONTENU (`LaunchedEffect(Unit)` plus bas, pas de
    // frappe en cours dans le champ de recherche à ce moment-là) demande
    // explicitement le focus.
    fun jumpToMatch(index: Int, focusEditor: Boolean = false) {
        val editor = editorRef[0] ?: return
        val matches = searchMatches
        if (index !in matches.indices) return
        searchMatchIndex = index
        val start = matches[index]
        if (focusEditor) editor.requestFocus()
        editor.setSelection(start, (start + searchQuery.length).coerceAtMost(editor.text?.length ?: start))
        editor.post { editor.bringPointIntoView(start) }
    }

    fun runSearch(query: String, focusEditor: Boolean = false) {
        searchQuery = query
        searchMatches = EditorSearch.findMatches(currentEditorText(), query)
        searchMatchIndex = -1
        if (searchMatches.isNotEmpty()) jumpToMatch(0, focusEditor)
    }

    fun searchNext() {
        if (searchMatches.isEmpty()) return
        jumpToMatch((searchMatchIndex + 1).mod(searchMatches.size))
    }

    fun searchPrev() {
        if (searchMatches.isEmpty()) return
        jumpToMatch((searchMatchIndex - 1).mod(searchMatches.size))
    }

    fun openSearch() {
        showSearch = true
        if (searchQuery.isNotEmpty()) runSearch(searchQuery)
    }

    fun closeSearch() {
        showSearch = false
        searchQuery = ""
        searchMatches = emptyList()
        searchMatchIndex = -1
    }

    // Teinte la barre d'appli avec le thème de couleurs actif de l'éditeur (retour
    // utilisateur : "il faut que ça reste cohérent avec la bande du haut") — même
    // mécanisme que la couleur d'identification de dépôt dans `BrowserScreen`
    // (`TopAppBarDefaults.centerAlignedTopAppBarColors`), mais couleurs directement
    // tirées du schéma actif plutôt que d'un calcul de contraste noir/blanc générique :
    // le schéma a déjà sa propre paire fond/texte pensée pour aller ensemble. Sentinelle
    // "material" (`customColorScheme == null`) : couleurs par défaut du thème Material3
    // de l'appli — déjà cohérentes avec le reste de l'UI, rien à teinter.
    val editorTopBarColors = if (customColorScheme != null) {
        TopAppBarDefaults.centerAlignedTopAppBarColors(
            containerColor = Color(surfaceColor),
            titleContentColor = Color(textColor),
            navigationIconContentColor = Color(textColor),
            actionIconContentColor = Color(textColor),
        )
    } else {
        TopAppBarDefaults.centerAlignedTopAppBarColors()
    }

    Scaffold(
        topBar = {
            Column {
            CenterAlignedTopAppBar(
                title = { Text(documentName) },
                colors = editorTopBarColors,
                navigationIcon = {
                    IconButton(onClick = ::handleBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    val loaded = state as? EditorState.Loaded
                    if (tabsEnabled && tabsStore.tabs.isNotEmpty()) {
                        IconButton(onClick = { editorRef[0]?.suppressIme(); showTabList = true }) {
                            BadgedBox(badge = {
                                Badge(
                                    containerColor = LocalContentColor.current,
                                    contentColor = if (customColorScheme != null) Color(surfaceColor) else MaterialTheme.colorScheme.surface,
                                ) { Text(tabsStore.tabs.size.toString()) }
                            }) {
                                Icon(Icons.Filled.Tab, contentDescription = stringResource(R.string.editor_tabs_desc))
                            }
                        }
                    }
                    if (loaded != null) {
                        IconButton(
                            enabled = tocPinned || tocEntries.isNotEmpty(),
                            onClick = { if (tocPinned) tocHidden = !tocHidden else showToc = true },
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Toc, contentDescription = stringResource(R.string.editor_toc_desc))
                        }
                        IconButton(onClick = { showBacklinks = true }) {
                            val count = viewModel.backlinks.size
                            if (count > 0) {
                                BadgedBox(badge = { Badge { Text(count.toString()) } }) {
                                    Icon(Icons.Filled.Link, contentDescription = stringResource(R.string.editor_backlinks_desc))
                                }
                            } else {
                                Icon(Icons.Filled.Link, contentDescription = stringResource(R.string.editor_backlinks_desc))
                            }
                        }
                        IconButton(onClick = {
                            // La recherche opère sur le FlingEditText, absent de la composition
                            // en aperçu (voir plus bas) — la fermer plutôt que de la laisser
                            // ouverte sans texte auquel s'appliquer.
                            if (!previewMode) {
                                closeSearch()
                                editorRef[0]?.suppressIme()
                                rootView.hideKeyboard()
                            }
                            appSettings.setPreviewModeEnabled(!previewMode)
                        }) {
                            Icon(
                                if (previewMode) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = stringResource(if (previewMode) R.string.editor_edit_desc else R.string.editor_preview_desc),
                            )
                        }
                    }
                    // Simple indicateur (pas un bouton) : la note actuellement ouverte est
                    // chiffrée façon QOwnNotes — voir `NoteCrypto`. Les actions
                    // chiffrer/déchiffrer vivent dans le menu "Plus d'actions" plus bas.
                    if (loaded?.isEncrypted == true) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = stringResource(R.string.editor_encrypted_indicator_desc),
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                    IconButton(
                        enabled = loaded?.dirty == true && loaded.saving.not(),
                        onClick = {
                            viewModel.save { succeeded ->
                                if (!succeeded) {
                                    coroutineScope.launch { snackbarHostState.showSnackbar(saveFailedText) }
                                }
                            }
                        },
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = stringResource(R.string.editor_save_desc))
                    }
                    if (loaded != null) {
                        IconButton(onClick = {
                            // Pas de clavier dans le menu (ni dans les feuilles qui en sortent) :
                            // il ne revient qu'à un nouveau toucher dans l'éditeur.
                            editorRef[0]?.suppressIme()
                            overflowPage = null
                            showOverflowMenu = true
                        }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.editor_more_actions_desc))
                        }
                        // Insertion d'ID/lien Zettelkasten déplacées ici (au lieu d'icônes dédiées) pour
                        // faire de la place à la table des matières dans la barre d'appli, déjà chargée —
                        // ce sont des actions moins fréquentes que naviguer/prévisualiser/enregistrer.
                        DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                            if (overflowPage == "zettelkasten") {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.settings_zettelkasten_header), style = MaterialTheme.typography.titleSmall) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null) },
                                    onClick = { overflowPage = null },
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_insert_id_desc)) },
                                    leadingIcon = { Icon(Icons.Filled._123, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        insertAtCursor(ZettelkastenLinks.generateId(format = appSettings.idGenerationFormat.value))
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_insert_link_desc)) },
                                    leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.loadLinkableNotes { notes ->
                                            linkPickerNotes = notes
                                            showLinkPicker = true
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_goto_id)) },
                                    leadingIcon = { Icon(Icons.Filled.GpsFixed, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        goToId()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_insert_tag)) },
                                    leadingIcon = { Icon(Icons.Filled.Numbers, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.loadTagCounts { tagPickerTags = it }
                                    },
                                )
                            } else if (overflowPage == "maintenance") {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_maintenance), style = MaterialTheme.typography.titleSmall) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null) },
                                    onClick = { overflowPage = null },
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.browser_rename_note)) },
                                    leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showRenameDialog = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_note_info)) },
                                    leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.noteInfo { size, mtime -> noteInfo = size to mtime }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_delete_note)) },
                                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showDeleteDialog = true
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.image_manager_menu_note)) },
                                    leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.imageManagerInfo { tree, folder, path -> imageManager = Triple(tree, folder, path) }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_create_backup)) },
                                    leadingIcon = { Icon(Icons.Filled.History, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.createBackup { name ->
                                            coroutineScope.launch {
                                                snackbarHostState.showSnackbar(
                                                    if (name != null) String.format(backupCreatedTemplate, name) else backupFailedText,
                                                )
                                            }
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_restore_backup)) },
                                    leadingIcon = { Icon(Icons.Filled.Restore, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.loadBackups { backups ->
                                            availableBackups = backups
                                            showBackupRestore = true
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(if (viewModel.isFavorite) R.string.browser_unfavorite_note else R.string.browser_favorite_note)) },
                                    leadingIcon = {
                                        Icon(if (viewModel.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder, contentDescription = null)
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.toggleFavorite()
                                    },
                                )
                                // Chiffrement façon QOwnNotes (voir `NoteCrypto`) - l'action
                                // proposée dépend de l'état courant de la note (jamais les deux
                                // en même temps).
                                if (loaded?.isEncrypted == false) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.editor_encrypt_note)) },
                                        leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            showEncryptDialog = true
                                        },
                                    )
                                }
                                if (loaded?.isEncrypted == true) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.editor_decrypt_note)) },
                                        leadingIcon = { Icon(Icons.Filled.LockOpen, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            showDecryptConfirm = true
                                        },
                                    )
                                }
                            } else {
                                if (!previewMode) {
                                    // Annuler/rétablir dédiés (demande explicite) - placés en tête,
                                    // ce sont les actions d'édition les plus fondamentales. Grisés
                                    // (pas masqués) quand il n'y a rien à défaire/refaire, comme
                                    // "Enregistrer" plus haut dans la barre d'appli.
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.editor_undo)) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null) },
                                        enabled = viewModel.canUndo,
                                        onClick = {
                                            showOverflowMenu = false
                                            viewModel.undo()
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.editor_redo)) },
                                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = null) },
                                        enabled = viewModel.canRedo,
                                        onClick = {
                                            showOverflowMenu = false
                                            viewModel.redo()
                                        },
                                    )
                                }
                                // Recherche disponible aussi en aperçu : repasse alors en édition (la
                                // recherche opère sur l'éditeur natif) puis ouvre la barre.
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_search_desc)) },
                                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        if (previewMode) appSettings.setPreviewModeEnabled(false)
                                        openSearch()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_open_graph)) },
                                    leadingIcon = { Icon(Icons.Filled.Hub, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenGraph()
                                    },
                                )
                                if (!previewMode) {
                                    SubMenuEntry(R.string.settings_zettelkasten_header, Icons.Filled.Numbers) { overflowPage = "zettelkasten" }
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.editor_insert_image_desc)) },
                                        leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null) },
                                        onClick = {
                                            showOverflowMenu = false
                                            imagePickerLauncher.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                            )
                                        },
                                    )
                                }
                                // Sépare les actions d'édition (haut) de celles de la note (favori, renommer...).
                                HorizontalDivider()
                                // Greffons JS (voir ~/src/zettelium/zettelium-plugins/CLAUDE.md,
                                // première version) - exécute un script du sous-dossier
                                // "plugins" du dépôt sur le contenu actuel de la note.
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_plugins)) },
                                    leadingIcon = { Icon(Icons.Filled.Build, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        viewModel.loadPlugins { plugins ->
                                            availablePlugins = plugins
                                            showPluginRun = true
                                        }
                                    },
                                )
                                SubMenuEntry(R.string.editor_maintenance, Icons.Filled.Handyman) { overflowPage = "maintenance" }
                                // Reflète/écrit le même réglage global qu'Réglages > Éditeur
                                // (AppSettings.keepScreenOnEnabled) - pas un état par note,
                                // simple raccourci pour l'activer/désactiver sans quitter la
                                // fiche en cours (demande explicite).
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_keep_screen_on)) },
                                    leadingIcon = {
                                        Icon(
                                            if (keepScreenOnEnabled) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = {
                                        showOverflowMenu = false
                                        appSettings.setKeepScreenOnEnabled(!keepScreenOnEnabled)
                                    },
                                )
                                // Réglages accessibles depuis n'importe quelle fiche (retour
                                // utilisateur), pas seulement depuis l'écran d'accueil. Simple
                                // empilement de l'écran Réglages - l'éditeur reste dans la pile,
                                // son ViewModel (et donc un éventuel contenu non enregistré)
                                // survit à l'aller-retour, pas de garde-fou nécessaire.
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.settings_title)) },
                                    leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenSettings()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.help_title)) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        onOpenHelp()
                                    },
                                )
                            }
                        }
                    }
                },
            )
            PluginTimerBar(onInsert = { if (!previewMode) insertAtCursor(it) })
            if (showSearch) {
                EditorSearchBar(
                    query = searchQuery,
                    matchCount = searchMatches.size,
                    matchIndex = searchMatchIndex,
                    focusRequester = searchFocusRequester,
                    onQueryChange = ::runSearch,
                    onNext = ::searchNext,
                    onPrev = ::searchPrev,
                    onClose = ::closeSearch,
                )
            }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (tabsEnabled && tabsStore.tabs.isNotEmpty() && !imeVisible) {
                EditorTabBar(
                    tabs = tabsStore.tabs,
                    activeUri = documentUri.toString(),
                    onSelect = { tab -> requestLeave { onSwitchTab(tab) } },
                    onNew = { requestLeave { onBack() } },
                    onClose = { tab ->
                        if (tab.documentUri == documentUri.toString()) requestLeave { onCloseTab(tab) } else onCloseTab(tab)
                    },
                    onCloseOthers = { tab ->
                        if (tab.documentUri == documentUri.toString()) tabsStore.closeOthers(tab.documentUri)
                        else requestLeave { tabsStore.closeOthers(tab.documentUri); onSwitchTab(tab) }
                    },
                )
            }
        },
    ) { padding ->
        when (state) {
            is EditorState.Loading -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    verticalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.padding(24.dp))
                }
            }

            is EditorState.Unavailable -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(stringResource(R.string.editor_unavailable))
                }
            }

            // Note chiffrée façon QOwnNotes détectée à l'ouverture (voir `NoteCrypto`) : le
            // contenu n'est pas encore déchiffré, `NotePasswordDialog` (plus bas) demande le
            // mot de passe par-dessus cet écran vide.
            is EditorState.PasswordRequired -> {
                Column(modifier = Modifier.fillMaxSize().padding(padding)) {}
            }

            is EditorState.Loaded -> {
                // Coloration syntaxique — recalculée hors thread principal avec un
                // debounce de 300 ms pour ne pas bloquer la frappe sur de gros fichiers
                // (technique reprise de writhdeck-android, voir SyntaxHighlighting.kt).
                // `previewMode` fait partie des clés : basculer en aperçu dispose l'AndroidView
                // (le early-return juste en dessous saute l'AndroidView), donc revenir en édition
                // recrée un `FlingEditText` neuf sans aucun span — sans cette clé, l'effet ne
                // se relance pas juste parce qu'on revient en édition (contenu/couleurs
                // inchangés), et la coloration restait vide jusqu'à la prochaine frappe.
                LaunchedEffect(state.content, headingColor, commentColor, markupColor, previewMode, markdown, customKey, editorImagePreview, editorLineSpacing, tocPanelShown) {
                    val snapshot = state.content
                    delay(300)
                    if ((viewModel.state as? EditorState.Loaded)?.content != snapshot) return@LaunchedEffect
                    val spans = withContext(Dispatchers.Default) {
                        computeSyntaxSpans(snapshot, headingColor, commentColor, markupColor, markdown)
                    }
                    editorRef[0]?.editableText?.let { applySyntaxSpansToEditable(it, spans) }
                    // Images sous leur ligne : chargées une fois par chemin, puis posées en spans.
                    val paths = if (editorImagePreview && !previewMode) {
                        withContext(Dispatchers.Default) { Attachments.imageLines(snapshot).mapTo(HashSet()) { it.path } }
                    } else {
                        emptySet()
                    }
                    val missing = paths - editorImageUris.keys
                    if (missing.isNotEmpty()) {
                        val uris = kotlin.coroutines.suspendCoroutine { cont -> viewModel.resolveImagePaths(missing) { cont.resumeWith(Result.success(it)) } }
                        for ((path, uri) in uris) {
                            val bitmap = withContext(Dispatchers.IO) { ImageFiles.decode(application, uri, EDITOR_IMAGE_DECODE_SIDE) } ?: continue
                            editorImageUris[path] = uri
                            editorBitmaps[path] = bitmap
                        }
                    }
                    val editor = editorRef[0] ?: return@LaunchedEffect
                    val editable = editor.editableText ?: return@LaunchedEffect
                    val shown = if (paths.isEmpty()) emptyMap() else editorBitmaps.filterKeys { it in paths }
                    if (shown.isEmpty() && editable.getSpans(0, editable.length, EditorImageSpan::class.java).isEmpty()) return@LaunchedEffect
                    if (editable.toString() != snapshot) return@LaunchedEffect
                    applyEditorImageSpans(
                        editable, shown,
                        maxWidthPx = editor.width - editor.totalPaddingLeft - editor.totalPaddingRight,
                        maxHeightPx = (240 * editor.resources.displayMetrics.density).toInt(),
                        gapPx = (4 * editor.resources.displayMetrics.density).toInt(),
                        spacing = editorLineSpacing,
                    )
                }

                // Résultat de recherche de CONTENU cliqué depuis SearchScreen : ouvre la
                // recherche déjà pré-remplie et saute à la première occurrence. `LaunchedEffect
                // (Unit)` : ne doit s'exécuter qu'une fois pour la durée de vie de cette
                // composition du bloc Loaded, pas à chaque frappe (qui réassigne `state`,
                // provoquant une recomposition de tout ce bloc `when`).
                LaunchedEffect(Unit) {
                    if (!initialSearchQuery.isNullOrEmpty()) {
                        showSearch = true
                        runSearch(initialSearchQuery, focusEditor = true)
                    }
                }

                if (previewMode) {
                    // Aperçu teinté avec le thème de couleurs actif de l'éditeur (retour
                    // utilisateur : "garder le même thème que lors de l'édition") — mêmes
                    // couleurs que le `FlingEditText` ci-dessous. `null` (sentinelle "material") :
                    // couleurs Material par défaut, déjà cohérentes avec l'édition.
                    val previewTheme = customColorScheme?.let {
                        PreviewTheme(
                            background = Color(surfaceColor),
                            text = Color(textColor),
                            heading = Color(headingColor),
                            link = Color(markupColor),
                            comment = Color(commentColor),
                            codeBackground = Color(selectionColor),
                            tableBorder = Color(commentColor),
                        )
                    }
                    // `imePadding()` : contrairement à l'éditeur (`AndroidView` natif, calcul
                    // manuel de l'inset IME, voir plus bas), l'aperçu est du Compose pur — le
                    // modifier dédié suffit (même technique que `SettingsScreen`, round 10bis).
                    // Nécessaire car le clavier virtuel peut rester ouvert en basculant de
                    // l'édition vers l'aperçu (le focus du champ précédent n'est pas
                    // explicitement retiré) et cachait alors le bas du texte sans qu'aucun
                    // padding ne compense, contrairement au Scaffold qui ne redimensionne que
                    // pour les barres système, jamais pour l'IME.
                    Row(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                    PreviewContent(
                        blocks,
                        theme = previewTheme,
                        style = PreviewStyle(previewFontFamily, previewFontSizeSp, previewHeadingScale, previewLineSpacing, previewMarginHorizontalDp, previewTextIndentDp, previewHeadingSpacingDp),
                        onOpenZkLink = { zkId ->
                            viewModel.resolveZkLink(zkId) { note ->
                                if (note != null) {
                                    requestLeave { onOpenNote(Uri.parse(note.documentUri), note.fileName) }
                                } else {
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(String.format(noNoteForIdTemplate, zkId))
                                    }
                                }
                            }
                        },
                        // `#tag` cliqué (demande explicite) : liste toutes les autres notes
                        // portant ce même tag, via l'écran de recherche existant en mode #Tag
                        // (pas un écran dédié) — `requestLeave` comme pour un lien Zettelkasten,
                        // on quitte réellement cette note.
                        onOpenTag = { tag -> requestLeave { onOpenTagSearch(tag) } },
                        onLongPressZkLink = if (tabsEnabled) { zkId -> pendingLinkChoice = zkId } else null,
                        linkTitles = linkTitles,
                        modifier = Modifier.fillMaxSize(),
                        listState = previewListState,
                        resolvedImages = resolvedImages,
                        checklistIndices = checklistIndices,
                        onToggleChecklistItem = { index -> viewModel.toggleChecklistItem(index) },
                    )
                    }
                    if (tocPanelShown) {
                        PinnedTocPanel(
                            tocEntries, currentTocIndex, ::navigateToToc, { appSettings.setTocPinned(false) },
                            textColor = if (customColorScheme != null) Color(textColor) else MaterialTheme.colorScheme.onSurface,
                            highlightColor = if (customColorScheme != null) Color(selectionColor) else MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.width(tocPanelWidth).fillMaxHeight(),
                        )
                    }
                    }
                    return@Scaffold
                }

                // Espace virtuel pour le clavier : Scaffold ne redimensionne son contenu que par
                // les barres système (status/nav), jamais par l'IME — sans ce padding
                // supplémentaire, le clavier recouvre le bas du texte et la dernière ligne
                // devient inatteignable au scroll. Repris de writhdeck-android (EditorScreen.kt) :
                // la différence entre la hauteur réelle du clavier et l'inset déjà appliqué par
                // Scaffold est ajoutée en padding bas sur l'EditText. Lu ici (contexte
                // composable) et capturé par la lambda `update`, qui elle ne l'est pas.
                //
                // `WindowInsets.ime` anime à chaque frame pendant l'ouverture/la fermeture du
                // clavier. Le lire directement ici (`.getBottom()`, comme avant) recompose tout
                // ce composable — et redéclenche le bloc `update` de l'AndroidView plus bas, qui
                // réapplique alors ses `setPadding`/couleurs/police natifs — à CHAQUE frame de
                // cette animation (~20-30 fois par transition), d'où le clavier virtuel ressenti
                // comme saccadé, surtout sur un gros fichier. `snapshotFlow` lit la valeur depuis
                // une coroutine plutôt que la composition ; seule l'émission finale du
                // `.debounce(120)` (une fois l'animation stabilisée 120 ms) met à jour
                // `settledImeBottomPx` — une seule recomposition/`setPadding` par transition au
                // lieu d'une par frame. Porté de writhdeck-android (EditorScreen.kt).
                val imeInsets = WindowInsets.ime
                var settledImeBottomPx by remember { mutableIntStateOf(imeInsets.getBottom(density)) }
                LaunchedEffect(imeInsets, density) {
                    snapshotFlow { imeInsets.getBottom(density) }
                        .debounce(120)
                        .collect { settledImeBottomPx = it }
                }
                val scaffoldBottomPx = with(density) { padding.calculateBottomPadding().roundToPx() }
                val extraBottomPx = (settledImeBottomPx - scaffoldBottomPx).coerceAtLeast(0)

                // Barre d'outils : le Column suit le clavier (imePadding) et l'éditeur natif n'ajoute plus de marge basse.
                val toolbarOn by appSettings.editorToolbar
                Row(
                    Modifier.fillMaxSize().padding(padding)
                        .then(if (toolbarOn) Modifier.consumeWindowInsets(padding).imePadding() else Modifier),
                ) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                AndroidView(
                    modifier = if (toolbarOn) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxSize(),
                    factory = { ctx ->
                        // Nouvelle vue (ex. retour d'aperçu à l'édition) : `lastNativeStyle`/
                        // `lastImeBottomPx` survivent à la vue précédente, donc `update` croirait
                        // le style déjà appliqué et laisserait la couleur de texte par défaut.
                        lastNativeStyle[0] = EditorNativeStyle(0, 0, 0, -1, -1, 0f, "", 0f)
                        lastImeBottomPx[0] = -1
                        FlingEditText(ctx).apply {
                            inputType = BASE_EDITOR_INPUT_TYPE
                            imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN
                            showSoftInputOnFocus = !hasPhysicalKeyboard(ctx)
                            gravity = Gravity.TOP or Gravity.START
                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                            isSingleLine = false
                            setHorizontallyScrolling(false)
                            setPadding(marginHorizontalPx, marginVerticalPx, marginHorizontalPx, marginVerticalPx)
                            typeface = CustomFonts.typeface(ctx, editorFontFamily)
                            textSize = editorFontSizeSp.toFloat()
                            setBlockCursor(false, textColor, surfaceColor)
                            // Très gros texte : Android bâtit la mise en page au premier `onPreDraw`, AVANT que
                            // Compose ait mesuré cette vue (largeur 0, donc des dizaines de milliers de lignes),
                            // puis la refait à la bonne largeur (ANR de 6 s sur 560 Ko). On donne donc tout de
                            // suite la largeur de l'écran : la mise en page n'est bâtie qu'une fois.
                            if (state.content.length > SYNC_SPANS_MAX_CHARS) layout(0, 0, ctx.resources.displayMetrics.widthPixels - if (tocPanelShown) with(density) { tocPanelWidth.roundToPx() } else 0, 0)
                            setText(state.content)
                            // Styles tout de suite (pas après le debounce de 300 ms de la frappe) : sinon le
                            // texte s'affiche brut un instant à chaque ouverture/changement d'onglet. Limité
                            // aux notes de taille raisonnable pour ne pas bloquer le fil principal.
                            if (state.content.length <= SYNC_SPANS_MAX_CHARS) {
                                editableText?.let { applySyntaxSpansToEditable(it, computeSyntaxSpans(state.content, headingColor, commentColor, markupColor, appSettings.markdownPreferred)) }
                            }
                            // Restaure la position du curseur connue pour cette note (round 11),
                            // sinon retombe sur la fin du contenu (comportement historique).
                            val restoredCursor = viewModel.initialCursorOffset?.coerceIn(0, state.content.length)
                            setSelection(restoredCursor ?: state.content.length)
                            lastKnownSelection[0] = restoredCursor ?: state.content.length
                            tocCursor = lastKnownSelection[0]
                            // Tient `lastKnownSelection` à jour à chaque déplacement — voir sa
                            // déclaration plus haut pour pourquoi `editorRef[0]?.selectionStart`
                            // seul n'est pas fiable à la fermeture de l'éditeur.
                            selectionChangeListener = {
                                lastKnownSelection[0] = selectionStart
                                tocCursor = selectionStart
                            }
                            imageTapListener = { span ->
                                zoomedEditorImage = editorImageUris[span.path]?.let { it to Attachments.decode(span.path).substringAfterLast('/') }
                            }
                            pluginShortcutListener = {
                                viewModel.loadPlugins { plugins ->
                                    availablePlugins = plugins
                                    showPluginRun = true
                                }
                            }
                            tag = documentUri.toString()

                            // Menu contextuel du long appui / sélection (PLAN.md phase 6quinquies,
                            // "voir writhdeck-android") : callback natif `ActionMode`, pas une
                            // barre/popup custom — s'ajoute au menu système Couper/Copier/Coller
                            // plutôt que de le remplacer. `contextMenuCreateRef`/`contextMenuClickRef`
                            // sont rebâtis à chaque recomposition (bloc `update`) pour fermer sur
                            // l'état courant ; ce callback ne fait que déléguer.
                            val menuCallback = object : ActionMode.Callback {
                                override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean {
                                    contextMenuCreateRef[0]?.invoke(menu)
                                    moveShareLast(menu)
                                    return true
                                }
                                override fun onPrepareActionMode(mode: ActionMode, menu: Menu) = false
                                override fun onActionItemClicked(mode: ActionMode, item: MenuItem): Boolean {
                                    val handled = contextMenuClickRef[0]?.invoke(item) ?: false
                                    if (handled) mode.finish()
                                    return handled
                                }
                                override fun onDestroyActionMode(mode: ActionMode) {}
                            }
                            customSelectionActionModeCallback = menuCallback
                            customInsertionActionModeCallback = menuCallback

                            // Continuation auto de liste (round "listes") : position du curseur
                            // juste après un "\n" fraîchement inséré, capturée dans
                            // `onTextChanged` (seul point qui distingue une frappe Entrée
                            // ISOLÉE — `before == 0 && count == 1` sur un simple "\n" — d'un
                            // collage multi-lignes ou de toute autre modification) et consommée
                            // dans `afterTextChanged`. Local à cette fermeture (durée de vie de
                            // la vue, pas de la composition) : pas besoin de `remember`.
                            var pendingNewlineCursor: Int? = null
                            addTextChangedListener(object : TextWatcher {
                                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                                    pendingNewlineCursor = if (before == 0 && count == 1 && s?.getOrNull(start) == '\n') {
                                        start + 1
                                    } else {
                                        null
                                    }
                                }
                                override fun afterTextChanged(s: Editable?) {
                                    if (s == null) return
                                    val continuationCursor = pendingNewlineCursor
                                    pendingNewlineCursor = null
                                    if (continuationCursor != null) {
                                        val result = EditorFormatting.continueListOnNewline(s.toString(), continuationCursor)
                                        if (result != null) {
                                            val (newText, newCursor) = result
                                            // Remplace tout le texte (pas un simple `insert` : la
                                            // continuation peut aussi RETIRER le marqueur de la
                                            // ligne précédente, sortie de liste sur item vide).
                                            // Redéclenche ce `TextWatcher` en réentrance, mais sans
                                            // "\n" isolé détecté cette fois (`pendingNewlineCursor`
                                            // déjà remis à `null` juste au-dessus) — l'appel
                                            // réentrant fait donc le `updateContent` normal pour
                                            // nous, pas de boucle ni de double entrée.
                                            s.replace(0, s.length, newText)
                                            setSelection(newCursor.coerceIn(0, newText.length))
                                            post { bringPointIntoView(selectionStart.coerceAtLeast(0)) }
                                            return
                                        }
                                    }
                                    viewModel.updateContent(s.toString())
                                    // Remonte le curseur au-dessus du clavier après CHAQUE frappe
                                    // (pas seulement à l'apparition/variation du clavier, voir le
                                    // bloc `update` plus bas) — retour utilisateur : aller à la
                                    // ligne alors que le clavier est déjà ouvert à une hauteur
                                    // stable laissait la nouvelle ligne cachée dessous, car
                                    // `extraBottomPx` ne changeait pas dans ce cas (le padding
                                    // était déjà posé) et rien d'autre ne redéclenchait
                                    // `bringPointIntoView`. `post` : après que le nouveau texte a
                                    // été pris en compte par la disposition. No-op si le curseur
                                    // est déjà visible.
                                    post { bringPointIntoView(selectionStart.coerceAtLeast(0)) }
                                }
                            })
                        }.also { editorRef[0] = it }
                    },
                    update = { editText ->
                        editText.showSoftInputOnFocus = !editText.imeSuppressed && !hasPhysicalKeyboard(editText.context)
                        // Style natif (couleurs/police/interligne) : `setTextColor`/`typeface =`/
                        // `setLineSpacing` forcent un relayout de l'EditText — les réappliquer
                        // sans condition à CHAQUE recomposition de ce bloc (qui se relance à
                        // CHAQUE frappe, `state` étant réassigné par `updateContent`, voir plus
                        // haut) ralentissait visiblement la frappe sur un gros fichier. Comparés
                        // à `lastNativeStyle` (voir sa définition) pour ne les réappliquer qu'aux
                        // vrais changements — porté de writhdeck-android (`EditorStyle`/
                        // `lastStyle`). Réglages police : PLAN.md phase 6bis, suivent un
                        // changement fait dans Réglages pendant que l'éditeur reste en
                        // arrière-plan (retour sur l'écran après modification).
                        val newNativeStyle = EditorNativeStyle(
                            textColor, surfaceColor, selectionColor,
                            marginHorizontalPx, marginVerticalPx, editorLineSpacing, editorFontFamily, editorFontSizeSp.toFloat()
                        )
                        val nativeStyleChanged = lastNativeStyle[0] != newNativeStyle
                        if (nativeStyleChanged) {
                            editText.setTextColor(textColor)
                            editText.setBackgroundColor(surfaceColor)
                            editText.setHighlightColor(selectionColor)
                            if (newNativeStyle.fontFamily != lastNativeStyle[0].fontFamily) {
                                editText.typeface = CustomFonts.typeface(editText.context, editorFontFamily)
                            }
                            editText.textSize = editorFontSizeSp.toFloat()
                            editText.setLineSpacing(0f, editorLineSpacing)
                            lastNativeStyle[0] = newNativeStyle
                        }
                        // `setPadding` : réappliqué si le style de base a changé (marges) OU si
                        // l'inset clavier stabilisé (`extraBottomPx`, voir `settledImeBottomPx`
                        // plus haut) a changé — jamais à chaque frappe.
                        if (nativeStyleChanged || lastImeBottomPx[0] != extraBottomPx) {
                            editText.setPadding(marginHorizontalPx, marginVerticalPx, marginHorizontalPx, marginVerticalPx + if (toolbarOn) 0 else extraBottomPx)
                        }
                        // Remonte le curseur au-dessus du clavier quand celui-ci surgit (retour
                        // utilisateur : taper dans la partie basse de l'écran laissait le curseur
                        // caché sous le clavier, il fallait faire défiler à la main). Le padding
                        // IME ci-dessus rend le bas du texte *atteignable* au scroll mais ne
                        // déclenche aucun défilement par lui-même : la vue garde la même taille
                        // (Scaffold ne se redimensionne pas par l'IME), seule sa zone utile
                        // rétrécit, donc rien n'invite l'EditText à ramener le curseur en vue.
                        // `bringPointIntoView` calcule la zone visible hors padding (donc
                        // au-dessus du clavier) et ne fait rien si l'offset y est déjà — appelé
                        // à chaque variation de l'inset IME (l'animation d'apparition du clavier
                        // en produit plusieurs, la dernière avec la hauteur finale, désormais
                        // débounçée — voir `settledImeBottomPx`). `post` : après que le nouveau
                        // padding a été pris en compte par la vue.
                        if (lastImeBottomPx[0] != extraBottomPx) {
                            lastImeBottomPx[0] = extraBottomPx
                            if (extraBottomPx > 0 && editText.isFocused) {
                                editText.post {
                                    editText.bringPointIntoView(editText.selectionStart.coerceAtLeast(0))
                                }
                            }
                        }
                        // Correcteur orthographique (bascule depuis le menu contextuel) : simple
                        // drapeau `inputType`, pas la session `SpellCheckerSession` custom scopée au
                        // viewport de writhdeck-android — non demandé ici, et le correcteur natif
                        // d'Android souligne déjà le texte tapé/retouché correctement ; seule
                        // limite acceptée : un texte chargé via `setText()` sans y retoucher ne se
                        // fait souligner qu'après un premier édit sur chaque mot concerné.
                        //
                        // Réappliqué seulement si la valeur change réellement (retour utilisateur :
                        // la bande de suggestions/corrections au-dessus du clavier restait
                        // systématiquement vide, contrairement à d'autres éditeurs comme Markor).
                        // `update` se relance à CHAQUE frappe (`state` réassigné par
                        // `updateContent`, lu en haut de ce composable, provoque une recomposition
                        // complète) — réaffecter `inputType` sans condition, même à une valeur
                        // inchangée, fait redémarrer la connexion IME côté clavier virtuel à chaque
                        // caractère, ce qui l'empêche de jamais terminer son calcul de suggestions.
                        val desiredInputType = if (spellCheckEnabled) BASE_EDITOR_INPUT_TYPE
                            else BASE_EDITOR_INPUT_TYPE or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                        if (editText.inputType != desiredInputType) {
                            editText.inputType = desiredInputType
                        }

                        contextMenuCreateRef[0] = { menu ->
                            // "Suivre le lien" seulement quand le curseur (ou la sélection —
                            // ex. `loisir.jardin` ou l'ID sélectionnés dans
                            // `[[loisir.jardin|id...]]`) chevauche un lien Zettelkasten —
                            // en tête de menu (ordre 0, avant tout le reste), demande
                            // utilisateur explicite. Le suivi en mode édition complète le
                            // clic dans l'aperçu (les liens ne sont pas cliquables dans le
                            // texte brut).
                            val editorText = editText.text?.toString() ?: ""
                            if (ZettelkastenLinks.linkAt(editorText, editText.selectionStart, editText.selectionEnd) != null) {
                                menu.add(Menu.NONE, MENU_ID_FOLLOW_LINK, 0, ctxFollowLinkLabel)
                                if (tabsEnabled) menu.add(Menu.NONE, MENU_ID_FOLLOW_LINK_TAB, 0, ctxFollowLinkTabLabel)
                            }
                            if (Attachments.imageRefs(editorText).any { (range, _) ->
                                    minOf(editText.selectionStart, editText.selectionEnd) <= range.last + 1 &&
                                        maxOf(editText.selectionStart, editText.selectionEnd) >= range.first
                                }
                            ) {
                                menu.add(Menu.NONE, MENU_ID_RENAME_IMAGE, 0, ctxRenameImageLabel)
                            }
                            menu.add(Menu.NONE, MENU_ID_SPELLCHECK, 1, if (spellCheckEnabled) ctxSpellCheckDisableLabel else ctxSpellCheckEnableLabel)
                            menu.add(Menu.NONE, MENU_ID_H1, 2, ctxH1Label)
                            menu.add(Menu.NONE, MENU_ID_H2, 3, ctxH2Label)
                            menu.add(Menu.NONE, MENU_ID_H3, 4, ctxH3Label)
                            menu.add(Menu.NONE, MENU_ID_BOLD, 5, ctxBoldLabel)
                            menu.add(Menu.NONE, MENU_ID_ITALIC, 6, ctxItalicLabel)
                            menu.add(Menu.NONE, MENU_ID_UNDERLINE, 7, ctxUnderlineLabel)
                            menu.add(Menu.NONE, MENU_ID_STRIKE, 8, ctxStrikeLabel)
                            menu.add(Menu.NONE, MENU_ID_COMMENT, 9, ctxCommentLabel)
                            // Liste / case à cocher / indentation (round "listes") : comme
                            // Titre/Gras/.../Commentaire, toujours proposées (agissent sur la
                            // ligne du curseur sans sélection nécessaire) — sans effet si la
                            // ligne n'est pas/plus un item de liste (Indenter/Désindenter),
                            // pas besoin de condition d'affichage supplémentaire.
                            menu.add(Menu.NONE, MENU_ID_LIST, 10, ctxListLabel)
                            menu.add(Menu.NONE, MENU_ID_CHECKLIST, 11, ctxChecklistLabel)
                            menu.add(Menu.NONE, MENU_ID_INDENT, 12, ctxIndentLabel)
                            menu.add(Menu.NONE, MENU_ID_DEDENT, 13, ctxDedentLabel)
                            menu.add(Menu.NONE, MENU_ID_DATE, 14, ctxDateLabel)
                            // "Évaluer" (préfixe Lisp / RPN Forth / infixe calculatrice, voir
                            // MathExprEval.kt) : seulement une vraie sélection non vide a un
                            // sens à évaluer, contrairement aux autres actions de ce menu qui
                            // basculent/insèrent sur la ligne ou au curseur.
                            if (editText.selectionStart != editText.selectionEnd) {
                                menu.add(Menu.NONE, MENU_ID_EVAL_SEXPR, 15, ctxEvalSexprLabel)
                            }
                        }
                        contextMenuClickRef[0] = { item ->
                            val text = editText.text?.toString() ?: ""
                            val selStart = editText.selectionStart
                            val selEnd = editText.selectionEnd
                            when (item.itemId) {
                                MENU_ID_H1 -> { applyFormatting(EditorFormatting.toggleHeading(text, selStart, selEnd, 1, appSettings.markdownPreferred)); true }
                                MENU_ID_H2 -> { applyFormatting(EditorFormatting.toggleHeading(text, selStart, selEnd, 2, appSettings.markdownPreferred)); true }
                                MENU_ID_H3 -> { applyFormatting(EditorFormatting.toggleHeading(text, selStart, selEnd, 3, appSettings.markdownPreferred)); true }
                                MENU_ID_BOLD -> { applyFormatting(EditorFormatting.wrapInline(text, selStart, selEnd, CustomSyntax.bold())); true }
                                MENU_ID_ITALIC -> { applyFormatting(EditorFormatting.toggleItalic(text, selStart, selEnd, appSettings.markdownPreferred)); true }
                                MENU_ID_UNDERLINE -> { applyFormatting(EditorFormatting.wrapInline(text, selStart, selEnd, CustomSyntax.underline())); true }
                                MENU_ID_STRIKE -> { applyFormatting(EditorFormatting.wrapInline(text, selStart, selEnd, CustomSyntax.strike(appSettings.markdownPreferred))); true }
                                MENU_ID_COMMENT -> { applyFormatting(EditorFormatting.toggleComment(text, selStart, selEnd, appSettings.markdownPreferred)); true }
                                MENU_ID_LIST -> { applyFormatting(EditorFormatting.toggleLinePrefix(text, selStart, selEnd, "- ")); true }
                                MENU_ID_CHECKLIST -> { applyFormatting(EditorFormatting.toggleLinePrefix(text, selStart, selEnd, "- [ ] ")); true }
                                MENU_ID_INDENT -> { applyFormatting(EditorFormatting.indentListLines(text, selStart, selEnd)); true }
                                MENU_ID_DEDENT -> { applyFormatting(EditorFormatting.dedentListLines(text, selStart, selEnd)); true }
                                // Insertion simple (pas un wrap/toggle sur tout le texte) : réutilise
                                // `insertAtCursor`, déjà utilisé pour l'ID/le lien Zettelkasten.
                                MENU_ID_DATE -> { insertAtCursor(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date())); true }
                                // Même résolution (par zkId, pas par nom) et même garde-fou de
                                // modifications non enregistrées que le clic sur un lien dans
                                // l'aperçu — voir `onOpenZkLink` du `PreviewContent` plus haut.
                                MENU_ID_FOLLOW_LINK -> {
                                    ZettelkastenLinks.linkAt(text, selStart, selEnd)?.let { link ->
                                        viewModel.resolveZkLink(link.zkId) { note ->
                                            if (note != null) {
                                                requestLeave { onOpenNote(Uri.parse(note.documentUri), note.fileName) }
                                            } else {
                                                coroutineScope.launch {
                                                    snackbarHostState.showSnackbar(String.format(noNoteForIdTemplate, link.zkId))
                                                }
                                            }
                                        }
                                    }
                                    true
                                }
                                MENU_ID_RENAME_IMAGE -> {
                                    viewModel.imageAt(text, selStart, selEnd) { path ->
                                        if (path != null) viewModel.existingImages(text) { present ->
                                            if (path in present) imageRename = ImageRenameRequest(listOf(path))
                                            else coroutineScope.launch { snackbarHostState.showSnackbar(imageMissingText) }
                                        }
                                    }
                                    true
                                }
                                MENU_ID_FOLLOW_LINK_TAB -> {
                                    ZettelkastenLinks.linkAt(text, selStart, selEnd)?.let { openZkLink(it.zkId, newTab = true) }
                                    true
                                }
                                MENU_ID_SPELLCHECK -> { appSettings.setSpellCheckEnabled(!spellCheckEnabled); true }
                                // Remplace la sélection par le résultat via `insertAtCursor` (qui
                                // opère déjà sur la sélection courante de l'EditText) — mise en
                                // forme du remplacement selon la notation, voir
                                // `MathExprEval.formatResult` (préfixe Lisp : "expr = résultat"
                                // sur la même ligne, comme le script SciTE d'origine ; infixe :
                                // juste le résultat après le "=" déjà présent ; RPN : résultat
                                // sur une nouvelle ligne, sans "="). Erreur de parsing/évaluation
                                // -> message dans un snackbar plutôt qu'une modification
                                // silencieuse du texte.
                                MENU_ID_EVAL_SEXPR -> {
                                    if (selStart != selEnd) {
                                        val expression = text.substring(minOf(selStart, selEnd), maxOf(selStart, selEnd))
                                        when (val result = MathExprEval.evaluate(expression)) {
                                            is SExprEval.Result.Success -> insertAtCursor(MathExprEval.formatResult(expression, result))
                                            is SExprEval.Result.Failure -> coroutineScope.launch {
                                                snackbarHostState.showSnackbar(String.format(evalSexprErrorTemplate, result.message))
                                            }
                                        }
                                    }
                                    true
                                }
                                else -> false
                            }
                        }
                        // Ne remplace le texte que si le contenu affiché a divergé de l'état
                        // (rechargement externe) — pas à chaque frappe, sinon le curseur saute.
                        if (editText.text?.toString() != state.content && editText.tag == documentUri.toString()) {
                            val selection = editText.selectionStart.coerceIn(0, state.content.length)
                            editText.setText(state.content)
                            editText.setSelection(selection)
                        }
                    },
                    // Bascule en aperçu (`return@Scaffold` plus haut) retire cet `AndroidView` de
                    // la composition - sans ce callback, `editorRef[0]` restait figé sur ce
                    // `FlingEditText` maintenant hors composition, dont `.text` ne reflète plus
                    // les changements faits pendant l'aperçu (ex. `toggleChecklistItem`, qui mute
                    // `state.content` directement, jamais ce widget). `requestLeave` relit alors
                    // ce texte PÉRIMÉ et l'écrase dans le ViewModel en quittant/suivant un lien
                    // depuis l'aperçu - bug réel rapporté : une case cochée en aperçu puis
                    // enregistrée demandait quand même "Enregistrer les modifications ?" en
                    // quittant, et la case redevenait décochée. `onRelease` (pas seulement
                    // laisser `editorRef[0]` pendre) rend vraie l'hypothèse déjà documentée plus
                    // haut ("en mode aperçu, `editorRef[0]` est nul").
                    onRelease = { editorRef[0] = null },
                )
                if (toolbarOn) {
                    val md = appSettings.markdownPreferred
                    EditorToolbar(
                        listOf(
                            "H1" to { editorRef[0]?.let { e -> applyFormatting(EditorFormatting.toggleHeading(e.text.toString(), e.selectionStart, e.selectionEnd, 1, md)) } },
                            "H2" to { editorRef[0]?.let { e -> applyFormatting(EditorFormatting.toggleHeading(e.text.toString(), e.selectionStart, e.selectionEnd, 2, md)) } },
                            "H3" to { editorRef[0]?.let { e -> applyFormatting(EditorFormatting.toggleHeading(e.text.toString(), e.selectionStart, e.selectionEnd, 3, md)) } },
                            "B" to { editorRef[0]?.let { e -> applyFormatting(EditorFormatting.wrapInline(e.text.toString(), e.selectionStart, e.selectionEnd, CustomSyntax.bold())) } },
                            "I" to { editorRef[0]?.let { e -> applyFormatting(EditorFormatting.toggleItalic(e.text.toString(), e.selectionStart, e.selectionEnd, md)) } },
                            "U" to { editorRef[0]?.let { e -> applyFormatting(EditorFormatting.wrapInline(e.text.toString(), e.selectionStart, e.selectionEnd, CustomSyntax.underline())) } },
                            "S" to { editorRef[0]?.let { e -> applyFormatting(EditorFormatting.wrapInline(e.text.toString(), e.selectionStart, e.selectionEnd, if (md) "~~" else "--")) } },
                            "%" to { editorRef[0]?.let { e -> applyFormatting(EditorFormatting.toggleComment(e.text.toString(), e.selectionStart, e.selectionEnd, md)) } },
                            "-" to { editorRef[0]?.let { e -> applyFormatting(EditorFormatting.toggleLinePrefix(e.text.toString(), e.selectionStart, e.selectionEnd, "- ")) } },
                            "[ ]" to { editorRef[0]?.let { e -> applyFormatting(EditorFormatting.toggleLinePrefix(e.text.toString(), e.selectionStart, e.selectionEnd, "- [ ] ")) } },
                            ">" to { editorRef[0]?.let { e -> applyFormatting(EditorFormatting.indentListLines(e.text.toString(), e.selectionStart, e.selectionEnd)) } },
                            "<" to { editorRef[0]?.let { e -> applyFormatting(EditorFormatting.dedentListLines(e.text.toString(), e.selectionStart, e.selectionEnd)) } },
                            "@" to { insertAtCursor(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date())) },
                        ),
                    )
                }
                }
                if (tocPanelShown) {
                    PinnedTocPanel(
                        tocEntries, currentTocIndex, ::navigateToToc, { appSettings.setTocPinned(false) },
                        textColor = if (customColorScheme != null) Color(textColor) else MaterialTheme.colorScheme.onSurface,
                        highlightColor = if (customColorScheme != null) Color(selectionColor) else MaterialTheme.colorScheme.secondaryContainer,
                        // Sans barre d'outils, le Row ne suit pas le clavier.
                        modifier = Modifier.width(tocPanelWidth).fillMaxHeight()
                            .padding(bottom = if (toolbarOn) 0.dp else with(density) { extraBottomPx.toDp() }),
                    )
                }
                }
            }
        }
    }

    if (showTabList) {
        ModalBottomSheet(onDismissRequest = { showTabList = false }) {
            EditorTabList(
                tabs = tabsStore.tabs,
                activeUri = documentUri.toString(),
                onSelect = { tab ->
                    showTabList = false
                    if (tab.documentUri != documentUri.toString()) requestLeave { onSwitchTab(tab) }
                },
                onNew = {
                    showTabList = false
                    requestLeave { onBack() }
                },
                onCloseOthers = {
                    showTabList = false
                    tabsStore.closeOthers(documentUri.toString())
                },
                onClose = { tab ->
                    if (tabsStore.tabs.size <= 2) showTabList = false
                    if (tab.documentUri == documentUri.toString()) requestLeave { onCloseTab(tab) } else onCloseTab(tab)
                },
            )
        }
    }

    pendingLinkChoice?.let { zkId ->
        AlertDialog(
            onDismissRequest = { pendingLinkChoice = null },
            title = { Text(stringResource(R.string.editor_link_open_title)) },
            text = {
                Column {
                    TextButton(onClick = { pendingLinkChoice = null; openZkLink(zkId, newTab = false) }) {
                        Text(stringResource(R.string.editor_link_open_current))
                    }
                    TextButton(onClick = { pendingLinkChoice = null; openZkLink(zkId, newTab = true) }) {
                        Text(stringResource(R.string.editor_link_open_new_tab))
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { pendingLinkChoice = null }) { Text(stringResource(R.string.action_cancel)) } },
        )
    }

    if (showBacklinks) {
        ModalBottomSheet(onDismissRequest = { showBacklinks = false }) {
            BacklinksPanel(
                backlinks = viewModel.backlinks,
                onOpenNote = { uri, name ->
                    showBacklinks = false
                    requestLeave { onOpenNote(uri, name) }
                },
            )
        }
    }

    if (showToc) {
        ModalBottomSheet(onDismissRequest = { showToc = false }) {
            TocPanel(
                entries = tocEntries,
                onSelect = ::navigateToToc,
                onPin = {
                    showToc = false
                    tocHidden = false
                    appSettings.setTocPinned(true)
                },
            )
        }
    }

    if (showBackupRestore) {
        ModalBottomSheet(onDismissRequest = { showBackupRestore = false }) {
            BackupRestoreSheet(
                backups = availableBackups,
                onSelect = { backupUri ->
                    showBackupRestore = false
                    viewModel.restoreBackup(backupUri) {
                        coroutineScope.launch { snackbarHostState.showSnackbar(backupRestoredText) }
                    }
                },
            )
        }
    }

    // Exécute le greffon : un texte de remplacement est appliqué comme une frappe normale, un
    // message passe par le snackbar, une image s'affiche dans PluginDisplayDialog (la note
    // n'est modifiée que dans le premier cas).
    fun runPlugin(plugin: com.zettelium.app.plugin.PluginEntry, choice: String) {
        val editor = editorRef[0]
        val cursor = editor?.selectionStart ?: 0
        val selected = editor?.text?.let {
            val start = editor.selectionStart.coerceIn(0, it.length)
            val end = editor.selectionEnd.coerceIn(0, it.length)
            it.substring(minOf(start, end), maxOf(start, end))
        }.orEmpty()
        viewModel.runPlugin(plugin.uri, cursor, selected, choice) { outcome ->
            when (outcome) {
                is com.zettelium.app.plugin.PluginOutcome.Replace -> {
                    val (text, rawCursor) = stripPluginCursorMarker(outcome.text, cursor)
                    val clamped = rawCursor.coerceIn(0, text.length)
                    applyFormatting(Triple(text, clamped, clamped))
                    coroutineScope.launch { snackbarHostState.showSnackbar(pluginRanText) }
                }
                is com.zettelium.app.plugin.PluginOutcome.Message ->
                    coroutineScope.launch { snackbarHostState.showSnackbar(outcome.text) }
                is com.zettelium.app.plugin.PluginOutcome.NewNote -> viewModel.proposeNoteName(outcome.name) { name ->
                    pluginNewNote = androidx.compose.ui.text.input.TextFieldValue(
                        name,
                        androidx.compose.ui.text.TextRange(outcome.selectStart.coerceAtMost(name.length), name.length),
                    )
                }
                is com.zettelium.app.plugin.PluginOutcome.Display -> pluginDisplay = outcome
                is com.zettelium.app.plugin.PluginOutcome.Timer -> PluginTimerState.start(outcome.spec)
                is com.zettelium.app.plugin.PluginOutcome.Html -> pluginHtml = outcome
                // Le greffon ne fait que désigner des images de la note : noms et confirmation à l'hôte.
                is com.zettelium.app.plugin.PluginOutcome.RenameImages -> {
                    val content = (viewModel.state as? EditorState.Loaded)?.content.orEmpty()
                    viewModel.existingImages(content) { present ->
                        if (present.isEmpty()) {
                            coroutineScope.launch { snackbarHostState.showSnackbar(imageMissingText) }
                        } else {
                            imageRename = ImageRenameRequest(present, outcome.mode, bulk = true)
                        }
                    }
                }
                null -> coroutineScope.launch { snackbarHostState.showSnackbar(pluginFailedText) }
            }
        }
    }

    tagPickerTags?.let { tags ->
        TagPickerDialog(
            tags = tags,
            onPick = { name ->
                tagPickerTags = null
                editorRef[0]?.let { editor ->
                    val from = minOf(editor.selectionStart, editor.selectionEnd).coerceAtLeast(0)
                    val to = maxOf(editor.selectionStart, editor.selectionEnd).coerceAtLeast(0)
                    insertAtCursor(EditorFormatting.tagInsertion(editor.text.toString(), from, to, name))
                }
            },
            onDismiss = { tagPickerTags = null },
        )
    }

    if (showPluginRun) {
        ModalBottomSheet(onDismissRequest = { showPluginRun = false }) {
            PluginRunSheet(
                plugins = availablePlugins,
                disabled = appSettings.disabledPlugins.value,
                onToggleDisabled = { plugin, disabled -> appSettings.setPluginDisabled(plugin.fileName, disabled) },
                order = appSettings.pluginOrder.value,
                onReorder = { appSettings.setPluginOrder(it) },
                colors = appSettings.pluginColors.value,
                onColorChange = { plugin, hex -> appSettings.setPluginColor(plugin.fileName, hex) },
                onInstall = { plugin, done ->
                    viewModel.installPlugin(plugin.fileName, plugin.source) { ok ->
                        if (ok) viewModel.loadPlugins { availablePlugins = it }
                        done(ok)
                    }
                },
                onRemove = { plugin ->
                    coroutineScope.launch {
                        val ok = withContext(Dispatchers.IO) { com.zettelium.app.plugin.PluginFiles.delete(application, plugin) }
                        if (ok) com.zettelium.app.plugin.PluginFiles.forget(application, plugin.fileName)
                        viewModel.loadPlugins { availablePlugins = it }
                    }
                },
                onSelect = { pluginUri ->
                    showPluginRun = false
                    val plugin = availablePlugins.first { it.uri == pluginUri }
                    // Un greffon qui déclare Plugin.choices demande d'abord le choix.
                    viewModel.readPluginChoices(pluginUri) { choices ->
                        if (choices.isEmpty()) runPlugin(plugin, "") else pluginChoicePending = plugin to choices
                    }
                },
            )
        }
    }

    pluginChoicePending?.let { (plugin, choices) ->
        ModalBottomSheet(onDismissRequest = { pluginChoicePending = null }) {
            PluginChoiceSheet(
                title = plugin.displayName,
                choices = choices,
                onSelect = { choice ->
                    pluginChoicePending = null
                    runPlugin(plugin, choice.id)
                },
            )
        }
    }

    pluginHtml?.let { page ->
        PluginHtmlOverlay(title = page.title, html = page.html, onDismiss = { pluginHtml = null })
    }

    zoomedEditorImage?.let { (uri, title) -> ZoomableImageUri(uri, title) { zoomedEditorImage = null } }

    bigImage?.let { image ->
        ImageTooBigDialog(
            sizeKb = image.bytes.size / 1024,
            maxKb = appSettings.imageMaxKb.value,
            dimensions = remember(image) { ImageFiles.dimensions(image.bytes) },
            canResize = image.ext != "gif",
            onResize = { kb, side -> bigImage = null; insertPicked(image, kb, side) },
            onKeep = { bigImage = null; insertPicked(image) },
            onDismiss = { bigImage = null },
        )
    }

    imageManager?.let { (tree, folder, notePath) ->
        ImageManagerDialog(
            treeUri = tree,
            note = ImageManagerNote(notePath, folder) { (viewModel.state as? EditorState.Loaded)?.content ?: "" },
            onNoteImageDeleted = { path ->
                viewModel.removeImageLines(folder, path)
                editorBitmaps.clear()
                editorImageUris.clear()
            },
            onChanged = {},
            onClose = { imageManager = null },
        )
    }

    imageRename?.let { request ->
        ImageRenameDialog(
            request = request,
            plan = { paths, mode, name, indexed, onResult -> viewModel.planImageRenames(paths, mode, name, indexed, onResult) },
            onConfirm = { renames ->
                imageRename = null
                viewModel.renameImages(renames) { count ->
                    coroutineScope.launch { snackbarHostState.showSnackbar(String.format(imageRenamedTemplate, count)) }
                }
            },
            onDismiss = { imageRename = null },
        )
    }

    pluginDisplay?.let { display ->
        PluginDisplayDialog(display = display, onDismiss = { pluginDisplay = null })
    }

    if (showLinkPicker) {
        ZkLinkPickerDialog(
            notes = linkPickerNotes,
            onPick = { note ->
                showLinkPicker = false
                val target = ZettelkastenLinks.linkTarget(note.fileName, viewModel.includeExtensionInLinks, appSettings.noteExtensionsList())
                insertAtCursor(ZettelkastenLinks.formatLink(target, note.zkId!!))
            },
            onDismiss = { showLinkPicker = false },
        )
    }

    pluginNewNote?.let { initial ->
        val existsText = stringResource(R.string.browser_duplicate_note_exists)
        val failedText = stringResource(R.string.editor_plugin_failed)
        NewNoteFromPluginDialog(
            initial = initial,
            onCreate = { name ->
                pluginNewNote = null
                viewModel.createSiblingNote(name) { created, alreadyExists ->
                    if (created != null) {
                        requestLeave { onOpenNote(created.first, created.second) }
                    } else {
                        coroutineScope.launch { snackbarHostState.showSnackbar(if (alreadyExists) existsText else failedText) }
                    }
                }
            },
            onDismiss = { pluginNewNote = null },
        )
    }

    noteInfo?.let { (size, mtime) ->
        val sizeText = if (size < 1024) "$size o" else String.format("%.1f Ko (%d o)", size / 1024.0, size)
        val dateText = if (mtime > 0) java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.MEDIUM).format(java.util.Date(mtime)) else "?"
        AlertDialog(
            onDismissRequest = { noteInfo = null },
            title = { Text(stringResource(R.string.editor_note_info)) },
            text = {
                Column {
                    Text(documentName, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    Text(String.format(stringResource(R.string.editor_info_size), sizeText))
                    Text(String.format(stringResource(R.string.editor_info_modified), dateText))
                }
            },
            confirmButton = { TextButton(onClick = { noteInfo = null }) { Text(stringResource(R.string.colorpicker_ok)) } },
        )
    }
    if (showDeleteDialog) {
        val deleteFailedText = stringResource(R.string.editor_delete_failed)
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text(stringResource(R.string.browser_delete_note_title)) },
            text = { Text(String.format(stringResource(R.string.browser_delete_note_text), documentName)) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    viewModel.deleteNote { ok ->
                        if (ok) onBack() else coroutineScope.launch { snackbarHostState.showSnackbar(deleteFailedText) }
                    }
                }) { Text(stringResource(R.string.browser_delete_note_confirm)) }
            },
            dismissButton = { TextButton(onClick = { showDeleteDialog = false }) { Text(stringResource(R.string.action_close)) } },
        )
    }
    if (showRenameDialog) {
        RenameNoteDialog(
            currentName = documentName,
            onRename = { newName ->
                showRenameDialog = false
                // Rouvre la note sur sa nouvelle URI (l'URI de ce ViewModel est immuable) —
                // `onOpenNote` depuis l'éditeur remplace l'entrée courante de la pile de
                // navigation (round 12quater), donc "retour" ramène bien au navigateur.
                viewModel.renameNote(newName) { uri, name -> onOpenNote(uri, name) }
            },
            onDismiss = { showRenameDialog = false },
        )
    }

    val pendingLeave = pendingLeaveAction
    if (pendingLeave != null) {
        ExitConfirmationDialog(
            onSave = {
                pendingLeaveAction = null
                viewModel.save { succeeded ->
                    if (succeeded) {
                        pendingLeave()
                    } else {
                        coroutineScope.launch { snackbarHostState.showSnackbar(saveFailedText) }
                    }
                }
            },
            onDiscard = {
                pendingLeaveAction = null
                pendingLeave()
            },
            onDismiss = { pendingLeaveAction = null },
        )
    }

    if (viewModel.externalConflict != null) {
        ExternalConflictDialog(
            onOverwrite = { viewModel.resolveConflictOverwrite() },
            onReload = { viewModel.resolveConflictReload() },
            onDismiss = { viewModel.dismissConflict() },
        )
    }

    // Note chiffrée façon QOwnNotes détectée à l'ouverture — demande le mot de passe avant
    // de pouvoir déchiffrer quoi que ce soit. Annuler ne quitte plus la note (round 38) :
    // affiche le contenu brut (titre en clair + bloc chiffré intact), éditable autour du
    // bloc chiffré sans jamais le déchiffrer.
    if (state is EditorState.PasswordRequired) {
        NotePasswordDialog(
            error = state.attemptFailed,
            busy = passwordChecking,
            onSubmit = { password ->
                passwordChecking = true
                viewModel.unlock(password) { passwordChecking = false }
            },
            onDismiss = { viewModel.viewEncryptedWithoutPassword() },
        )
    }

    if (showEncryptDialog) {
        EncryptNoteDialog(
            onConfirm = { password ->
                showEncryptDialog = false
                viewModel.encryptNote(password)
            },
            onDismiss = { showEncryptDialog = false },
        )
    }

    if (showDecryptConfirm) {
        DecryptNoteConfirmDialog(
            onConfirm = {
                showDecryptConfirm = false
                viewModel.decryptNotePermanently()
            },
            onDismiss = { showDecryptConfirm = false },
        )
    }
}

/** Entrée du menu "⋮" qui ouvre un sous-menu. */
@Composable
private fun SubMenuEntry(label: Int, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        trailingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        onClick = onClick,
    )
}

/** "Partager" (entrée système, déjà dans le menu à ce stade) passe tout en bas. */
private fun moveShareLast(menu: Menu) {
    val share = menu.findItem(android.R.id.shareText) ?: return
    val title = share.title
    menu.removeItem(android.R.id.shareText)
    // Ordre maximal : des entrées système (traduire...) s'ajoutent après ce callback.
    menu.add(Menu.NONE, android.R.id.shareText, 0xFFFF, title).setShowAsAction(MenuItem.SHOW_AS_ACTION_IF_ROOM)
}

private class PickedImage(val bytes: ByteArray, val stem: String, val ext: String)

/** Image choisie ; un format non reconnu par l'appli (HEIC, WebP...) est converti en JPEG. */
private fun readPickedImage(context: android.content.Context, uri: Uri): PickedImage? = runCatching {
    val resolver = context.contentResolver
    var displayName: String? = null
    resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) displayName = cursor.getString(0)
    }
    var bytes = resolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
    var ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(resolver.getType(uri) ?: "image/jpeg") ?: "jpg"
    if (ext == "jpeg") ext = "jpg"
    if (ext !in setOf("jpg", "png", "gif")) {
        bytes = ImageFiles.shrink(bytes, png = false, maxBytes = Int.MAX_VALUE) ?: return null
        ext = "jpg"
    }
    val stem = displayName?.substringBeforeLast('.') ?: "image_${System.currentTimeMillis()}"
    PickedImage(bytes, stem, ext)
}.getOrNull()

/** Grand côté des images décodées pour l'éditeur (affichées au plus à la largeur du texte). */
private const val EDITOR_IMAGE_DECODE_SIDE = 1024
