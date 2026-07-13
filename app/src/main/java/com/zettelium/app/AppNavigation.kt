package com.zettelium.app

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.zettelium.app.ui.BrowserScreen
import com.zettelium.app.ui.EditorScreen
import com.zettelium.app.ui.EditorThemesScreen
import com.zettelium.app.ui.RepositoryPickerScreen
import com.zettelium.app.ui.SearchScreen
import com.zettelium.app.ui.SettingsScreen

private object Routes {
    const val REPOSITORIES = "repositories"
    const val SETTINGS = "settings"
    const val EDITOR_THEMES = "editorThemes"
    const val BROWSER = "browser/{repositoryId}"
    const val SEARCH = "search/{repositoryId}"
    const val EDITOR = "editor/{repositoryId}/{documentUri}/{documentName}"

    fun browser(repositoryId: Long) = "browser/$repositoryId"
    fun search(repositoryId: Long) = "search/$repositoryId"
    fun editor(repositoryId: Long, documentUri: Uri, documentName: String) =
        "editor/$repositoryId/${Uri.encode(documentUri.toString())}/${Uri.encode(documentName)}"
}

@Composable
fun AppNavigation(application: Application, navController: NavHostController = rememberNavController()) {
    NavHost(navController = navController, startDestination = Routes.REPOSITORIES) {
        composable(Routes.REPOSITORIES) {
            RepositoryPickerScreen(
                onOpenRepository = { repository ->
                    navController.navigate(Routes.browser(repository.id))
                },
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                application = application,
                onBack = { navController.popBackStack() },
                onNavigateToEditorThemes = { navController.navigate(Routes.EDITOR_THEMES) },
            )
        }
        composable(Routes.EDITOR_THEMES) {
            EditorThemesScreen(application = application, onBack = { navController.popBackStack() })
        }
        composable(Routes.BROWSER) { backStackEntry ->
            val repositoryId = backStackEntry.arguments
                ?.getString("repositoryId")
                ?.toLongOrNull()
                ?: return@composable
            BrowserScreen(
                repositoryId = repositoryId,
                application = application,
                onOpenNote = { documentUri, documentName ->
                    navController.navigate(Routes.editor(repositoryId, documentUri, documentName))
                },
                onSearch = { navController.navigate(Routes.search(repositoryId)) },
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.SEARCH) { backStackEntry ->
            val repositoryId = backStackEntry.arguments
                ?.getString("repositoryId")
                ?.toLongOrNull()
                ?: return@composable
            SearchScreen(
                repositoryId = repositoryId,
                application = application,
                // `noteRepositoryId` : le résultat cliqué peut appartenir à un AUTRE dépôt que
                // celui d'où l'écran de recherche a été ouvert (portée "tous les dépôts").
                onOpenNote = { noteRepositoryId, documentUri, documentName ->
                    navController.navigate(Routes.editor(noteRepositoryId, documentUri, documentName))
                },
                onBack = { navController.popBackStack() },
            )
        }
        composable(Routes.EDITOR) { backStackEntry ->
            // Navigation-Compose décode déjà une fois les segments de route lors du
            // matching — ne pas re-décoder ici sous peine de double décodage.
            val args = backStackEntry.arguments ?: return@composable
            val repositoryId = args.getString("repositoryId")?.toLongOrNull() ?: return@composable
            val documentUri = args.getString("documentUri")?.let { Uri.parse(it) } ?: return@composable
            val documentName = args.getString("documentName") ?: documentUri.toString()
            EditorScreen(
                repositoryId = repositoryId,
                documentUri = documentUri,
                documentName = documentName,
                application = application,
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
                onOpenNote = { openedUri, openedName ->
                    navController.navigate(Routes.editor(repositoryId, openedUri, openedName)) {
                        popUpTo(Routes.EDITOR) { inclusive = true }
                    }
                },
                // Réglages accessibles depuis n'importe quelle fiche (retour utilisateur) —
                // simple empilement : "retour" depuis Réglages ramène à la note ouverte.
                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
            )
        }
    }
}
