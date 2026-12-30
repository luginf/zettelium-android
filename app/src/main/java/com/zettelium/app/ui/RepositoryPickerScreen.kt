package com.zettelium.app.ui

import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import android.app.Application
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.withTransaction
import com.zettelium.app.R
import com.zettelium.app.data.AppDatabase
import com.zettelium.app.data.Repository
import com.zettelium.app.data.storage.DurableConfigSync
import com.zettelium.app.data.storage.Indexer
import com.zettelium.app.data.storage.SafRepositoryAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class RepositoryPickerViewModel(application: Application) : AndroidViewModel(application) {
    private val database = AppDatabase.getInstance(application)
    private val dao = database.repositoryDao()
    private val indexer = Indexer(application)

    val repositories = dao.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /** Notes par dépôt (clé (id, "")), sous-dossiers compris, depuis l'index. */
    val folderCounts = database.noteDao().observeFolderCounts()
        .map { com.zettelium.app.data.FolderCounts.aggregate(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /**
     * Résultat d'une restauration détectée (round 11, "éviter de tout perdre à la
     * désinstallation" — voir `DurableConfigSync`) : non nul juste après l'ajout d'un
     * dossier qui contenait déjà `zettelium.ini`/`zettelium_state.json` — typiquement
     * l'ancien dépôt primaire, re-ajouté après une réinstallation. Pilote le dialogue
     * "Configuration retrouvée" dans `RepositoryPickerScreen`.
     */
    var restoreResult: DurableConfigSync.RestoreResult? by mutableStateOf(null)
        private set

    fun dismissRestoreResult() {
        restoreResult = null
    }

    fun addRepository(treeUri: Uri) {
        val context = getApplication<Application>()
        viewModelScope.launch {
            val restore = withContext(Dispatchers.IO) {
                // takePersistableUriPermission peut lever SecurityException si les flags
                // demandés ne correspondent pas à ceux effectivement accordés par le
                // sélecteur système — ne doit jamais faire planter l'appli, juste
                // annuler l'ajout de ce dépôt.
                val granted = runCatching { SafRepositoryAccess.persistPermission(context, treeUri) }.isSuccess
                if (!granted) return@withContext null
                val displayName = DocumentFile.fromTreeUri(context, treeUri)?.name ?: treeUri.toString()
                val repository = Repository(treeUri = treeUri.toString(), displayName = displayName)
                val id = dao.insert(repository)
                indexer.indexRepository(repository.copy(id = id))
                // Cherche une configuration durable dans ce dossier (ancien dépôt primaire
                // re-ajouté après réinstallation) — n'écrase jamais un réglage local par une
                // valeur absente, voir DurableConfigSync.importIfAvailable.
                DurableConfigSync.importIfAvailable(context, treeUri)
            }
            if (restore != null) restoreResult = restore
            DurableConfigSync.scheduleStateExport(context)
        }
    }

    /** Réglage par dépôt (PLAN.md phase 6) : couleur d'identification, purement une préférence UI. */
    fun setColorTag(repository: Repository, colorTag: String?) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { dao.update(repository.copy(colorTag = colorTag)) }
        }
    }

    /**
     * Réordonnancement par glisser-déposer sur la page d'accueil (demande explicite) -
     * persiste l'ordre affiché en réassignant `Repository.order` à l'index de chaque dépôt
     * dans [newOrder] (voir `observeAll`, `ORDER BY order ASC, id ASC`). Purement une
     * préférence d'affichage, comme `colorTag` : le dépôt "primaire" (miroir durable des
     * réglages, voir `DurableConfigSync`) reste déterminé par `RepositoryDao.getFirst`
     * (id minimal, PAS `order`) - contrairement à zettelium-web (où "primaire" = premier
     * dépôt de la liste affichée), réordonner ici ne change donc jamais quel dépôt reçoit
     * l'export durable.
     */
    fun reorderRepositories(newOrder: List<Repository>) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                database.withTransaction {
                    newOrder.forEachIndexed { index, repo ->
                        if (repo.order != index) dao.update(repo.copy(order = index))
                    }
                }
            }
        }
    }

    fun removeRepository(repository: Repository) {
        val context = getApplication<Application>()
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                // Nettoie aussi l'index de ce dépôt — sinon les lignes notes/notes_fts
                // restent orphelines (pas de contrainte FK/cascade déclarée).
                database.noteDao().deleteFtsForRepository(repository.id)
                database.noteDao().deleteNotesForRepository(repository.id)
                dao.delete(repository)
            }
            DurableConfigSync.scheduleStateExport(context)
        }
    }
}

