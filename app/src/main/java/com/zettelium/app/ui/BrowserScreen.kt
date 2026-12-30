package com.zettelium.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import android.app.Application
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zettelium.app.R
import com.zettelium.app.data.AppDatabase
import com.zettelium.app.data.Repository
import com.zettelium.app.data.storage.AppSettings
import com.zettelium.app.data.storage.DurableConfigSync
import com.zettelium.app.data.storage.FolderEntry
import com.zettelium.app.data.storage.OpenTabsStore
import com.zettelium.app.data.storage.Indexer
import com.zettelium.app.data.storage.LinkRepair
import com.zettelium.app.data.storage.NoteFavoritesStore
import com.zettelium.app.data.storage.RepoSettingsFile
import com.zettelium.app.data.storage.NoteFile
import com.zettelium.app.data.storage.NoteShortcuts
import com.zettelium.app.data.storage.NoteSortOrder
import com.zettelium.app.data.storage.SafRepositoryAccess
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface BrowserState {
    data object Loading : BrowserState
    data object RepositoryUnavailable : BrowserState
    data class Loaded(
        val repository: Repository,
        val folders: List<FolderEntry>,
        val files: List<NoteFile>,
        /** Chemin depuis la racine du dépôt jusqu'au dossier courant (vide = racine) — round 11bis, "gérer les sous-dossiers". */
        val path: List<FolderEntry>,
        val images: List<NoteFile> = emptyList(),
    ) : BrowserState
}

