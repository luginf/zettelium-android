package com.zettelium.app

import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import com.zettelium.app.ui.HelpScreen
import android.app.Application
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.documentfile.provider.DocumentFile
import com.zettelium.app.data.storage.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.zettelium.app.data.AppDatabase
import com.zettelium.app.data.storage.OpenTabsStore
import com.zettelium.app.data.storage.PendingDeepLink
import com.zettelium.app.ui.BrowserScreen
import com.zettelium.app.ui.EditorScreen
import com.zettelium.app.ui.GraphScreen
import com.zettelium.app.ui.EditorThemesScreen
import com.zettelium.app.ui.RepositoryPickerScreen
import com.zettelium.app.ui.SearchMode
import com.zettelium.app.ui.SearchScreen
import com.zettelium.app.ui.SettingsScreen

private object Routes {
    const val REPOSITORIES = "repositories"
    const val SETTINGS = "settings"
    const val HELP = "help"
    const val EDITOR_THEMES = "editorThemes"
    const val GRAPH = "graph/{repositoryId}/{documentUri}"
    // `newNote` en paramètre de requête optionnel : non nul (true) seulement en arrivant du
    // raccourci d'application "Nouvelle note" (voir `NoteShortcuts`/`MainActivity`) — ouvre
    // le dialogue de nouvelle note dès l'affichage de l'écran.
    const val BROWSER = "browser/{repositoryId}?newNote={newNote}"
    // Recherche ouverte directement depuis la page d'accueil (retour utilisateur : "l'outil
    // de recherche devrait figurer sur la page d'accueil"), sans dépôt ambiant — toujours en
    // portée "tous les dépôts" (voir `SearchScreen`/`SearchViewModel`, `repositoryId` nul).
    const val SEARCH_ALL = "search"
    // `initialMode`/`initialQuery` en paramètres de requête optionnels : non nuls seulement
    // en arrivant d'un `#tag` cliqué dans l'aperçu de l'éditeur (voir `EditorScreen`,
    // `SearchScreen`/`SearchMode`) — ouvre la recherche directement en mode #Tag avec ce tag
    // déjà cherché, plutôt que de laisser l'utilisateur le retaper à la main.
    const val SEARCH = "search/{repositoryId}?initialMode={initialMode}&initialQuery={initialQuery}"
    // `searchQuery` en paramètre de requête optionnel (pas un segment de chemin) : non nul
    // seulement quand on arrive depuis un résultat de recherche de CONTENU (SearchScreen),
    // pour que l'éditeur ouvre directement sur la première occurrence trouvée.
    const val EDITOR = "editor/{repositoryId}/{documentUri}/{documentName}?searchQuery={searchQuery}"

    fun browser(repositoryId: Long, newNote: Boolean = false): String {
        val base = "browser/$repositoryId"
        return if (newNote) "$base?newNote=true" else base
    }
    fun search(repositoryId: Long, initialMode: String? = null, initialQuery: String? = null): String {
        val base = "search/$repositoryId"
        val params = buildList {
            if (!initialMode.isNullOrEmpty()) add("initialMode=${Uri.encode(initialMode)}")
            if (!initialQuery.isNullOrEmpty()) add("initialQuery=${Uri.encode(initialQuery)}")
        }
        return if (params.isEmpty()) base else "$base?${params.joinToString("&")}"
    }
    fun graph(repositoryId: Long, documentUri: Uri): String =
        "graph/$repositoryId/${Uri.encode(documentUri.toString())}"
    fun editor(repositoryId: Long, documentUri: Uri, documentName: String, searchQuery: String? = null): String {
        val base = "editor/$repositoryId/${Uri.encode(documentUri.toString())}/${Uri.encode(documentName)}"
        return if (searchQuery.isNullOrEmpty()) base else "$base?searchQuery=${Uri.encode(searchQuery)}"
    }
}

/**
 * [pendingDeepLink] : cible d'un raccourci d'application (voir `NoteShortcuts`/
 * `MainActivity`) tout juste lancé — `null` pour un démarrage normal (icône du launcher).
 * Naviguée une seule fois via [LaunchedEffect] puis "consommée" ([onDeepLinkConsumed]) pour
 * ne pas re-naviguer à chaque recomposition/rotation.
 */