/** Écran "gestion des dépôts" : ajouter un dossier via SAF, lister/retirer les dépôts existants. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepositoryPickerScreen(
    onOpenRepository: (Repository) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenHelp: () -> Unit,
    // Recherche accessible directement depuis la page d'accueil (retour utilisateur), sans
    // avoir à ouvrir un dépôt d'abord — voir `SearchScreen`/`Routes.SEARCH_ALL`.
    onSearch: () -> Unit,
    viewModel: RepositoryPickerViewModel = viewModel(),
) {
    HideKeyboardOnEnter()
    val repositories by viewModel.repositories.collectAsState()
    val folderCounts by viewModel.folderCounts.collectAsState()
    val folderCountDesc = stringResource(R.string.folder_count_desc)

    val openTreeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) viewModel.addRepository(uri)
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = onSearch) {
                        Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.repo_picker_search_desc))
                    }
                    IconButton(onClick = { GlobalPluginsRequest.pending = true }) {
                        Icon(Icons.Filled.Build, contentDescription = stringResource(R.string.editor_plugins_title))
                    }
                    IconButton(onClick = onOpenHelp) {
                        Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = stringResource(R.string.help_title))
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.repo_picker_settings_desc))
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { openTreeLauncher.launch(null) }) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.repo_picker_add_desc))
            }
        },
    ) { padding ->
        if (repositories.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(stringResource(R.string.repo_picker_empty))
            }
        } else {
            var colorPickerTarget by remember { mutableStateOf<Repository?>(null) }
            var repositoryToDelete by remember { mutableStateOf<Repository?>(null) }

            // Réordonnancement par glisser-déposer (clic maintenu sur le nom du dépôt, demande
            // explicite) : `localOrder` est une copie locale de `repositories` (source Room),
            // réordonnée EN DIRECT pendant le glissé pour un retour visuel immédiat - recalée
            // sur la valeur persistée à chaque changement externe de `repositories` (dont notre
            // propre commit à la fin du glissé, voir `onDragEnd`). `itemHeightPx` : hauteur
            // réelle mesurée de chaque ligne (pas une valeur codée en dur), utilisée comme seuil
            // de permutation avec le voisin.
            var localOrder by remember(repositories) { mutableStateOf(repositories) }
            val itemHeightPx = remember { mutableStateMapOf<Long, Int>() }
            var draggedId by remember { mutableStateOf<Long?>(null) }
            var dragOffsetPx by remember { mutableStateOf(0f) }

            LazyColumn(modifier = Modifier.fillMaxSize().padding(padding)) {
                items(localOrder, key = { it.id }) { repo ->
                    var menuExpanded by remember { mutableStateOf(false) }
                    val isDragged = repo.id == draggedId
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDragged) 1f else 0f)
                            .offset { IntOffset(0, (if (isDragged) dragOffsetPx else 0f).roundToInt()) }
                            .onSizeChanged { itemHeightPx[repo.id] = it.height }
                            // Anime le glissement des VOISINS quand l'item glissé les dépasse -
                            // pas sur l'item glissé lui-même, qui est déjà positionné à la main
                            // via l'`offset` ci-dessus (les deux animeraient sa position en même
                            // temps, provoquant un tremblement).
                            .then(if (!isDragged) Modifier.animateItem() else Modifier),
                    ) {
                        ListItem(
                            headlineContent = {
                                Text(
                                    repo.displayName,
                                    modifier = Modifier.pointerInput(repo.id) {
                                        detectDragGesturesAfterLongPress(
                                            onDragStart = {
                                                draggedId = repo.id
                                                dragOffsetPx = 0f
                                            },
                                            onDragEnd = {
                                                draggedId = null
                                                dragOffsetPx = 0f
                                                viewModel.reorderRepositories(localOrder)
                                            },
                                            onDragCancel = {
                                                draggedId = null
                                                dragOffsetPx = 0f
                                            },
                                            onDrag = { change, dragAmount ->
                                                change.consume()
                                                dragOffsetPx += dragAmount.y
                                                val height = itemHeightPx[repo.id]
                                                    ?: return@detectDragGesturesAfterLongPress
                                                val index = localOrder.indexOfFirst { it.id == repo.id }
                                                if (dragOffsetPx > height / 2 && index < localOrder.lastIndex) {
                                                    localOrder = localOrder.toMutableList().apply {
                                                        add(index + 1, removeAt(index))
                                                    }
                                                    dragOffsetPx -= height
                                                } else if (dragOffsetPx < -height / 2 && index > 0) {
                                                    localOrder = localOrder.toMutableList().apply {
                                                        add(index - 1, removeAt(index))
                                                    }
                                                    dragOffsetPx += height
                                                }
                                            },
                                        )
                                    },
                                )
                            },
                            leadingContent = {
                                val tag = repo.colorTag
                                if (tag != null) {
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .clip(CircleShape)
                                            .background(parseColorTag(tag)),
                                    )
                                } else {
                                    Icon(Icons.Filled.Folder, contentDescription = null)
                                }
                            },
                            trailingContent = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                val n = folderCounts[repo.id to ""] ?: 0
                                Text(
                                    n.toString(),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.semantics { contentDescription = String.format(folderCountDesc, n) },
                                )
                                Box {
                                    IconButton(onClick = { menuExpanded = true }) {
                                        Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.repo_picker_menu_desc))
                                    }
                                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.repo_picker_color_desc)) },
                                            onClick = {
                                                menuExpanded = false
                                                colorPickerTarget = repo
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.repo_picker_remove_desc)) },
                                            onClick = {
                                                menuExpanded = false
                                                repositoryToDelete = repo
                                            },
                                        )
                                    }
                                }
                                }
                            },
                            modifier = Modifier.clickable { onOpenRepository(repo) },
                        )
                    }
                }
            }

            colorPickerTarget?.let { target ->
                RepositoryColorPickerDialog(
                    onPick = { colorTag ->
                        viewModel.setColorTag(target, colorTag)
                        colorPickerTarget = null
                    },
                    onDismiss = { colorPickerTarget = null },
                )
            }

            repositoryToDelete?.let { target ->
                AlertDialog(
                    onDismissRequest = { repositoryToDelete = null },
                    title = { Text(stringResource(R.string.repo_picker_remove_title)) },
                    text = { Text(String.format(stringResource(R.string.repo_picker_remove_text), target.displayName)) },
                    confirmButton = {
                        TextButton(onClick = {
                            repositoryToDelete = null
                            viewModel.removeRepository(target)
                        }) { Text(stringResource(R.string.repo_picker_remove_confirm)) }
                    },
                    dismissButton = {
                        TextButton(onClick = { repositoryToDelete = null }) { Text(stringResource(R.string.action_cancel)) }
                    },
                )
            }

            viewModel.restoreResult?.let { restore ->
                RestoreConfigDialog(restore = restore, onDismiss = { viewModel.dismissRestoreResult() })
            }
        }
    }
}

/**
 * "Configuration retrouvée" (round 11, "éviter de tout perdre à la désinstallation") :
 * affiché après avoir ajouté un dossier qui contenait déjà `zettelium.ini`/
 * `zettelium_state.json` — les réglages et positions de curseur sont déjà restaurés à
 * ce stade (voir `DurableConfigSync.importIfAvailable`), ce dialogue informe juste
 * l'utilisateur et liste les autres dépôts qu'il devra re-ajouter manuellement via "+"
 * (chaque dossier doit être ré-autorisé une fois — permission SAF toujours révoquée à
 * la désinstallation, contrainte de la plateforme, voir CLAUDE.md round 11).
 */
@Composable
private fun RestoreConfigDialog(restore: DurableConfigSync.RestoreResult, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.repo_picker_restore_title)) },
        text = {
            Column {
                Text(String.format(stringResource(R.string.repo_picker_restore_text), restore.restoredCursorCount, restore.restoredFavoriteCount))
                if (restore.knownRepositoryNames.size > 1) {
                    Text(
                        stringResource(R.string.repo_picker_restore_known_repos_header),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                    )
                    restore.knownRepositoryNames.forEach { name ->
                        Text("• $name", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        },
    )
}

// Non-private (round "inventaire d'UI comparable" — unification de "Options du dépôt") :
// réutilisé depuis `BrowserScreen.kt` (même package, fichier différent).
@Composable
fun RepositoryColorPickerDialog(onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        title = { Text(stringResource(R.string.repo_picker_color_dialog_title)) },
        text = {
            Column {
                Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    REPOSITORY_COLOR_SWATCHES.forEach { hex ->
                        Box(
                            modifier = Modifier
                                .padding(4.dp)
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(parseColorTag(hex))
                                .clickable { onPick(hex) },
                        )
                    }
                }
                Text(
                    stringResource(R.string.repo_picker_color_none),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                        .clickable { onPick(null) },
                )
            }
        },
    )
}