class BrowserViewModel(
    application: Application,
    private val repositoryId: Long,
) : AndroidViewModel(application) {
    var state: BrowserState by mutableStateOf(BrowserState.Loading)
        private set

    var isRepairingLinks: Boolean by mutableStateOf(false)
        private set

    /** Tous les dépôts enregistrés — destinations possibles d'un déplacement de note (voir [moveNote]). */
    var repositories: List<Repository> by mutableStateOf(emptyList())
        private set

    private var repository: Repository? = null

    // --- Favoris (clic long, "comme renommer/déplacer/supprimer") -------------------------
    // Voir `NoteFavoritesStore` : clé = URI SAF du document, survit à une désinstallation
    // via `DurableConfigSync`. `favoriteUris` est une copie observable Compose du store
    // (le store lui-même n'est pas du `State`) — recopiée après chaque mutation.
    private val favoritesStore = NoteFavoritesStore.getInstance(application)
    var favoriteUris: Set<String> by mutableStateOf(favoritesStore.snapshot())
        private set

    fun isFavorite(file: NoteFile): Boolean = file.uri.toString() in favoriteUris

    /** Chemin relatif au dépôt d'une note du dossier affiché (clé de `zettelium.json`). */
    private fun relativePathOf(loaded: BrowserState.Loaded, name: String): String =
        (loaded.path.map { it.name } + name).joinToString("/")

    private fun updateFavoritesFile(repo: Repository, transform: (MutableSet<String>) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch(Dispatchers.IO) {
            RepoSettingsFile.updateFavorites(app, Uri.parse(repo.treeUri), transform)
        }
    }

    /** Aligne les favoris locaux (URI) sur `zettelium.json` (chemins), après l'indexation qui
     *  fournit la correspondance chemin/URI ; sans fichier, le crée depuis les favoris locaux. */
    private suspend fun syncFavoritesWithFile(repo: Repository) {
        val app = getApplication<Application>()
        val notes = AppDatabase.getInstance(app).noteDao().getAllForRepository(repo.id)
        fun pathOf(n: com.zettelium.app.data.Note) = if (n.folderPath.isEmpty()) n.fileName else "${n.folderPath}/${n.fileName}"
        val fromFile = RepoSettingsFile.readFavorites(app, Uri.parse(repo.treeUri))
        if (fromFile == null) {
            val local = notes.filter { it.documentUri in favoritesStore.snapshot() }.map { pathOf(it) }
            if (local.isNotEmpty()) RepoSettingsFile.updateFavorites(app, Uri.parse(repo.treeUri)) { it.addAll(local) }
            return
        }
        var changed = false
        for (n in notes) {
            val want = pathOf(n) in fromFile
            if (want != (n.documentUri in favoritesStore.snapshot())) {
                favoritesStore.setFavorite(n.documentUri, want)
                changed = true
            }
        }
        if (changed) withContext(Dispatchers.Main) { notifyFavoritesChanged() }
    }

    fun toggleFavorite(file: NoteFile) {
        val loaded = state as? BrowserState.Loaded
        val now = favoritesStore.toggle(file.uri.toString())
        notifyFavoritesChanged()
        if (loaded != null) {
            val path = relativePathOf(loaded, file.name)
            updateFavoritesFile(loaded.repository) { if (now) it.add(path) else it.remove(path) }
        }
    }

    /** Après toute mutation de [favoritesStore] : rafraîchit la copie observable, planifie
     *  l'export durable, et reconstruit les raccourcis d'application dynamiques (voir
     *  `NoteShortcuts`) — factorisé, appelé depuis [toggleFavorite]/[deleteNote]/
     *  [renameNote]/[moveNote]. */
    private fun notifyFavoritesChanged() {
        val app = getApplication<Application>()
        favoriteUris = favoritesStore.snapshot()
        DurableConfigSync.scheduleStateExport(app)
        viewModelScope.launch(Dispatchers.IO) { NoteShortcuts.refreshFavoriteShortcuts(app) }
    }

    init {
        val app = getApplication<Application>()
        // Une seule coroutine (avant : deux, chacune refaisant son propre aller-retour
        // Room vers `repositoryDao().getById`) — réutilise `repository` pour l'indexation,
        // lancée seulement après avoir affiché la liste, pour réduire le travail
        // concurrent au moment précis où l'utilisateur commence à faire défiler l'écran.
        viewModelScope.launch {
            val repo = AppDatabase.getInstance(app).repositoryDao().getById(repositoryId)
            if (repo == null) {
                state = BrowserState.RepositoryUnavailable
                return@launch
            }
            repository = repo
            loadFolder(emptyList())
            // Réindexation "au scan de dépôt" (PLAN.md phase 4) : rattrape les fichiers
            // ajoutés/modifiés/retirés hors de l'app depuis la dernière ouverture — récursive
            // (round 11bis), couvre les sous-dossiers pour la recherche/les backlinks.
            launch(Dispatchers.IO) {
                Indexer(app).indexRepository(repo)
                runCatching { syncFavoritesWithFile(repo) }
            }
            // Liste des dépôts (destinations de déplacement) — chargée après l'affichage de la
            // liste pour ne pas alourdir le moment critique du premier rendu/défilement.
            repositories = withContext(Dispatchers.IO) {
                AppDatabase.getInstance(app).repositoryDao().getAllOnce()
            }
        }
    }

    /** Charge le contenu d'un dossier (racine si [path] vide) et met à jour [state]. */
    private fun loadFolder(path: List<FolderEntry>) {
        val repo = repository ?: return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val contents = withContext(Dispatchers.IO) {
                SafRepositoryAccess(app, Uri.parse(repo.treeUri)).listChildren(path.lastOrNull()?.documentId)
            }
            state = BrowserState.Loaded(repo, contents.folders, contents.files, path, contents.images)
        }
    }

    /** Navigue dans [folder] (ajoute au chemin courant et recharge). */
    fun navigateInto(folder: FolderEntry) {
        val current = (state as? BrowserState.Loaded)?.path ?: return
        loadFolder(current + folder)
    }

    /** Relit le contenu du dossier actuellement affiché — rattrape un changement fait hors de
     *  l'appli (sync, autre appli, `git pull`...) sans quitter/rentrer dans l'écran. Mécanisme
     *  unifié avec desktop/web (round "inventaire d'UI comparable", demande explicite de
     *  l'utilisateur) : relecture seule, ne relance PAS la réindexation recherche/tags/
     *  backlinks (déjà faite à l'ouverture du dépôt, voir `init`), comme desktop. */
    fun refresh() {
        val current = (state as? BrowserState.Loaded)?.path ?: return
        loadFolder(current)
    }

    /** Remonte d'un niveau — `false` si déjà à la racine (l'appelant doit alors quitter l'écran). */
    fun navigateUp(): Boolean {
        val current = (state as? BrowserState.Loaded)?.path ?: return false
        if (current.isEmpty()) return false
        loadFolder(current.dropLast(1))
        return true
    }

    /**
     * Action manuelle "réparer les liens" (PLAN.md section 5) : scan complet du dépôt.
     * [isRepairingLinks] pilote un indicateur visuel dans la barre d'appli — sans lui,
     * l'action (qui relit le contenu de chaque note du dépôt, potentiellement plusieurs
     * secondes sur un gros dépôt) semblait "ne rien faire" tant qu'aucun résultat
     * n'apparaissait.
     */
    fun repairLinks(onResult: (Int) -> Unit) {
        if (isRepairingLinks) return
        val app = getApplication<Application>()
        isRepairingLinks = true
        viewModelScope.launch {
            val count = withContext(Dispatchers.IO) { LinkRepair(app).repairAllLinks(repositoryId) }
            isRepairingLinks = false
            onResult(count)
        }
    }

    /**
     * Crée une nouvelle note vide dans le dossier actuellement affiché (racine ou
     * sous-dossier, voir [BrowserState.Loaded.path] — round 11bis, "gérer les
     * sous-dossiers") puis l'ouvre directement dans l'éditeur via [onCreated] — pas de
     * retour au navigateur entre les deux, à la différence de writhdeck-android qui se
     * contente de rafraîchir la liste.
     */
    fun createNote(name: String, onCreated: (Uri, String) -> Unit) {
        val loaded = state as? BrowserState.Loaded ?: return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val uri = withContext(Dispatchers.IO) {
                SafRepositoryAccess(app, Uri.parse(loaded.repository.treeUri))
                    .createNoteFile(name, loaded.path.lastOrNull()?.documentId)
            } ?: return@launch
            val fileName = withContext(Dispatchers.IO) {
                androidx.documentfile.provider.DocumentFile.fromSingleUri(app, uri)?.name
            } ?: name
            // Indexe immédiatement avec le bon `folderPath` (dossier actuellement affiché) —
            // sans ça la note reste sans ligne Room jusqu'au prochain reindex complet, et
            // `EditorViewModel.save`'s réindexation incrémentale la ferait apparaître à la
            // racine (aucune ligne existante à préserver via `getByUri`).
            val folderPath = loaded.path.joinToString("/") { it.name }
            val template = withContext(Dispatchers.IO) {
                val globalId = AppSettings.getInstance(app).globalPluginsRepositoryId.value
                val globalTree = globalId?.takeIf { it != loaded.repository.id }
                    ?.let { AppDatabase.getInstance(app).repositoryDao().getById(it)?.treeUri }
                val built = runCatching {
                    com.zettelium.app.plugin.NoteTemplate.build(app, loaded.repository.treeUri, globalTree, fileName.substringBeforeLast('.'))
                }.getOrNull()
                if (built != null && built.text.isNotEmpty()) {
                    runCatching { SafRepositoryAccess.writeDocument(app, uri, built.text) }
                        .onSuccess { com.zettelium.app.data.storage.NoteCursorStore.getInstance(app).saveCursor(uri.toString(), built.cursor) }
                }
                built
            }
            withContext(Dispatchers.IO) {
                Indexer(app).indexNote(loaded.repository.id, uri, fileName, content = template?.text.orEmpty(), folderPath = folderPath)
            }
            template?.outdatedFor?.let {
                android.widget.Toast.makeText(app, app.getString(R.string.plugins_needs_newer_app, it), android.widget.Toast.LENGTH_LONG).show()
            }
            val current = state as? BrowserState.Loaded ?: return@launch
            state = current.copy(files = current.files + NoteFile(uri, fileName, System.currentTimeMillis()))
            onCreated(uri, fileName)
        }
    }

    /**
     * Supprime une note (clic long sur un fichier dans `BrowserScreen`, après
     * confirmation) — suppression SAF puis réindexation complète du dépôt en
     * arrière-plan pour purger la note (et ses backlinks) de Room/FTS, cohérent
     * avec "Room = projection reconstructible" (CLAUDE.md) plutôt qu'une suppression
     * ciblée par URI dans chaque table.
     */
    fun deleteNote(file: NoteFile) {
        val loaded = state as? BrowserState.Loaded ?: return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val deleted = withContext(Dispatchers.IO) {
                SafRepositoryAccess(app, Uri.parse(loaded.repository.treeUri)).deleteNoteFile(file.uri)
            }
            if (!deleted) return@launch
            val current = state as? BrowserState.Loaded ?: return@launch
            state = current.copy(files = current.files.filterNot { it.uri == file.uri })
            // Nettoie le favori éventuel de la note supprimée — sinon son URI reste
            // indéfiniment dans `NoteFavoritesStore`, une entrée orpheline qui n'a plus
            // aucune note derrière elle.
            favoritesStore.setFavorite(file.uri.toString(), false)
            notifyFavoritesChanged()
            relativePathOf(loaded, file.name).let { p -> updateFavoritesFile(loaded.repository) { it.remove(p) } }
            OpenTabsStore.getInstance(app).close(file.uri.toString())
            launch(Dispatchers.IO) { Indexer(app).indexRepository(current.repository) }
        }
    }

    /**
     * Renomme un fichier note (clic long dans `BrowserScreen`) — renommage SAF (l'URI du
     * document change) puis réindexation complète du dépôt en arrière-plan pour propager le
     * nouveau nom/URI à Room/FTS et aux backlinks, cohérent avec "Room = projection
     * reconstructible" (CLAUDE.md), comme [deleteNote].
     */
    fun renameNote(file: NoteFile, newName: String) {
        val loaded = state as? BrowserState.Loaded ?: return
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val newUri = withContext(Dispatchers.IO) {
                SafRepositoryAccess(app, Uri.parse(loaded.repository.treeUri)).renameNoteFile(file.uri, trimmed)
            } ?: return@launch
            val newName = withContext(Dispatchers.IO) {
                androidx.documentfile.provider.DocumentFile.fromSingleUri(app, newUri)?.name
            } ?: trimmed
            val current = state as? BrowserState.Loaded ?: return@launch
            state = current.copy(
                files = current.files.map {
                    if (it.uri == file.uri) NoteFile(newUri, newName, it.lastModified) else it
                },
            )
            // Le favori (clé = URI) suit la note à travers son renommage — sinon il
            // "disparaîtrait" silencieusement (nouvelle URI absente de `NoteFavoritesStore`).
            favoritesStore.rekey(file.uri.toString(), newUri.toString())
            notifyFavoritesChanged()
            val oldPath = relativePathOf(loaded, file.name)
            val newPath = relativePathOf(loaded, newName)
            updateFavoritesFile(current.repository) { if (it.remove(oldPath)) it.add(newPath) }
            OpenTabsStore.getInstance(app).let { tabs ->
                if (tabs.tabs.any { it.documentUri == file.uri.toString() }) {
                    tabs.replace(file.uri.toString(), OpenTabsStore.Tab(current.repository.id, newUri.toString(), newName))
                }
            }
            launch(Dispatchers.IO) { Indexer(app).indexRepository(current.repository) }
        }
    }

    /**
     * Déplace une note vers un sous-dossier (du dépôt courant) ou vers un autre dépôt
     * (demande utilisateur). Implémenté par **copie du contenu + suppression de la source**
     * plutôt que `DocumentsContract.moveDocument` : ce dernier n'est pas garanti entre deux
     * arbres SAF distincts (deux dépôts = deux `treeUri`, potentiellement deux providers),
     * alors que lire/créer/écrire/supprimer fonctionne uniformément. L'URI change (nouveau
     * document) ; Room se resynchronise par réindexation complète de la source ET de la
     * destination (projection reconstructible, CLAUDE.md). [onResult] : `true` si déplacé.
     */
    /** Résultat de [moveNote] : distingue un échec réel (rien n'a changé) d'un succès partiel
     * (copié à destination mais l'original n'a pas pu être supprimé — la note existe alors
     * en double, ce qui n'est PAS la même situation qu'un échec total pour l'utilisateur). */
    enum class MoveOutcome { MOVED, COPIED_BUT_SOURCE_KEPT, FAILED }

    fun moveNote(
        file: NoteFile,
        targetRepository: Repository,
        targetParentDocumentId: String?,
        onResult: (MoveOutcome) -> Unit,
    ) {
        val loaded = state as? BrowserState.Loaded ?: return onResult(MoveOutcome.FAILED)
        val sourceRepository = loaded.repository
        val app = getApplication<Application>()
        viewModelScope.launch {
            val (outcome, newUri) = withContext(Dispatchers.IO) {
                val content = runCatching { SafRepositoryAccess.readDocument(app, file.uri) }.getOrNull()
                    ?: return@withContext MoveOutcome.FAILED to null
                val newUri = SafRepositoryAccess(app, Uri.parse(targetRepository.treeUri))
                    .createNoteFile(file.name, targetParentDocumentId) ?: return@withContext MoveOutcome.FAILED to null
                runCatching { SafRepositoryAccess.writeDocument(app, newUri, content) }
                    .getOrElse { return@withContext MoveOutcome.FAILED to null }
                // Ne supprime la source qu'après une écriture réussie de la destination — sinon
                // une erreur en cours de route perdrait la note. Si la suppression échoue à ce
                // stade, la copie à destination existe déjà : ce n'est plus un échec total, mais
                // un doublon à signaler distinctement (pas "réessayez", qui créerait un 2e doublon).
                val sourceDeleted = SafRepositoryAccess(app, Uri.parse(sourceRepository.treeUri)).deleteNoteFile(file.uri)
                (if (sourceDeleted) MoveOutcome.MOVED else MoveOutcome.COPIED_BUT_SOURCE_KEPT) to newUri
            }
            if (outcome == MoveOutcome.FAILED) return@launch onResult(MoveOutcome.FAILED)
            val current = state as? BrowserState.Loaded ?: return@launch onResult(outcome)
            // Ne retire la source de la liste affichée que si elle a réellement disparu.
            if (outcome == MoveOutcome.MOVED) {
                state = current.copy(files = current.files.filterNot { it.uri == file.uri })
                // Le favori (clé = URI) suit la note déplacée — seulement pour un déplacement
                // COMPLET (MOVED) : en cas de COPIED_BUT_SOURCE_KEPT, la source existe encore
                // sous son URI d'origine, son éventuel favori doit y rester, pas être dupliqué
                // sur la copie.
                OpenTabsStore.getInstance(app).close(file.uri.toString())
                if (newUri != null) {
                    favoritesStore.rekey(file.uri.toString(), newUri.toString())
                    notifyFavoritesChanged()
                }
            }
            val sourcePath = relativePathOf(loaded, file.name)
            launch(Dispatchers.IO) {
                Indexer(app).indexRepository(sourceRepository)
                if (targetRepository.id != sourceRepository.id) Indexer(app).indexRepository(targetRepository)
                if (outcome == MoveOutcome.MOVED && newUri != null) {
                    // Le chemin d'arrivée vient de l'index (l'ID de dossier SAF est opaque).
                    val moved = AppDatabase.getInstance(app).noteDao().getByUri(targetRepository.id, newUri.toString())
                    val newPath = moved?.let { if (it.folderPath.isEmpty()) it.fileName else "${it.folderPath}/${it.fileName}" }
                    val sourceTree = Uri.parse(sourceRepository.treeUri)
                    var had = false
                    RepoSettingsFile.updateFavorites(app, sourceTree) { had = it.remove(sourcePath) }
                    if (had && newPath != null) {
                        RepoSettingsFile.updateFavorites(app, Uri.parse(targetRepository.treeUri)) { it.add(newPath) }
                    }
                }
            }
            onResult(outcome)
        }
    }

    /**
     * Duplique une note dans le MÊME dossier (menu d'actions du clic long, "comme
     * zettelium-web" round 15) — `<base>_copy<ext>` (suffixe inséré avant la dernière
     * extension). Vérifie la collision de nom AVANT de créer (contre [BrowserState.Loaded
     * .files], le dossier affiché — toujours celui de [file] ici, contrairement à
     * zettelium-web où le fichier ciblé peut venir d'un résultat de recherche récursive) :
     * `SafRepositoryAccess.createNoteFile`/`DocumentsContract.createDocument` auto-suffixe
     * silencieusement (`" (1)"`, etc.) en cas de collision plutôt que d'échouer — piège déjà
     * documenté (voir `DurableConfigSync`, les doublons `zettelium (N).ini`) — donc on
     * bloque explicitement avec un message dédié plutôt que de laisser faire.
     */
    enum class DuplicateOutcome { DUPLICATED, ALREADY_EXISTS, FAILED }

    fun duplicateNote(file: NoteFile, onResult: (DuplicateOutcome) -> Unit) {
        val loaded = state as? BrowserState.Loaded ?: return onResult(DuplicateOutcome.FAILED)
        val dotIndex = file.name.lastIndexOf('.')
        val base = if (dotIndex > 0) file.name.substring(0, dotIndex) else file.name
        val ext = if (dotIndex > 0) file.name.substring(dotIndex) else ""
        val newName = "${base}_copy$ext"
        if (loaded.files.any { it.name.equals(newName, ignoreCase = true) }) {
            onResult(DuplicateOutcome.ALREADY_EXISTS)
            return
        }
        val app = getApplication<Application>()
        viewModelScope.launch {
            val copied = withContext(Dispatchers.IO) {
                val content = runCatching { SafRepositoryAccess.readDocument(app, file.uri) }.getOrNull()
                    ?: return@withContext null
                val uri = SafRepositoryAccess(app, Uri.parse(loaded.repository.treeUri))
                    .createNoteFile(newName, loaded.path.lastOrNull()?.documentId) ?: return@withContext null
                runCatching { SafRepositoryAccess.writeDocument(app, uri, content) }.getOrElse { return@withContext null }
                uri to content
            }
            if (copied == null) {
                onResult(DuplicateOutcome.FAILED)
                return@launch
            }
            val (uri, content) = copied
            val actualName = withContext(Dispatchers.IO) {
                androidx.documentfile.provider.DocumentFile.fromSingleUri(app, uri)?.name
            } ?: newName
            // Indexée immédiatement (même raisonnement que `createNote`) — sinon la copie
            // reste sans ligne Room jusqu'au prochain reindex complet.
            val folderPath = loaded.path.joinToString("/") { it.name }
            withContext(Dispatchers.IO) {
                Indexer(app).indexNote(loaded.repository.id, uri, actualName, content = content, folderPath = folderPath)
            }
            val current = state as? BrowserState.Loaded ?: return@launch
            state = current.copy(files = current.files + NoteFile(uri, actualName, System.currentTimeMillis()))
            onResult(DuplicateOutcome.DUPLICATED)
        }
    }

    /** Renomme le dépôt (préférence d'affichage, pas le dossier SAF lui-même). Ignore un nom vide ou inchangé. */
    fun renameRepository(newName: String) {
        val repository = (state as? BrowserState.Loaded)?.repository ?: return
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed == repository.displayName) return
        updateRepository(repository.copy(displayName = trimmed))
    }

    fun setIncludeExtensionInLinks(enabled: Boolean) {
        val repository = (state as? BrowserState.Loaded)?.repository ?: return
        updateRepository(repository.copy(includeExtensionInLinks = enabled))
    }

    // "Couleur du dépôt"/"Retirer le dépôt" dans "Options du dépôt" — round "inventaire d'UI
    // comparable", demande explicite de l'utilisateur : disponibles jusqu'ici seulement
    // depuis le menu "⋮" par ligne de `RepositoryPickerScreen` (voir son propre ViewModel),
    // maintenant aussi accessibles sans quitter le dépôt qu'on est en train de parcourir.

    fun setColorTag(colorTag: String?) {
        val repository = (state as? BrowserState.Loaded)?.repository ?: return
        updateRepository(repository.copy(colorTag = colorTag))
    }

    /** Retire ce dépôt — même nettoyage d'index que `RepositoryPickerViewModel
     *  .removeRepository` (notes/FTS orphelins sinon, pas de contrainte FK/cascade). [onRemoved]
     *  doit faire quitter cet écran : le dépôt affiché n'existe plus après cet appel. */
    fun removeRepository(onRemoved: () -> Unit) {
        val repository = (state as? BrowserState.Loaded)?.repository ?: return
        val app = getApplication<Application>()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val database = AppDatabase.getInstance(app)
                database.noteDao().deleteFtsForRepository(repository.id)
                database.noteDao().deleteNotesForRepository(repository.id)
                database.repositoryDao().delete(repository)
            }
            DurableConfigSync.scheduleStateExport(app)
            onRemoved()
        }
    }

    // `state` n'est pas réactif (chargé une fois via une coroutine, pas un Flow Room comme
    // `RepositoryPickerViewModel.repositories`) — toute écriture DB faite depuis cet écran
    // doit donc aussi mettre à jour `state` à la main pour que l'UI reflète le changement.
    private fun updateRepository(updated: Repository) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                AppDatabase.getInstance(getApplication()).repositoryDao().update(updated)
            }
            val current = state as? BrowserState.Loaded ?: return@launch
            if (current.repository.id == updated.id) state = current.copy(repository = updated)
            // Renommer touche la liste des noms de dépôts miroitée dans le fichier d'état
            // durable (round 11) — voir DurableConfigSync.
            DurableConfigSync.scheduleStateExport(getApplication())
        }
    }

    class Factory(
        private val application: Application,
        private val repositoryId: Long,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            BrowserViewModel(application, repositoryId) as T
    }
}