@Composable
fun AppNavigation(
    application: Application,
    pendingDeepLink: PendingDeepLink? = null,
    onDeepLinkConsumed: () -> Unit = {},
    navController: NavHostController = rememberNavController(),
) {
    val tabsStore = remember { OpenTabsStore.getInstance(application) }
    com.zettelium.app.ui.PluginTimerTicker()
    com.zettelium.app.ui.StartupPlugins(application)
    // Affiche [tab] dans l'unique entrée éditeur de la pile (jamais deux éditeurs empilés).
    fun showTab(tab: OpenTabsStore.Tab, searchQuery: String? = null) {
        navController.navigate(Routes.editor(tab.repositoryId, Uri.parse(tab.documentUri), tab.documentName, searchQuery)) {
            popUpTo(Routes.EDITOR) { inclusive = true }
        }
    }
    // Rouvre la dernière note au lancement à froid (une seule fois, même après rotation) ; un
    // raccourci d'application garde la priorité. "Retour" ramène au navigateur du dépôt.
    var restoreAttempted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (restoreAttempted) return@LaunchedEffect
        restoreAttempted = true
        if (pendingDeepLink != null) return@LaunchedEffect
        val settings = AppSettings.getInstance(application)
        // Migration : ancien réglage "dernière note" -> premier onglet.
        if (tabsStore.tabs.isEmpty()) {
            settings.lastOpenedNote()?.let { tabsStore.open(OpenTabsStore.Tab(it.repositoryId, it.documentUri, it.documentName)) }
        }
        val snapshot = tabsStore.tabs.toList()
        val alive = withContext(Dispatchers.IO) {
            val repositoryDao = AppDatabase.getInstance(application).repositoryDao()
            snapshot.filter { tab ->
                repositoryDao.getById(tab.repositoryId) != null &&
                    runCatching { DocumentFile.fromSingleUri(application, Uri.parse(tab.documentUri))?.exists() == true }.getOrDefault(false)
            }.toSet()
        }
        tabsStore.retain { it in alive || it !in snapshot }
        val mode = settings.startupMode.value
        if (mode == "home") return@LaunchedEffect
        if (mode == "last_repo") {
            val id = settings.lastRepositoryId() ?: settings.lastOpenedNote()?.repositoryId
            val exists = id != null && withContext(Dispatchers.IO) {
                AppDatabase.getInstance(application).repositoryDao().getById(id) != null
            }
            if (exists) navController.navigate(Routes.browser(id!!))
            return@LaunchedEffect
        }
        val active = tabsStore.tabs.firstOrNull { it.documentUri == tabsStore.activeUri }
        if (active == null) {
            settings.clearLastOpenedNote()
            return@LaunchedEffect
        }
        navController.navigate(Routes.browser(active.repositoryId))
        navController.navigate(Routes.editor(active.repositoryId, Uri.parse(active.documentUri), active.documentName))
    }

    LaunchedEffect(pendingDeepLink) {
        when (val link = pendingDeepLink) {
            is PendingDeepLink.OpenNote -> {
                val tab = OpenTabsStore.Tab(link.repositoryId, link.documentUri.toString(), link.documentName)
                tabsStore.open(tab)
                showTab(tab)
                onDeepLinkConsumed()
            }
            PendingDeepLink.NewNote -> {
                // Le raccourci statique ne connaît aucun dépôt (déclaré une fois pour toutes
                // dans res/xml/shortcuts.xml) — retombe sur le dépôt PRIMAIRE (même notion
                // que `DurableConfigSync`, le premier dépôt ajouté). Aucun dépôt enregistré :
                // ne fait rien de plus qu'un démarrage normal (écran d'accueil déjà affiché).
                val primaryRepository = AppDatabase.getInstance(application).repositoryDao().getFirst()
                if (primaryRepository != null) {
                    navController.navigate(Routes.browser(primaryRepository.id, newNote = true))
                }
                onDeepLinkConsumed()
            }
            null -> {}
        }
    }

    Box(Modifier.fillMaxSize()) {
    NavHost(navController = navController, startDestination = Routes.REPOSITORIES) {
        composable(Routes.REPOSITORIES) {
            RepositoryPickerScreen(
                onOpenRepository = { repository ->
                    navController.navigate(Routes.browser(repository.id))
                },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenHelp = { navController.navigate(Routes.HELP) },
                onSearch = { navController.navigate(Routes.SEARCH_ALL) },
            )
        }
        composable(Routes.SEARCH_ALL) {
            SearchScreen(
                repositoryId = null,
                application = application,
                onOpenNote = { noteRepositoryId, documentUri, documentName, searchTerm ->
                    val tab = OpenTabsStore.Tab(noteRepositoryId, documentUri.toString(), documentName)
                    tabsStore.open(tab)
                    showTab(tab, searchTerm)
                },
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                application = application,
                onBack = { navController.popBackStack() },
                onNavigateToEditorThemes = { navController.navigate(Routes.EDITOR_THEMES) },
            )
        }
        composable(Routes.HELP) {
            HelpScreen(onBack = { navController.popBackStack() })
        }
        composable(Routes.EDITOR_THEMES) {
            EditorThemesScreen(application = application, onBack = { navController.popBackStack() })
        }
        composable(
            Routes.BROWSER,
            arguments = listOf(navArgument("newNote") { type = NavType.BoolType; defaultValue = false }),
        ) { backStackEntry ->
            val repositoryId = backStackEntry.arguments
                ?.getString("repositoryId")
                ?.toLongOrNull()
                ?: return@composable
            val newNote = backStackEntry.arguments?.getBoolean("newNote") ?: false
            LaunchedEffect(repositoryId) { AppSettings.getInstance(application).setLastRepositoryId(repositoryId) }
            BrowserScreen(
                repositoryId = repositoryId,
                application = application,
                initialShowNewNoteDialog = newNote,
                onOpenNote = { documentUri, documentName ->
                    val tab = OpenTabsStore.Tab(repositoryId, documentUri.toString(), documentName)
                    tabsStore.open(tab)
                    showTab(tab)
                },
                onSearch = { navController.navigate(Routes.search(repositoryId)) },
                onBack = { navController.popBackStack() },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenHelp = { navController.navigate(Routes.HELP) },
                onOpenTab = { tab ->
                    tabsStore.activate(tab.documentUri)
                    showTab(tab)
                },
            )
        }
        composable(
            Routes.SEARCH,
            arguments = listOf(
                navArgument("initialMode") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("initialQuery") { type = NavType.StringType; nullable = true; defaultValue = null },
            ),
        ) { backStackEntry ->
            val args = backStackEntry.arguments ?: return@composable
            val repositoryId = args.getString("repositoryId")?.toLongOrNull() ?: return@composable
            val initialMode = args.getString("initialMode")
                ?.let { name -> SearchMode.entries.find { it.name == name } }
            val initialQuery = args.getString("initialQuery")
            SearchScreen(
                repositoryId = repositoryId,
                application = application,
                // `noteRepositoryId` : le résultat cliqué peut appartenir à un AUTRE dépôt que
                // celui d'où l'écran de recherche a été ouvert (portée "tous les dépôts").
                // `searchTerm` (recherche de CONTENU seulement) : transmis à l'éditeur pour
                // qu'il ouvre directement sur la première occurrence du terme cherché.
                onOpenNote = { noteRepositoryId, documentUri, documentName, searchTerm ->
                    val tab = OpenTabsStore.Tab(noteRepositoryId, documentUri.toString(), documentName)
                    tabsStore.open(tab)
                    showTab(tab, searchTerm)
                },
                onBack = { navController.popBackStack() },
                initialMode = initialMode,
                initialQuery = initialQuery,
            )
        }
        composable(Routes.GRAPH) { backStackEntry ->
            val args = backStackEntry.arguments ?: return@composable
            val repositoryId = args.getString("repositoryId")?.toLongOrNull() ?: return@composable
            val documentUri = args.getString("documentUri") ?: return@composable
            GraphScreen(
                repositoryId = repositoryId,
                centerDocumentUri = documentUri,
                application = application,
                // Ouvrir une note depuis le graphe remplace l'éditeur courant (jamais deux
                // éditeurs empilés) : on retire d'abord le graphe, puis on affiche l'onglet.
                onOpenNote = { openedUri, openedName ->
                    val tab = OpenTabsStore.Tab(repositoryId, openedUri.toString(), openedName)
                    tabsStore.open(tab)
                    showTab(tab)
                },
                onBack = { navController.popBackStack() },
            )
        }
        composable(
            Routes.EDITOR,
            arguments = listOf(navArgument("searchQuery") { type = NavType.StringType; nullable = true; defaultValue = null }),
        ) { backStackEntry ->
            // Navigation-Compose décode déjà une fois les segments de route lors du
            // matching — ne pas re-décoder ici sous peine de double décodage.
            val args = backStackEntry.arguments ?: return@composable
            val repositoryId = args.getString("repositoryId")?.toLongOrNull() ?: return@composable
            val documentUri = args.getString("documentUri")?.let { Uri.parse(it) } ?: return@composable
            val documentName = args.getString("documentName") ?: documentUri.toString()
            val searchQuery = args.getString("searchQuery")
            LaunchedEffect(repositoryId) { AppSettings.getInstance(application).setLastRepositoryId(repositoryId) }
            EditorScreen(
                repositoryId = repositoryId,
                documentUri = documentUri,
                documentName = documentName,
                application = application,
                initialSearchQuery = searchQuery,
                onBack = { navController.popBackStack() },
                // Suivre un lien Zettelkasten (clic sur `[[cible|zkId]]` dans l'aperçu, ou
                // sur un backlink) REMPLACE l'éditeur actuel dans la pile plutôt que de s'y
                // empiler (round 12quater, retour utilisateur : suivre 3 liens de suite puis
                // faire "retour" repassait par les 3 notes intermédiaires une par une avant
                // de revenir au navigateur — attendu : un seul retour, direct au
                // navigateur, quel que soit le nombre de liens suivis entre-temps).
                // `popUpTo(Routes.EDITOR) { inclusive = true }` retire l'entrée éditeur
                // courante avant d'empiler la nouvelle — il n'y a donc jamais plus d'une
                // seule entrée éditeur sur la pile.
                // Avec les onglets : remplace l'onglet courant (comportement par défaut) ;
                // `onOpenNoteInNewTab` en ouvre un nouveau (clic long sur un lien, aperçu).
                onOpenNote = { openedUri, openedName ->
                    val tab = OpenTabsStore.Tab(repositoryId, openedUri.toString(), openedName)
                    tabsStore.replace(documentUri.toString(), tab)
                    showTab(tab)
                },
                onOpenNoteInNewTab = { openedUri, openedName ->
                    val tab = OpenTabsStore.Tab(repositoryId, openedUri.toString(), openedName)
                    tabsStore.open(tab)
                    showTab(tab)
                },
                onSwitchTab = { tab ->
                    tabsStore.activate(tab.documentUri)
                    showTab(tab)
                },
                onCloseTab = { tab ->
                    val wasActive = tabsStore.activeUri == tab.documentUri
                    val next = tabsStore.close(tab.documentUri)
                    if (wasActive) {
                        if (next != null) showTab(next) else navController.popBackStack()
                    }
                },
                // Réglages accessibles depuis n'importe quelle fiche (retour utilisateur) —
                // simple empilement : "retour" depuis Réglages ramène à la note ouverte.
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                onOpenHelp = { navController.navigate(Routes.HELP) },
                // Graphe local des liens autour de la note ouverte (menu Zettelkasten).
                onOpenGraph = { navController.navigate(Routes.graph(repositoryId, documentUri)) },
                // `#tag` cliqué dans l'aperçu (demande explicite) : ouvre la recherche en mode
                // #Tag pré-remplie avec ce tag, scopée à CE dépôt par défaut (comme les autres
                // points d'entrée de recherche depuis un dépôt — l'utilisateur peut basculer
                // sur "tous les dépôts" via le sélecteur existant s'il y a plus d'un dépôt).
                // Simple empilement (pas de `popUpTo` comme `onOpenNote`) : "retour" depuis la
                // recherche doit ramener à la note qui portait le tag cliqué.
                onOpenTagSearch = { tag ->
                    navController.navigate(Routes.search(repositoryId, initialMode = SearchMode.TAG.name, initialQuery = tag))
                },
            )
        }
    }

    // Greffons et minuteur hors de l'éditeur (qui a les siens).
    val entry by navController.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    if (route != null && route != Routes.EDITOR) {
        val here = if (route == Routes.BROWSER || route == Routes.SEARCH) entry?.arguments?.getString("repositoryId")?.toLongOrNull() else null
        com.zettelium.app.ui.GlobalPlugins(application, here)
        // La liste de fichiers porte la barre d'onglets en bas : le minuteur passe au-dessus.
        val aboveTabs = if (route == Routes.BROWSER && tabsStore.tabs.isNotEmpty()) 52.dp else 0.dp
        Box(Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(12.dp).padding(bottom = aboveTabs)) {
            com.zettelium.app.ui.PluginTimerBar(onInsert = {})
        }
    } else {
        LaunchedEffect(com.zettelium.app.ui.GlobalPluginsRequest.pending) { com.zettelium.app.ui.GlobalPluginsRequest.pending = false }
    }
    }
}
