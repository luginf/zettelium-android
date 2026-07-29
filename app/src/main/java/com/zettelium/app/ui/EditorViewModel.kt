package com.zettelium.app.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.zettelium.app.data.AppDatabase
import com.zettelium.app.data.Note
import com.zettelium.app.data.storage.AppSettings
import com.zettelium.app.data.storage.BackupManager
import com.zettelium.app.data.storage.DurableConfigSync
import com.zettelium.app.data.storage.Indexer
import com.zettelium.app.data.storage.LinkRepair
import com.zettelium.app.data.storage.NoteCursorStore
import com.zettelium.app.data.storage.NoteFile
import com.zettelium.app.data.storage.SafRepositoryAccess
import com.zettelium.app.parser.ZettelkastenLinks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val AUTOSAVE_DELAY_MS = 2000L

sealed interface EditorState {
    data object Loading : EditorState
    data object Unavailable : EditorState

    /** [baselineMtime] : mtime SAF du fichier tel que nous l'avons lu/écrit en dernier — voir [ExternalConflict]. */
    data class Loaded(val content: String, val dirty: Boolean, val saving: Boolean, val baselineMtime: Long) : EditorState
}

/**
 * Le fichier a été modifié par un processus externe (pas par Zettelium)
 * depuis la dernière lecture/écriture connue, alors que l'éditeur porte des
 * modifications locales non enregistrées — voir
 * `EditorViewModel.checkForExternalChanges`/`save`. [onSaved] est le
 * callback en attente (ex. `onBack()` du flux de sortie) à honorer
 * seulement si l'utilisateur choisit d'écraser avec ses propres
 * modifications ; ignoré s'il choisit de recharger ou d'annuler.
 */
class ExternalConflict(val onSaved: (Boolean) -> Unit)

