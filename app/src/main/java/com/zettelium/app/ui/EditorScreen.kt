package com.zettelium.app.ui

import android.app.Application
import android.net.Uri
import android.text.Editable
import android.text.TextWatcher
import android.view.ActionMode
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.view.inputmethod.EditorInfo
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Toc
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import com.zettelium.app.parser.Txt2TagsParser
import com.zettelium.app.parser.Txt2TagsToc
import com.zettelium.app.parser.ZettelkastenLinks
import com.zettelium.app.ui.theme.resolveDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val BASE_EDITOR_INPUT_TYPE = android.text.InputType.TYPE_CLASS_TEXT or
    android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
    android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES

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

/**
 * Écran éditeur : chargement/sauvegarde SAF d'une note et coloration
 * syntaxique de base (voir SyntaxHighlighting.kt). Édition via
 * [FlingEditText], pas `BasicTextField` — voir CLAUDE.md.
 *
 * L'état et la logique (chargement, sauvegarde, conflits externes, backlinks)
 * vivent dans [EditorViewModel] (EditorViewModel.kt) ; les dialogues dans
 * EditorDialogs.kt.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    repositoryId: Long,
    documentUri: Uri,
    documentName: String,
    application: Application,
    onBack: () -> Unit,
    onOpenNote: (Uri, String) -> Unit,
    onOpenSettings: () -> Unit,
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
    var previewMode by remember { mutableStateOf(false) }
    var showBacklinks by remember { mutableStateOf(false) }
    var showLinkPicker by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }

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
    var availableBackups by remember { mutableStateOf<List<NoteFile>>(emptyList()) }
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
    val blocks = remember(loadedContent) { loadedContent?.let { Txt2TagsParser.parse(it) } ?: emptyList() }
    val tocEntries = remember(loadedContent) { loadedContent?.let { Txt2TagsToc.build(it) } ?: emptyList() }
    val headingBlockIndices = remember(blocks) { blocks.withIndex().filter { it.value is Heading }.map { it.index } }
    // Rendu réel des images dans l'aperçu (voir `PreviewScreen`, doc de `PreviewContent`) :
    // résolution des chemins relatifs en URI SAF hors thread principal, mémoïsée par
    // contenu — pas recalculée à chaque recomposition (bascule aperçu/édition incluse).
    val imagePaths = remember(blocks) { collectImagePaths(blocks) }
    var resolvedImages by remember { mutableStateOf<Map<String, Uri>>(emptyMap()) }
    LaunchedEffect(imagePaths) {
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
    val noNoteForIdTemplate = stringResource(R.string.editor_no_note_for_id)
    val goToIdNotInBodyText = stringResource(R.string.editor_goto_id_not_in_body)
    val goToIdNoneText = stringResource(R.string.editor_goto_id_none)
    val coroutineScope = rememberCoroutineScope()

    // Référence à la vue native — déclarée ici (avant `handleBack`, qui la lit) plutôt que
    // plus bas avec le reste du câblage `AndroidView`, Kotlin n'autorisant pas la référence
    // anticipée à un `val` local pas encore déclaré dans la même fonction.
    val editorRef = remember { arrayOfNulls<FlingEditText>(1) }
    // Dernier inset IME appliqué au padding de l'éditeur — pour ne déclencher la remontée
    // du curseur (voir le bloc `update` de l'AndroidView) qu'aux variations réelles du
    // clavier, pas à chaque recomposition.
    val lastImeBottomPx = remember { intArrayOf(-1) }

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

    // Détecte un fichier modifié par un processus externe (pas Zettelium) à la reprise de
    // l'activité — ex. l'utilisateur bascule vers un autre outil (synchronisation, éditeur
    // de texte externe), modifie le fichier, puis revient sur Zettelium. Pas seulement au
    // moment de sauvegarder : sans modification locale, rien à perdre à recharger tout de
    // suite plutôt que d'attendre que l'utilisateur déclenche une sauvegarde.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.checkForExternalChanges()
    }

    val appSettings = AppSettings.getInstance(application)
    val editorFontFamily by appSettings.editorFontFamily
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
    val customColorScheme = customEditorSchemes[editorColorSchemeKey] ?: EDITOR_COLOR_SCHEMES[editorColorSchemeKey]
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
    val ctxH2Label = stringResource(R.string.editor_ctx_h2)
    val ctxH3Label = stringResource(R.string.editor_ctx_h3)
    val ctxBoldLabel = stringResource(R.string.editor_ctx_bold)
    val ctxItalicLabel = stringResource(R.string.editor_ctx_italic)
    val ctxUnderlineLabel = stringResource(R.string.editor_ctx_underline)
    val ctxStrikeLabel = stringResource(R.string.editor_ctx_strike)
    val ctxCommentLabel = stringResource(R.string.editor_ctx_comment)
    val ctxDateLabel = stringResource(R.string.editor_ctx_date)
    val ctxFollowLinkLabel = stringResource(R.string.editor_ctx_follow_link)
    val ctxSpellCheckEnableLabel = stringResource(R.string.editor_ctx_spellcheck_enable)
    val ctxSpellCheckDisableLabel = stringResource(R.string.editor_ctx_spellcheck_disable)

    // Sauvegarde de la position du curseur (round 11, "comme writhdeck-android") — à
    // chaque sortie de l'écran, quelle qu'en soit la cause (retour, navigation vers une
    // autre note, changement de config) : porté de `DisposableEffect(Unit) { onDispose
    // { vm.saveCursor(...) } }` dans writhdeck-android/EditorScreen.kt.
    DisposableEffect(Unit) {
        onDispose { viewModel.saveCursorPosition(editorRef[0]?.selectionStart ?: 0) }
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

    // Applique le résultat d'une fonction de `EditorFormatting` (menu contextuel du long
    // appui) : remplace tout le texte de l'`Editable` — le `TextWatcher` existant propage
    // le changement vers `viewModel.updateContent`, pas besoin de l'appeler ici en plus.
    fun applyFormatting(result: Triple<String, Int, Int>) {
        val editor = editorRef[0] ?: return
        val editable = editor.editableText ?: return
        val (newText, newStart, newEnd) = result
        editable.replace(0, editable.length, newText)
        editor.setSelection(newStart.coerceIn(0, newText.length), newEnd.coerceIn(0, newText.length))
    }

    // Navigation depuis la table des matières : en édition, déplace le curseur au début de la
    // ligne de titre (`EditText.setSelection` fait défiler tout seul jusqu'à la rendre visible,
    // `FlingEditText` gère son propre scrollY comme un widget natif — pas de calcul manuel
    // nécessaire, voir SKILLS.md). En aperçu, fait défiler la LazyColumn jusqu'au bloc `Heading`
    // correspondant (`headingBlockIndices`, même ordre que les entrées de TOC par construction).
    fun navigateToToc(index: Int) {
        showToc = false
        val entry = tocEntries.getOrNull(index) ?: return
        if (previewMode) {
            val blockIndex = headingBlockIndices.getOrNull(index) ?: return
            coroutineScope.launch { previewListState.animateScrollToItem(blockIndex) }
        } else {
            val editor = editorRef[0] ?: return
            val target = entry.charOffset.coerceIn(0, editor.text?.length ?: 0)
            editor.requestFocus()
            editor.setSelection(target)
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
    // sélection sur la correspondance courante ; `EditText.setSelection`
    // fait défiler tout seul jusqu'à la rendre visible (même raisonnement
    // que `navigateToToc` ci-dessus).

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
                    if (loaded != null) {
                        IconButton(
                            enabled = tocEntries.isNotEmpty(),
                            onClick = { showToc = true },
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
                            if (!previewMode) closeSearch()
                            previewMode = !previewMode
                        }) {
                            Icon(
                                if (previewMode) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = stringResource(if (previewMode) R.string.editor_edit_desc else R.string.editor_preview_desc),
                            )
                        }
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
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.editor_more_actions_desc))
                        }
                        // Insertion d'ID/lien Zettelkasten déplacées ici (au lieu d'icônes dédiées) pour
                        // faire de la place à la table des matières dans la barre d'appli, déjà chargée —
                        // ce sont des actions moins fréquentes que naviguer/prévisualiser/enregistrer.
                        DropdownMenu(expanded = showOverflowMenu, onDismissRequest = { showOverflowMenu = false }) {
                            if (!previewMode) {
                                // Annuler/rétablir dédiés (demande explicite) — placés en tête,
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
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_search_desc)) },
                                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                                    onClick = {
                                        showOverflowMenu = false
                                        openSearch()
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_insert_id_desc)) },
                                    leadingIcon = { Icon(Icons.Filled.Numbers, contentDescription = null) },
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
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.browser_rename_note)) },
                                leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showRenameDialog = true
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
                            // Reflète/écrit le même réglage global qu'Réglages > Éditeur
                            // (AppSettings.keepScreenOnEnabled) — pas un état par note,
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
                            // empilement de l'écran Réglages — l'éditeur reste dans la pile,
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
                        }
                    }
                },
            )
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

            is EditorState.Loaded -> {
                // Coloration syntaxique — recalculée hors thread principal avec un
                // debounce de 300 ms pour ne pas bloquer la frappe sur de gros fichiers
                // (technique reprise de writhdeck-android, voir SyntaxHighlighting.kt).
                // `previewMode` fait partie des clés : basculer en aperçu dispose l'AndroidView
                // (le early-return juste en dessous saute l'AndroidView), donc revenir en édition
                // recrée un `FlingEditText` neuf sans aucun span — sans cette clé, l'effet ne
                // se relance pas juste parce qu'on revient en édition (contenu/couleurs
                // inchangés), et la coloration restait vide jusqu'à la prochaine frappe.
                LaunchedEffect(state.content, headingColor, commentColor, markupColor, previewMode) {
                    val snapshot = state.content
                    delay(300)
                    if ((viewModel.state as? EditorState.Loaded)?.content != snapshot) return@LaunchedEffect
                    val spans = withContext(Dispatchers.Default) {
                        computeSyntaxSpans(snapshot, headingColor, commentColor, markupColor)
                    }
                    editorRef[0]?.editableText?.let { applySyntaxSpansToEditable(it, spans) }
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
                    PreviewContent(
                        blocks,
                        theme = previewTheme,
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
                        modifier = Modifier.fillMaxSize().padding(padding),
                        listState = previewListState,
                        resolvedImages = resolvedImages,
                    )
                    return@Scaffold
                }

                // Espace virtuel pour le clavier : Scaffold ne redimensionne son contenu que par
                // les barres système (status/nav), jamais par l'IME — sans ce padding
                // supplémentaire, le clavier recouvre le bas du texte et la dernière ligne
                // devient inatteignable au scroll. Repris de writhdeck-android (EditorScreen.kt) :
                // la différence entre la hauteur réelle du clavier et l'inset déjà appliqué par
                // Scaffold est ajoutée en padding bas sur l'EditText. Lu ici (contexte
                // composable) et capturé par la lambda `update`, qui elle ne l'est pas.
                val imeBottomPx = WindowInsets.ime.getBottom(density)
                val scaffoldBottomPx = with(density) { padding.calculateBottomPadding().roundToPx() }
                val extraBottomPx = (imeBottomPx - scaffoldBottomPx).coerceAtLeast(0)

                AndroidView(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    factory = { ctx ->
                        FlingEditText(ctx).apply {
                            inputType = BASE_EDITOR_INPUT_TYPE
                            imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN
                            gravity = Gravity.TOP or Gravity.START
                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                            isSingleLine = false
                            setHorizontallyScrolling(false)
                            setPadding(marginHorizontalPx, marginVerticalPx, marginHorizontalPx, marginVerticalPx)
                            typeface = android.graphics.Typeface.create(editorFontFamily, android.graphics.Typeface.NORMAL)
                            textSize = editorFontSizeSp.toFloat()
                            setBlockCursor(false, textColor, surfaceColor)
                            setText(state.content)
                            // Restaure la position du curseur connue pour cette note (round 11),
                            // sinon retombe sur la fin du contenu (comportement historique).
                            val restoredCursor = viewModel.initialCursorOffset?.coerceIn(0, state.content.length)
                            setSelection(restoredCursor ?: state.content.length)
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

                            addTextChangedListener(object : TextWatcher {
                                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                                override fun afterTextChanged(s: Editable?) {
                                    viewModel.updateContent(s?.toString() ?: return)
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
                        editText.setTextColor(textColor)
                        editText.setBackgroundColor(surfaceColor)
                        editText.setHighlightColor(selectionColor)
                        editText.setPadding(marginHorizontalPx, marginVerticalPx, marginHorizontalPx, marginVerticalPx + extraBottomPx)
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
                        // en produit plusieurs, la dernière avec la hauteur finale). `post` :
                        // après que le nouveau padding a été pris en compte par la vue.
                        if (lastImeBottomPx[0] != extraBottomPx) {
                            lastImeBottomPx[0] = extraBottomPx
                            if (extraBottomPx > 0 && editText.isFocused) {
                                editText.post {
                                    editText.bringPointIntoView(editText.selectionStart.coerceAtLeast(0))
                                }
                            }
                        }
                        editText.setLineSpacing(0f, editorLineSpacing)
                        // Réglages police (PLAN.md phase 6bis) : réappliqués à chaque recomposition
                        // pour suivre un changement fait dans Réglages pendant que l'éditeur reste
                        // en arrière-plan (retour sur l'écran après modification).
                        editText.typeface = android.graphics.Typeface.create(editorFontFamily, android.graphics.Typeface.NORMAL)
                        editText.textSize = editorFontSizeSp.toFloat()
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
                            menu.add(Menu.NONE, MENU_ID_DATE, 10, ctxDateLabel)
                        }
                        contextMenuClickRef[0] = { item ->
                            val text = editText.text?.toString() ?: ""
                            val selStart = editText.selectionStart
                            val selEnd = editText.selectionEnd
                            when (item.itemId) {
                                MENU_ID_H1 -> { applyFormatting(EditorFormatting.toggleHeading(text, selStart, selEnd, 1)); true }
                                MENU_ID_H2 -> { applyFormatting(EditorFormatting.toggleHeading(text, selStart, selEnd, 2)); true }
                                MENU_ID_H3 -> { applyFormatting(EditorFormatting.toggleHeading(text, selStart, selEnd, 3)); true }
                                MENU_ID_BOLD -> { applyFormatting(EditorFormatting.wrapInline(text, selStart, selEnd, "**")); true }
                                MENU_ID_ITALIC -> { applyFormatting(EditorFormatting.wrapInline(text, selStart, selEnd, "//")); true }
                                MENU_ID_UNDERLINE -> { applyFormatting(EditorFormatting.wrapInline(text, selStart, selEnd, "__")); true }
                                MENU_ID_STRIKE -> { applyFormatting(EditorFormatting.wrapInline(text, selStart, selEnd, "--")); true }
                                MENU_ID_COMMENT -> { applyFormatting(EditorFormatting.toggleLinePrefix(text, selStart, selEnd, "% ")); true }
                                // Insertion simple (pas un wrap/toggle sur tout le texte) : réutilise
                                // `insertAtCursor`, déjà utilisé pour l'ID/le lien Zettelkasten.
                                MENU_ID_DATE -> { insertAtCursor(java.time.LocalDate.now().toString()); true }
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
                                MENU_ID_SPELLCHECK -> { appSettings.setSpellCheckEnabled(!spellCheckEnabled); true }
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
                )
            }
        }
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
            TocPanel(entries = tocEntries, onSelect = ::navigateToToc)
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
}