/** Navigateur de fichiers d'un dépôt : liste des notes (txt/t2t/md) à la racine, via SAF. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun BrowserScreen(
    repositoryId: Long,
    application: Application,
    onOpenNote: (Uri, String) -> Unit,
    onSearch: () -> Unit,
    onBack: () -> Unit,
    // Onglet de note ouvert (bande du bas) : le rouvre dans l'éditeur, même s'il est d'un autre dépôt.
    onOpenTab: (OpenTabsStore.Tab) -> Unit,
    // Non nul seulement en arrivant depuis le raccourci d'application "Nouvelle note"
    // (voir `NoteShortcuts`/`MainActivity`) : ouvre le dialogue de nouvelle note dès
    // l'affichage, plutôt que de laisser l'utilisateur retaper le "+" — même convention
    // que `initialSearchQuery` sur l'écran éditeur (round 24).
    initialShowNewNoteDialog: Boolean = false,
    onOpenSettings: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    viewModel: BrowserViewModel = viewModel(
        factory = BrowserViewModel.Factory(application, repositoryId),
    ),
) {
    HideKeyboardOnEnter()
    val state = viewModel.state
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val folderCounts by remember(application) {
        AppDatabase.getInstance(application).noteDao().observeFolderCounts()
            .map { com.zettelium.app.data.FolderCounts.aggregate(it) }
    }.collectAsState(initial = emptyMap())
    val settings = AppSettings.getInstance(application)
    val sortOrder by settings.noteSortOrder
    val favoritesFirst by settings.noteSortFavoritesFirst
    var showSortMenu by remember { mutableStateOf(false) }
    var showOptionsMenu by remember { mutableStateOf(false) }
    var showOptionsRename by remember { mutableStateOf(false) }
    var showImageManager by remember { mutableStateOf(false) }
    var showOptionsColorPicker by remember { mutableStateOf(false) }
    var showOptionsRemoveConfirm by remember { mutableStateOf(false) }
    var showNewNoteDialog by remember { mutableStateOf(initialShowNewNoteDialog) }
    var fileForActions by remember { mutableStateOf<NoteFile?>(null) }
    var imageShown by remember { mutableStateOf<NoteFile?>(null) }
    val listImages by com.zettelium.app.data.storage.AppSettings.getInstance(androidx.compose.ui.platform.LocalContext.current).listImages
    val ageTintOn by settings.ageTint
    val ageD1 by settings.ageDay1
    val ageD2 by settings.ageDay2
    val ageD3 by settings.ageDay3
    val ageDays = listOf(ageD1, ageD2, ageD3)
    androidx.compose.runtime.LaunchedEffect(listImages) { viewModel.refresh() }
    var fileToRename by remember { mutableStateOf<NoteFile?>(null) }
    var fileToMove by remember { mutableStateOf<NoteFile?>(null) }
    var fileToDelete by remember { mutableStateOf<NoteFile?>(null) }
    val folderCountDesc = stringResource(R.string.folder_count_desc)
    val noteMovedText = stringResource(R.string.browser_move_note_done)
    val noteMoveFailedText = stringResource(R.string.browser_move_note_failed)
    val noteMovePartialText = stringResource(R.string.browser_move_note_partial)
    val noteDuplicatedTemplate = stringResource(R.string.browser_duplicate_note_done)
    val noteDuplicateExistsText = stringResource(R.string.browser_duplicate_note_exists)
    val noteDuplicateFailedText = stringResource(R.string.browser_duplicate_note_failed)
    // Résolus ici (contexte composable) — le callback de résultat de `repairLinks` s'exécute
    // dans une coroutine, pas pendant la composition, `stringResource` n'y est pas appelable.
    val linksRepairedTemplate = stringResource(R.string.browser_links_repaired)
    val linksUpToDateText = stringResource(R.string.browser_links_up_to_date)
    // Une seule instance pour toute la liste (pas une par ligne) : `DateFormat` est coûteux à
    // construire (recherche de données de locale) — le reconstruire à chaque recomposition de
    // chaque `ListItem` aurait ajouté du travail inutile à un écran déjà signalé comme peu
    // fluide au défilement (retour utilisateur, comparaison avec Markor).
    val dateFormatter = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, Locale.getDefault()) }
    fun formatLastModified(epochMillis: Long): String = dateFormatter.format(Date(epochMillis))

    // Bouton retour (flèche de la barre d'appli ET bouton/geste retour Android) : dans un
    // sous-dossier, remonte d'un niveau (comme un gestionnaire de fichiers classique) au
    // lieu de quitter le navigateur — round 11bis, "gérer les sous-dossiers".
    // `navigateUp()` renvoie `false` à la racine, seul cas où on quitte réellement l'écran.
    fun handleBack() {
        if (!viewModel.navigateUp()) onBack()
    }
    BackHandler(onBack = ::handleBack)

    // Tri (PLAN.md phase 6bis, retour utilisateur) : `listChildren()` renvoie déjà les
    // fichiers triés par nom, donc NAME ne coûte rien de plus ; LAST_MODIFIED trie sur le
    // champ déjà récupéré par la requête SAF groupée, pas de requête supplémentaire.
    val favoriteUris = viewModel.favoriteUris
    val sortedFiles = remember(state, sortOrder, favoritesFirst, favoriteUris) {
        when (val loaded = state as? BrowserState.Loaded) {
            null -> emptyList()
            else -> {
                val sorted = when (sortOrder) {
                    NoteSortOrder.NAME -> loaded.files
                    NoteSortOrder.LAST_MODIFIED -> loaded.files.sortedByDescending { it.lastModified }
                }
                // Tri stable : l'ordre nom/date est conservé au sein des favoris et des autres.
                if (favoritesFirst) sorted.sortedByDescending { it.uri.toString() in favoriteUris } else sorted
            }
        }
    }

    // Teinte la barre d'appli avec la couleur d'identification du dépôt (PLAN.md phase 6,
    // "réglages par dépôt") — pas de propagation à Editor/Search pour limiter la portée
    // du changement, ce sont ceux-ci qui ne chargent pas déjà l'objet Repository.
    val colorTag = (state as? BrowserState.Loaded)?.repository?.colorTag
    val topBarColors = if (colorTag != null) {
        val tint = parseColorTag(colorTag)
        val onTint = readableTextColor(tint)
        TopAppBarDefaults.centerAlignedTopAppBarColors(
            containerColor = tint,
            titleContentColor = onTint,
            navigationIconContentColor = onTint,
            actionIconContentColor = onTint,
        )
    } else {
        TopAppBarDefaults.centerAlignedTopAppBarColors()
    }

    // Titre : nom du dossier courant en sous-dossier, nom du dépôt à la racine — donne le
    // contexte de navigation sans avoir besoin d'un fil d'Ariane séparé dans la barre.
    val loadedState = state as? BrowserState.Loaded
    val title = loadedState?.path?.lastOrNull()?.name
        ?: loadedState?.repository?.displayName
        ?: stringResource(R.string.browser_default_title)

    val tabsStore = remember { OpenTabsStore.getInstance(application) }
    val tabsEnabled by com.zettelium.app.data.storage.AppSettings.getInstance(application).tabsEnabled
    val imeInsetsForTabs = androidx.compose.foundation.layout.WindowInsets.ime
    val densityForTabs = androidx.compose.ui.platform.LocalDensity.current
    val imeVisible by remember { androidx.compose.runtime.derivedStateOf { imeInsetsForTabs.getBottom(densityForTabs) > 0 } }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (tabsEnabled && tabsStore.tabs.isNotEmpty() && !imeVisible) {
                EditorTabBar(
                    tabs = tabsStore.tabs,
                    activeUri = null,
                    onSelect = onOpenTab,
                    onClose = { tab -> tabsStore.close(tab.documentUri) },
                    onNew = null,
                    onCloseOthers = { tab -> tabsStore.closeOthers(tab.documentUri) },
                )
            }
        },
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(title) },
                colors = topBarColors,
                navigationIcon = {
                    IconButton(onClick = ::handleBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    IconButton(onClick = { showSortMenu = true }) {
                        Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = stringResource(R.string.browser_sort_desc))
                    }
                    DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.browser_sort_name)) },
                            leadingIcon = {
                                if (sortOrder == NoteSortOrder.NAME) Icon(Icons.Filled.Check, contentDescription = null)
                            },
                            onClick = {
                                settings.setNoteSortOrder(NoteSortOrder.NAME)
                                showSortMenu = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.browser_sort_last_modified)) },
                            leadingIcon = {
                                if (sortOrder == NoteSortOrder.LAST_MODIFIED) Icon(Icons.Filled.Check, contentDescription = null)
                            },
                            onClick = {
                                settings.setNoteSortOrder(NoteSortOrder.LAST_MODIFIED)
                                showSortMenu = false
                            },
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.browser_sort_favorites_first)) },
                            leadingIcon = {
                                if (favoritesFirst) Icon(Icons.Filled.Check, contentDescription = null)
                            },
                            onClick = {
                                settings.setNoteSortFavoritesFirst(!favoritesFirst)
                                showSortMenu = false
                            },
                        )
                    }
                    IconButton(onClick = onSearch) {
                        Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.browser_search_desc))
                    }
                    // Bouton "options du dépôt" à l'extrême droite (demande utilisateur) : regroupe
                    // renommer/réparer les liens/préférence d'extension plutôt qu'une icône clé à
                    // molette isolée dont l'intitulé n'était pas explicite.
                    Box {
                        IconButton(onClick = { showOptionsMenu = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.browser_options_desc))
                        }
                        val repository = (state as? BrowserState.Loaded)?.repository
                        DropdownMenu(expanded = showOptionsMenu && repository != null, onDismissRequest = { showOptionsMenu = false }) {
                            if (repository != null) {
                                fun entry(action: () -> Unit): () -> Unit = {
                                    showOptionsMenu = false
                                    action()
                                }
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.browser_options_rename_repo)) },
                                    leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                                    onClick = entry { showOptionsRename = true },
                                )
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            stringResource(
                                                if (viewModel.isRepairingLinks) R.string.browser_options_repairing
                                                else R.string.browser_options_repair_links,
                                            ),
                                        )
                                    },
                                    leadingIcon = { Icon(Icons.Filled.Build, contentDescription = null) },
                                    enabled = !viewModel.isRepairingLinks,
                                    onClick = entry {
                                        viewModel.repairLinks { count ->
                                            coroutineScope.launch {
                                                snackbarHostState.showSnackbar(
                                                    if (count > 0) String.format(linksRepairedTemplate, count) else linksUpToDateText,
                                                )
                                            }
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.image_manager_menu_repo)) },
                                    leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null) },
                                    onClick = entry { showImageManager = true },
                                )
                                // La case reste dans le menu ouvert, pour voir son nouvel état.
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.browser_options_include_extension)) },
                                    leadingIcon = {
                                        Icon(
                                            if (repository.includeExtensionInLinks) Icons.Filled.CheckBox
                                            else Icons.Filled.CheckBoxOutlineBlank,
                                            contentDescription = null,
                                        )
                                    },
                                    onClick = { viewModel.setIncludeExtensionInLinks(!repository.includeExtensionInLinks) },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.repo_picker_color_desc)) },
                                    leadingIcon = { Icon(Icons.Filled.Palette, contentDescription = null) },
                                    onClick = entry { showOptionsColorPicker = true },
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.editor_plugins)) },
                                    leadingIcon = { Icon(Icons.Filled.Build, contentDescription = null) },
                                    onClick = entry { GlobalPluginsRequest.pending = true },
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.settings_title)) },
                                    leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                                    onClick = entry(onOpenSettings),
                                )
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.help_title)) },
                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null) },
                                    onClick = entry(onOpenHelp),
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.repo_picker_remove_desc)) },
                                    leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                    onClick = entry { showOptionsRemoveConfirm = true },
                                )
                            }
                        }
                    }
                    // Unifié avec desktop/web (round "inventaire d'UI comparable") — relit le
                    // dossier courant, rattrape un changement fait hors de l'appli.
                    IconButton(onClick = { viewModel.refresh() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.browser_refresh_desc))
                    }
                },
            )
        },
        floatingActionButton = {
            if (state is BrowserState.Loaded) {
                FloatingActionButton(onClick = { showNewNoteDialog = true }) {
                    Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.browser_new_note_desc))
                }
            }
        },
    ) { padding ->
        when (state) {
            is BrowserState.Loading -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(padding),
                    verticalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.padding(24.dp))
                }
            }

            is BrowserState.RepositoryUnavailable -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(stringResource(R.string.browser_unavailable))
                }
            }

            is BrowserState.Loaded -> {
                if (state.folders.isEmpty() && sortedFiles.isEmpty() && state.images.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(stringResource(R.string.browser_empty))
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
                        // Sous-dossiers d'abord (round 11bis, "gérer les sous-dossiers") — toujours
                        // triés par nom, comme un gestionnaire de fichiers classique ; pas concernés
                        // par le tri nom/date des notes, qui ne s'applique qu'aux fichiers.
                        items(state.folders, key = { "folder:${it.documentId}" }) { folder ->
                            ListItem(
                                headlineContent = { Text(folder.name) },
                                leadingContent = { Icon(Icons.Filled.Folder, contentDescription = null) },
                                trailingContent = {
                                    val folderPath = (state.path.map { it.name } + folder.name).joinToString("/")
                                    val n = folderCounts[repositoryId to folderPath] ?: 0
                                    Text(
                                        n.toString(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.semantics { contentDescription = String.format(folderCountDesc, n) },
                                    )
                                },
                                modifier = Modifier.clickable { viewModel.navigateInto(folder) },
                            )
                        }
                        items(sortedFiles, key = { it.uri.toString() }) { file ->
                            ListItem(
                                headlineContent = {
                                    Text(file.name, color = LocalContentColor.current.copy(alpha = noteAgeAlpha(file.lastModified, ageTintOn, ageDays)))
                                },
                                colors = if (viewModel.isFavorite(file)) {
                                    ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
                                } else ListItemDefaults.colors(),
                                supportingContent = {
                                    // Même teinte grise discrète que les commentaires txt2tags
                                    // dans l'éditeur (retour utilisateur) — voir `commentColor`
                                    // dans `EditorScreen.kt`.
                                    if (file.lastModified > 0L) {
                                        Text(
                                            formatLastModified(file.lastModified),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                        )
                                    }
                                },
                                leadingContent = { Icon(Icons.Filled.Description, contentDescription = null) },
                                // Bouton étoile toujours visible, cliquable directement — mécanisme
                                // unifié avec desktop/web (round "inventaire d'UI comparable",
                                // demande explicite de l'utilisateur : un seul mécanisme de favori
                                // sur les 3 plateformes plutôt que 3 approches différentes, ici
                                // remplace l'ancien "clic long pour l'activer, comme pour renommer
                                // etc" qui laissait le favori sans aucune affordance visible).
                                trailingContent = {
                                    IconButton(onClick = { viewModel.toggleFavorite(file) }) {
                                        Icon(
                                            if (viewModel.isFavorite(file)) Icons.Filled.Star else Icons.Filled.StarBorder,
                                            contentDescription = stringResource(
                                                if (viewModel.isFavorite(file)) R.string.browser_unfavorite_note else R.string.browser_favorite_note,
                                            ),
                                        )
                                    }
                                },
                                // Clic long = menu d'actions (favori / renommer / supprimer...),
                                // demande utilisateur explicite — `combinedClickable` plutôt que
                                // deux modifiers `clickable`/`pointerInput` séparés, qui se
                                // marcheraient dessus.
                                modifier = Modifier.combinedClickable(
                                    onClick = { onOpenNote(file.uri, file.name) },
                                    onLongClick = { fileForActions = file },
                                ),
                            )
                        }
                        items(state.images, key = { it.uri.toString() }) { image ->
                            ListItem(
                                headlineContent = { Text(image.name) },
                                leadingContent = { Icon(Icons.Filled.Image, contentDescription = null) },
                                modifier = Modifier.clickable { imageShown = image },
                            )
                        }
                    }
                }
            }
        }
    }

    // Menu d'actions du clic long sur un fichier (renommer / supprimer) — demande
    // utilisateur : "rajoute renommer, en plus de supprimer".
    imageShown?.let { ImageViewerDialog(it) { imageShown = null } }

    fileForActions?.let { file ->
        AlertDialog(
            onDismissRequest = { fileForActions = null },
            title = { Text(file.name) },
            text = {
                Column {
                    // Favori retiré de ce menu (round "inventaire d'UI comparable" — unification
                    // du mécanisme sur les 3 plateformes) : maintenant un bouton étoile toujours
                    // visible sur la ligne elle-même, plus besoin du clic long pour y accéder.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                fileForActions = null
                                fileToRename = file
                            }
                            .padding(vertical = 12.dp),
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = null)
                        Text(stringResource(R.string.browser_rename_note), modifier = Modifier.padding(start = 12.dp))
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                fileForActions = null
                                fileToMove = file
                            }
                            .padding(vertical = 12.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.DriveFileMove, contentDescription = null)
                        Text(stringResource(R.string.browser_move_note), modifier = Modifier.padding(start = 12.dp))
                    }
                    // Dupliquer (round "parité zettelium-web") : même dossier, `<base>_copy<ext>`.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                fileForActions = null
                                viewModel.duplicateNote(file) { outcome ->
                                    coroutineScope.launch {
                                        snackbarHostState.showSnackbar(
                                            when (outcome) {
                                                BrowserViewModel.DuplicateOutcome.DUPLICATED -> String.format(noteDuplicatedTemplate, file.name)
                                                BrowserViewModel.DuplicateOutcome.ALREADY_EXISTS -> noteDuplicateExistsText
                                                BrowserViewModel.DuplicateOutcome.FAILED -> noteDuplicateFailedText
                                            },
                                        )
                                    }
                                }
                            }
                            .padding(vertical = 12.dp),
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null)
                        Text(stringResource(R.string.browser_duplicate_note), modifier = Modifier.padding(start = 12.dp))
                    }
                    // Nouvelle note (round "parité zettelium-web") : même dialogue/flux que le
                    // bouton "+", créée dans le dossier actuellement affiché — c'est aussi celui
                    // de [file] ici (contrairement à zettelium-web, ce menu n'apparaît que pour
                    // les fichiers du dossier affiché, jamais un résultat de recherche).
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                fileForActions = null
                                showNewNoteDialog = true
                            }
                            .padding(vertical = 12.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.NoteAdd, contentDescription = null)
                        Text(stringResource(R.string.browser_new_note_desc), modifier = Modifier.padding(start = 12.dp))
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                fileForActions = null
                                fileToDelete = file
                            }
                            .padding(vertical = 12.dp),
                    ) {
                        Icon(Icons.Filled.Delete, contentDescription = null)
                        Text(stringResource(R.string.browser_delete_note_confirm), modifier = Modifier.padding(start = 12.dp))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { fileForActions = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    fileToRename?.let { file ->
        var newName by remember(file.uri) { mutableStateOf(file.name) }
        AlertDialog(
            onDismissRequest = { fileToRename = null },
            title = { Text(stringResource(R.string.browser_rename_note_title)) },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.browser_new_note_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank() && newName.trim() != file.name,
                    onClick = {
                        fileToRename = null
                        viewModel.renameNote(file, newName)
                    },
                ) {
                    Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.browser_rename_note_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { fileToRename = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    fileToMove?.let { file ->
        MoveNoteDialog(
            file = file,
            repositories = viewModel.repositories,
            currentRepositoryId = repositoryId,
            currentFolderDocumentId = (state as? BrowserState.Loaded)?.path?.lastOrNull()?.documentId,
            onMove = { targetRepo, targetParentDocumentId ->
                fileToMove = null
                viewModel.moveNote(file, targetRepo, targetParentDocumentId) { outcome ->
                    coroutineScope.launch {
                        snackbarHostState.showSnackbar(
                            when (outcome) {
                                BrowserViewModel.MoveOutcome.MOVED -> noteMovedText
                                BrowserViewModel.MoveOutcome.COPIED_BUT_SOURCE_KEPT -> noteMovePartialText
                                BrowserViewModel.MoveOutcome.FAILED -> noteMoveFailedText
                            },
                        )
                    }
                }
            },
            onDismiss = { fileToMove = null },
        )
    }

    fileToDelete?.let { file ->
        AlertDialog(
            onDismissRequest = { fileToDelete = null },
            title = { Text(stringResource(R.string.browser_delete_note_title)) },
            text = { Text(String.format(stringResource(R.string.browser_delete_note_text), file.name)) },
            confirmButton = {
                TextButton(onClick = {
                    fileToDelete = null
                    viewModel.deleteNote(file)
                }) { Text(stringResource(R.string.browser_delete_note_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { fileToDelete = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    if (showNewNoteDialog) {
        var newNoteName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNewNoteDialog = false },
            title = { Text(stringResource(R.string.browser_new_note_title)) },
            text = {
                OutlinedTextField(
                    value = newNoteName,
                    onValueChange = { newNoteName = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.browser_new_note_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = newNoteName.isNotBlank(),
                    onClick = {
                        showNewNoteDialog = false
                        viewModel.createNote(newNoteName.trim()) { uri, name -> onOpenNote(uri, name) }
                    },
                ) { Text(stringResource(R.string.browser_new_note_create)) }
            },
            dismissButton = {
                TextButton(onClick = { showNewNoteDialog = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    val loadedRepository = (state as? BrowserState.Loaded)?.repository
    if (showImageManager && loadedRepository != null) {
        ImageManagerDialog(
            treeUri = Uri.parse(loadedRepository.treeUri), note = null, onNoteImageDeleted = {},
            onChanged = { viewModel.refresh() }, onClose = { showImageManager = false },
        )
    }
    if (showOptionsRename && loadedRepository != null) {
        var nameInput by remember(loadedRepository.id) { mutableStateOf(loadedRepository.displayName) }
        AlertDialog(
            onDismissRequest = { showOptionsRename = false },
            title = { Text(stringResource(R.string.browser_options_rename_repo)) },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.browser_options_repo_name)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(enabled = nameInput.isNotBlank(), onClick = {
                    viewModel.renameRepository(nameInput)
                    showOptionsRename = false
                }) { Text(stringResource(R.string.browser_options_rename_desc)) }
            },
            dismissButton = {
                TextButton(onClick = { showOptionsRename = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }

    if (showOptionsColorPicker) {
        RepositoryColorPickerDialog(
            onPick = {
                viewModel.setColorTag(it)
                showOptionsColorPicker = false
            },
            onDismiss = { showOptionsColorPicker = false },
        )
    }

    if (showOptionsRemoveConfirm && loadedRepository != null) {
        AlertDialog(
            onDismissRequest = { showOptionsRemoveConfirm = false },
            title = { Text(stringResource(R.string.repo_picker_remove_title)) },
            text = { Text(String.format(stringResource(R.string.repo_picker_remove_text), loadedRepository.displayName)) },
            confirmButton = {
                TextButton(onClick = {
                    showOptionsRemoveConfirm = false
                    viewModel.removeRepository(onBack)
                }) { Text(stringResource(R.string.repo_picker_remove_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = { showOptionsRemoveConfirm = false }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

/** Teinte du nom selon la dernière modification : plus récent = plus foncé. */
internal fun noteAgeAlpha(
    lastModified: Long,
    enabled: Boolean = true,
    thresholds: List<Int> = listOf(7, 30, 180),
    now: Long = System.currentTimeMillis(),
): Float {
    if (!enabled || lastModified <= 0L) return 1f
    val (d1, d2, d3) = thresholds.map { it.coerceAtLeast(0) }.sorted()
    val days = (now - lastModified) / 86_400_000L
    return when {
        days < d1 -> 1f
        days <= d2 -> 0.65f
        days <= d3 -> 0.45f
        else -> 0.3f
    }
}