class EditorViewModel(
    application: Application,
    private val repositoryId: Long,
    private val documentUri: Uri,
    private val fileName: String,
) : AndroidViewModel(application) {
    var state: EditorState by mutableStateOf(EditorState.Loading)
        private set
    private val indexer = Indexer(application)
    private val linkRepair = LinkRepair(application)

    /** ID Zettelkasten de la note ouverte, détecté dans le nom de fichier ou le contenu (nul si absent). */
    var zkId: String? by mutableStateOf(null)
        private set

    /** Notes du dépôt référençant [zkId] via `[[cible|zkId]]` — voir `BacklinksPanel`. */
    var backlinks: List<Note> by mutableStateOf(emptyList())
        private set

    /** Préférence du dépôt : inclure ou non l'extension de fichier dans les liens `[[cible|zkId]]` (voir `Repository.includeExtensionInLinks`). */
    var includeExtensionInLinks: Boolean by mutableStateOf(false)
        private set

    /** Non nul quand le fichier a été modifié en dehors de l'appli alors que l'éditeur a des modifications locales non enregistrées. */
    var externalConflict: ExternalConflict? by mutableStateOf(null)
        private set

    /**
     * Position du curseur à restaurer à l'ouverture (offset de caractère, `null` si
     * aucune position connue pour cette note — l'éditeur retombe alors sur la fin du
     * contenu, comportement historique). Lue une seule fois à l'ouverture ; la valeur
     * courante du curseur pendant l'édition est portée par la vue elle-même
     * ([FlingEditText]), pas par l'état Compose — voir [saveCursorPosition].
     */
    var initialCursorOffset: Int? by mutableStateOf(null)
        private set

    private val cursorStore = NoteCursorStore.getInstance(application)

    /**
     * Pile annuler/rétablir dédiée (voir [EditorUndoStack]) — `null` tant que le contenu
     * n'est pas encore chargé. Réinitialisée à chaque (re)chargement complet du contenu
     * depuis le disque ([init]/[reloadFromDisk]) : impossible (et non souhaitable) de
     * "défaire" au-delà d'un rechargement externe.
     */
    private var undoStack: EditorUndoStack? = null

    val canUndo: Boolean get() = undoStack?.canUndo == true
    val canRedo: Boolean get() = undoStack?.canRedo == true

    init {
        val app = getApplication<Application>()
        initialCursorOffset = cursorStore.getCursor(documentUri.toString())
        viewModelScope.launch {
            includeExtensionInLinks = withContext(Dispatchers.IO) {
                AppDatabase.getInstance(app).repositoryDao().getById(repositoryId)
            }?.includeExtensionInLinks ?: false
            val content = withContext(Dispatchers.IO) {
                runCatching { SafRepositoryAccess.readDocument(app, documentUri) }.getOrNull()
            }
            val mtime = withContext(Dispatchers.IO) { SafRepositoryAccess.lastModified(app, documentUri) }
            state = if (content == null) {
                EditorState.Unavailable
            } else {
                undoStack = EditorUndoStack(content)
                EditorState.Loaded(content, dirty = false, saving = false, baselineMtime = mtime)
            }
            if (content != null) refreshZettelkasten(content)
        }
    }

    /**
     * Sauvegarde la position du curseur (round 11, "système de sauvegarde du curseur
     * comme writhdeck-android") — appelée en quittant l'éditeur (retour ou fermeture
     * d'écran), pas à chaque frappe/déplacement : suffisant pour rouvrir la note au
     * même endroit, sans écrire sur `SharedPreferences` à chaque mouvement de curseur.
     */
    fun saveCursorPosition(offset: Int) {
        cursorStore.saveCursor(documentUri.toString(), offset)
        DurableConfigSync.scheduleStateExport(getApplication())
    }

    /**
     * Recalcule l'ID Zettelkasten de la note et ses backlinks, et répare au
     * passage les liens `[[ancienNom|zkId]]` obsolètes dans les autres notes
     * du dépôt (PLAN.md section 5, "résistance au renommage") — déclenché à
     * l'ouverture et après chaque sauvegarde réussie.
     */
    private suspend fun refreshZettelkasten(content: String) {
        val app = getApplication<Application>()
        val id = ZettelkastenLinks.extractId(fileName, content, AppSettings.getInstance(app).compiledIdRegex())
        zkId = id
        if (id == null) {
            backlinks = emptyList()
            return
        }
        withContext(Dispatchers.IO) {
            val extensions = AppSettings.getInstance(app).noteExtensionsList()
            val currentTarget = ZettelkastenLinks.linkTarget(fileName, includeExtensionInLinks, extensions)
            linkRepair.repairBacklinksFor(repositoryId, id, currentTarget, documentUri.toString())
        }
        backlinks = withContext(Dispatchers.IO) {
            AppDatabase.getInstance(app).linkDao().backlinksForZkId(repositoryId, id)
        }
    }

    /**
     * Résultat de [goToId] : [Found] porte la position (dans le corps du texte) à
     * sélectionner ; [NotInBody] couvre à la fois "l'ID vient du nom de fichier" (précédence
     * "nom de fichier gagne", comme [ZettelkastenLinks.extractId] partout ailleurs — rien à
     * localiser dans le texte dans ce cas) ET "aucune occurrence trouvée dans le corps"
     * (théoriquement possible si le motif de détection a changé depuis le dernier calcul de
     * [zkId], sans nouvelle sauvegarde/ouverture entre-temps) ; [NoId] si la note n'a pas
     * d'ID du tout.
     */
    sealed interface GoToIdResult {
        data class Found(val start: Int, val end: Int) : GoToIdResult
        data object NotInBody : GoToIdResult
        data object NoId : GoToIdResult
    }

    /** "Aller à l'ID Zettelkasten" (menu "Plus d'actions" de l'éditeur) — voir [GoToIdResult]. */
    fun goToId(onResult: (GoToIdResult) -> Unit) {
        val current = state as? EditorState.Loaded ?: return
        if (zkId == null) return onResult(GoToIdResult.NoId)
        val idRegex = AppSettings.getInstance(getApplication()).compiledIdRegex()
        if (idRegex.containsMatchIn(fileName)) {
            onResult(GoToIdResult.NotInBody)
            return
        }
        val range = ZettelkastenLinks.findBodyIdOccurrence(current.content, idRegex)
        onResult(if (range != null) GoToIdResult.Found(range.first, range.last + 1) else GoToIdResult.NotInBody)
    }

    /** Notes du dépôt possédant un ID Zettelkasten, les plus récentes d'abord — pour le sélecteur de lien. */
    fun loadLinkableNotes(onLoaded: (List<Note>) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val notes = withContext(Dispatchers.IO) {
                AppDatabase.getInstance(app).noteDao().getAllForRepository(repositoryId)
                    .filter { it.zkId != null }
                    .sortedByDescending { it.zkId }
            }
            onLoaded(notes)
        }
    }

    /** Résout un lien Zettelkasten cliqué dans la preview vers la note qui porte cet ID, si elle existe. */
    fun resolveZkLink(zkId: String, onResolved: (Note?) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val note = withContext(Dispatchers.IO) {
                AppDatabase.getInstance(app).noteDao().findByZkId(repositoryId, zkId)
            }
            onResolved(note)
        }
    }

    /** Sauvegarde manuelle (PLAN.md phase 6) : copie horodatée du contenu actuel de l'éditeur, y compris non enregistré. */
    fun createBackup(onResult: (String?) -> Unit) {
        val current = state as? EditorState.Loaded ?: return onResult(null)
        val app = getApplication<Application>()
        val snapshot = current.content
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) {
                val repository = AppDatabase.getInstance(app).repositoryDao().getById(repositoryId) ?: return@withContext null
                BackupManager(app).backup(Uri.parse(repository.treeUri), fileName, snapshot)
            }
            onResult(name)
        }
    }

    /**
     * Renomme le fichier de la note ouverte (menu "Plus d'actions" de l'éditeur) — demande
     * utilisateur. Le renommage SAF conserve le contenu sur disque mais change l'URI du
     * document ; on écrit d'abord les modifications en cours (sinon perdues, elles ne sont
     * qu'en mémoire), on renomme, puis on réindexe le dépôt pour propager le nouveau
     * nom/URI (backlinks, FTS — cf. `Indexer.indexRepository` purge l'ancienne URI et
     * indexe la nouvelle). [onRenamed] reçoit la nouvelle URI/le nouveau nom pour rouvrir
     * la note dessus (l'URI de ce ViewModel est immuable, il faut recréer l'écran).
     */
    fun renameNote(newName: String, onRenamed: (Uri, String) -> Unit) {
        val current = state as? EditorState.Loaded ?: return
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        // Annulé tout de suite (pas seulement pour l'affichage) : sinon un autosave en
        // attente peut se déclencher pendant le renommage/reindex ci-dessous et écrire
        // sur une `baselineMtime`/URI devenue périmée.
        autosaveJob?.cancel()
        val app = getApplication<Application>()
        viewModelScope.launch {
            if (current.dirty) {
                val written = withContext(Dispatchers.IO) {
                    runCatching { SafRepositoryAccess.writeDocument(app, documentUri, current.content) }.isSuccess
                }
                if (written) {
                    val mtime = withContext(Dispatchers.IO) { SafRepositoryAccess.lastModified(app, documentUri) }
                    state = current.copy(dirty = false, saving = false, baselineMtime = mtime)
                }
            }
            val repository = withContext(Dispatchers.IO) {
                AppDatabase.getInstance(app).repositoryDao().getById(repositoryId)
            } ?: return@launch
            val newUri = withContext(Dispatchers.IO) {
                SafRepositoryAccess(app, Uri.parse(repository.treeUri)).renameNoteFile(documentUri, trimmed)
            } ?: return@launch
            val resolvedName = withContext(Dispatchers.IO) {
                androidx.documentfile.provider.DocumentFile.fromSingleUri(app, newUri)?.name
            } ?: trimmed
            withContext(Dispatchers.IO) { runCatching { indexer.indexRepository(repository, forceFull = true) } }
            onRenamed(newUri, resolvedName)
        }
    }

    /** Sauvegardes disponibles pour la note ouverte (menu "Plus d'actions" — voir [restoreBackup]). */
    fun loadBackups(onResult: (List<NoteFile>) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val repository = withContext(Dispatchers.IO) {
                AppDatabase.getInstance(app).repositoryDao().getById(repositoryId)
            } ?: return@launch onResult(emptyList())
            val backups = withContext(Dispatchers.IO) {
                SafRepositoryAccess(app, Uri.parse(repository.treeUri)).listBackupsFor(fileName)
            }
            onResult(backups)
        }
    }

    /**
     * Charge le contenu d'une sauvegarde dans l'éditeur — comme une frappe normale
     * ([updateContent] : marque `dirty`, planifie l'autosave), PAS une écriture directe
     * du fichier : l'utilisateur garde la main pour vérifier/annuler avant
     * "Enregistrer" (mêmes garde-fous que le reste de l'éditeur — conflit externe,
     * confirmation de sortie).
     */
    fun restoreBackup(backupUri: Uri, onRestored: () -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val content = withContext(Dispatchers.IO) {
                runCatching { SafRepositoryAccess.readDocument(app, backupUri) }.getOrNull()
            } ?: return@launch
            updateContent(content)
            onRestored()
        }
    }

    /**
     * Résout des chemins d'image relatifs (`[chemin]` txt2tags) vers leur URI SAF, pour le
     * rendu réel des images dans l'aperçu (voir `PreviewScreen.collectImagePaths`/
     * `PreviewImageView`) — un chemin non résolu (absent du résultat) retombe sur l'espace
     * réservé textuel côté preview.
     */
    fun resolveImagePaths(paths: Set<String>, onResult: (Map<String, Uri>) -> Unit) {
        if (paths.isEmpty()) return onResult(emptyMap())
        val app = getApplication<Application>()
        viewModelScope.launch {
            val repository = withContext(Dispatchers.IO) {
                AppDatabase.getInstance(app).repositoryDao().getById(repositoryId)
            } ?: return@launch onResult(emptyMap())
            val folderPath = withContext(Dispatchers.IO) {
                AppDatabase.getInstance(app).noteDao().getByUri(repositoryId, documentUri.toString())?.folderPath ?: ""
            }
            val resolved = withContext(Dispatchers.IO) {
                val access = SafRepositoryAccess(app, Uri.parse(repository.treeUri))
                paths.mapNotNull { path -> access.resolveRelativeImage(folderPath, path)?.let { path to it } }.toMap()
            }
            onResult(resolved)
        }
    }

    private var autosaveJob: Job? = null

    fun updateContent(text: String) {
        val current = state as? EditorState.Loaded ?: return
        if (text == current.content) return
        undoStack?.push(text)
        state = current.copy(content = text, dirty = true)
        scheduleAutosave()
    }

    /**
     * Annuler/rétablir dédiés (voir [EditorUndoStack]) — `EditText` n'expose aucun mécanisme
     * d'annulation fiable pour couvrir aussi bien la frappe que les actions de mise en forme/
     * insertion/restauration de sauvegarde qui mutent l'`Editable` directement. Se contente de
     * mettre à jour [state] : la reconciliation déjà en place dans `EditorScreen` (l'`AndroidView`
     * `update`, qui compare le texte affiché à `state.content`) applique le changement au widget
     * natif — pas besoin d'y accéder ici. Le `TextWatcher` déclenché par cette reconciliation
     * rappelle bien [updateContent], mais avec un texte déjà identique à [state]`.content` : il
     * ne fait rien (voir le test précoce `text == current.content` ci-dessus), donc pas de double
     * entrée dans la pile.
     */
    fun undo() {
        val current = state as? EditorState.Loaded ?: return
        val previous = undoStack?.undo() ?: return
        state = current.copy(content = previous, dirty = true)
        scheduleAutosave()
    }

    fun redo() {
        val current = state as? EditorState.Loaded ?: return
        val next = undoStack?.redo() ?: return
        state = current.copy(content = next, dirty = true)
        scheduleAutosave()
    }

    /**
     * Sauvegarde automatique après quelques secondes d'inactivité (PLAN.md
     * phase 6), en plus du bouton "Enregistrer" manuel qui reste toujours
     * disponible. Désactivable via `AppSettings.autosaveEnabled`.
     */
    private fun scheduleAutosave() {
        if (!AppSettings.getInstance(getApplication()).autosaveEnabled.value) return
        autosaveJob?.cancel()
        autosaveJob = viewModelScope.launch {
            delay(AUTOSAVE_DELAY_MS)
            save()
        }
    }

    /**
     * [onSaved] est appelé une fois la sauvegarde effectivement terminée (ou
     * immédiatement s'il n'y avait rien à sauvegarder) — utilisé pour ne
     * quitter l'écran qu'après écriture réelle du fichier (voir la
     * confirmation de sortie dans `EditorScreen`), plutôt que de naviguer en
     * même temps que le lancement d'une coroutine non attendue.
     *
     * Avant d'écrire, compare le mtime SAF réel du fichier à
     * [EditorState.Loaded.baselineMtime] (le mtime tel que nous l'avons vu au
     * dernier chargement/écriture) : s'ils divergent, un processus externe a
     * modifié le fichier depuis — écraser silencieusement perdrait ses
     * changements. Dans ce cas, [externalConflict] est levé et la sauvegarde
     * est mise en attente (voir `resolveConflict*`) plutôt qu'effectuée.
     */
    fun save(onSaved: (Boolean) -> Unit = {}) {
        val current = state as? EditorState.Loaded ?: return onSaved(true)
        if (!current.dirty || current.saving) return onSaved(true)
        autosaveJob?.cancel()
        val app = getApplication<Application>()
        viewModelScope.launch {
            val diskMtime = withContext(Dispatchers.IO) { SafRepositoryAccess.lastModified(app, documentUri) }
            if (diskMtime != 0L && current.baselineMtime != 0L && diskMtime != current.baselineMtime) {
                externalConflict = ExternalConflict(onSaved)
                return@launch
            }
            performSave(current, onSaved)
        }
    }

    private suspend fun performSave(current: EditorState.Loaded, onSaved: (Boolean) -> Unit) {
        val app = getApplication<Application>()
        val snapshot = current.content
        state = current.copy(saving = true)
        val writeSucceeded = withContext(Dispatchers.IO) {
            val result = runCatching { SafRepositoryAccess.writeDocument(app, documentUri, snapshot) }
            // Réindexation incrémentale "au save" (PLAN.md phase 4) : pas besoin de
            // rescanner tout le dépôt, on connaît déjà le contenu écrit. Ne doit
            // jamais faire échouer la sauvegarde elle-même si l'indexation plante.
            runCatching { indexer.indexNote(repositoryId, documentUri, fileName, snapshot) }
            result.isSuccess
        }
        val newMtime = withContext(Dispatchers.IO) { SafRepositoryAccess.lastModified(app, documentUri) }
        if (writeSucceeded) runCatching { refreshZettelkasten(snapshot) }
        val latest = state as? EditorState.Loaded
        if (latest != null) {
            state = when {
                // Écriture échouée : ni "dirty" ni "baselineMtime" ne doivent bouger — le
                // contenu local reste la seule copie à jour, l'utilisateur doit pouvoir
                // réessayer (voir le message d'erreur affiché par l'appelant).
                !writeSucceeded -> latest.copy(saving = false)
                // N'efface "dirty" que si le contenu n'a pas encore changé depuis
                // l'instantané écrit — sinon on écraserait une frappe survenue pendant l'écriture.
                latest.content == snapshot -> latest.copy(dirty = false, saving = false, baselineMtime = newMtime)
                else -> latest.copy(saving = false, baselineMtime = newMtime)
            }
        }
        onSaved(writeSucceeded)
    }

    /**
     * Vérifie si le fichier a été modifié en dehors de l'appli depuis le
     * dernier chargement/écriture connu — appelé à la reprise de l'activité
     * (voir `LifecycleEventEffect` dans `EditorScreen`), pas seulement au
     * moment de sauvegarder, pour rattraper le cas où l'utilisateur revient
     * sur l'écran sans avoir retapé (donc sans modification locale, rien à
     * perdre à recharger silencieusement).
     */
    fun checkForExternalChanges() {
        val baselineMtime = (state as? EditorState.Loaded)?.baselineMtime ?: return
        if (externalConflict != null) return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val diskMtime = withContext(Dispatchers.IO) { SafRepositoryAccess.lastModified(app, documentUri) }
            if (diskMtime == 0L || diskMtime == baselineMtime) return@launch
            // Relit l'état à cet instant (pas l'instantané capturé avant la suspension IO
            // ci-dessus) : une frappe peut être arrivée pendant l'attente, "dirty" doit
            // refléter l'état réel au moment de trancher, pas celui d'avant l'appel SAF.
            val latest = state as? EditorState.Loaded ?: return@launch
            if (!latest.dirty) {
                reloadFromDisk()
            } else {
                externalConflict = ExternalConflict(onSaved = {})
            }
        }
    }

    /** "Écraser avec mes modifications" : force l'écriture en ignorant la divergence de mtime détectée. */
    fun resolveConflictOverwrite() {
        val conflict = externalConflict ?: return
        val current = state as? EditorState.Loaded ?: return
        externalConflict = null
        viewModelScope.launch { performSave(current, conflict.onSaved) }
    }

    /**
     * "Recharger" : abandonne les modifications locales, recharge le contenu du disque.
     * Ne poursuit jamais le callback [ExternalConflict.onSaved] en attente (ex. `onBack()`
     * d'une sortie d'écran) — l'utilisateur reste sur l'écran pour voir le contenu rechargé.
     */
    fun resolveConflictReload() {
        externalConflict = null
        viewModelScope.launch { reloadFromDisk() }
    }

    fun dismissConflict() {
        externalConflict = null
    }

    private suspend fun reloadFromDisk() {
        val app = getApplication<Application>()
        val content = withContext(Dispatchers.IO) {
            runCatching { SafRepositoryAccess.readDocument(app, documentUri) }.getOrNull()
        } ?: return
        val mtime = withContext(Dispatchers.IO) { SafRepositoryAccess.lastModified(app, documentUri) }
        undoStack = EditorUndoStack(content)
        state = EditorState.Loaded(content, dirty = false, saving = false, baselineMtime = mtime)
        refreshZettelkasten(content)
    }

    class Factory(
        private val application: Application,
        private val repositoryId: Long,
        private val documentUri: Uri,
        private val fileName: String,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            EditorViewModel(application, repositoryId, documentUri, fileName) as T
    }
}
