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
import com.zettelium.app.parser.Attachments
import com.zettelium.app.parser.levelOneTitle
import com.zettelium.app.data.AppDatabase
import com.zettelium.app.data.Note
import com.zettelium.app.data.storage.AppSettings
import com.zettelium.app.data.storage.BackupManager
import com.zettelium.app.data.storage.DurableConfigSync
import com.zettelium.app.data.storage.ImageFiles
import com.zettelium.app.data.storage.Indexer
import com.zettelium.app.data.storage.LinkRepair
import com.zettelium.app.data.storage.NoteCursorStore
import com.zettelium.app.data.storage.NoteFavoritesStore
import com.zettelium.app.data.storage.NoteFile
import com.zettelium.app.data.storage.NoteShortcuts
import com.zettelium.app.data.storage.SafRepositoryAccess
import com.zettelium.app.crypto.NoteCrypto
import com.zettelium.app.parser.Txt2TagsChecklist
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

    /**
     * Un bloc chiffré façon QOwnNotes (`qon-crypto: 2`, voir `NoteCrypto`) a été détecté
     * dans le fichier — le contenu déchiffré n'est pas encore disponible, l'UI doit
     * demander le mot de passe (voir `EditorViewModel.unlock`). [attemptFailed] : la
     * dernière tentative a échoué (mauvais mot de passe ou MAC invalide), pour afficher
     * un message d'erreur sans perdre le mot de passe déjà tapé côté UI.
     */
    data class PasswordRequired(val attemptFailed: Boolean = false) : EditorState

    /**
     * [baselineMtime] : mtime SAF du fichier tel que nous l'avons lu/écrit en dernier —
     * voir [ExternalConflict]. [isEncrypted] : la note a été déchiffrée à l'ouverture (ou
     * vient d'être chiffrée via `EditorViewModel.encryptNote`) — [content] reste TOUJOURS
     * le texte en clair (édition/undo/recherche/TOC portent tous sur ce texte), c'est
     * seulement l'écriture sur disque (voir `EditorViewModel.toDiskContent`) qui le
     * rechiffre à la volée avec le mot de passe mémorisé en session (`cryptoPassword`,
     * jamais dans cet état — évite qu'il apparaisse dans un `toString()`/log accidentel).
     */
    data class Loaded(
        val content: String,
        val dirty: Boolean,
        val saving: Boolean,
        val baselineMtime: Long,
        val isEncrypted: Boolean = false,
    ) : EditorState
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

    // Favori de la note ouverte (menu "Plus d'actions") - même store que `BrowserViewModel`.
    private val favoritesStore = NoteFavoritesStore.getInstance(application)
    var isFavorite by mutableStateOf(favoritesStore.isFavorite(documentUri.toString()))
        private set

    fun toggleFavorite() {
        val app = getApplication<Application>()
        favoritesStore.toggle(documentUri.toString())
        isFavorite = favoritesStore.isFavorite(documentUri.toString())
        DurableConfigSync.scheduleStateExport(app)
        viewModelScope.launch(Dispatchers.IO) { NoteShortcuts.refreshFavoriteShortcuts(app) }
    }
    private val indexer = Indexer(application)
    private val linkRepair = LinkRepair(application)
    private var repairedLinkKey: Pair<String, String>? = null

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

    // --- Notes chiffrées façon QOwnNotes (`qon-crypto: 2`, voir `NoteCrypto`) -------------
    // Le mot de passe n'est JAMAIS persisté (SharedPreferences/Room) — retour utilisateur
    // explicite, redemandé à chaque ouverture de note, gardé seulement en RAM pour la durée
    // de vie de ce ViewModel (perdu au kill du process ou en quittant la note). Ces champs
    // vivent hors de `EditorState` (pas dans `Loaded`) pour ne jamais apparaître dans un
    // `toString()`/log accidentel de l'état Compose.
    private var cryptoPassword: String? = null
    private var pendingEncryptedBlock: NoteCrypto.EncryptedBlockMatch? = null
    private var pendingRawContent: String = ""
    private var pendingMtime: Long = 0L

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
            // Garde-fou : ni image ni autre binaire dans l'éditeur (onglet ou raccourci ancien compris).
            if (content == null || Attachments.isImageName(fileName) || Attachments.looksBinary(content)) {
                state = EditorState.Unavailable
            } else {
                applyLoadedContent(content, mtime)
            }
        }
    }

    /**
     * Point d'entrée commun à [init] et [reloadFromDisk] : détecte un bloc chiffré
     * (`NoteCrypto.findEncryptedBlock`) dans le contenu brut du disque — s'il y en a un,
     * demande le mot de passe (sauf si un mot de passe de session est déjà connu ET
     * fonctionne encore, cas d'un rechargement après conflit externe pendant que la note
     * est déjà déverrouillée) plutôt que d'afficher directement le texte chiffré comme si
     * c'était du contenu normal.
     */
    private suspend fun applyLoadedContent(content: String, mtime: Long) {
        val block = NoteCrypto.findEncryptedBlock(content)
        val envelope = block?.envelope
        if (block == null || envelope == null) {
            undoStack = EditorUndoStack(content)
            state = EditorState.Loaded(content, dirty = false, saving = false, baselineMtime = mtime, isEncrypted = false)
            refreshZettelkasten(content)
            return
        }
        val cachedPassword = cryptoPassword
        val plaintext = cachedPassword?.let { pw -> withContext(Dispatchers.Default) { NoteCrypto.decrypt(envelope, pw) } }
        if (cachedPassword != null && plaintext != null) {
            val decryptedFull = NoteCrypto.buildDecryptedText(content, block, plaintext)
            undoStack = EditorUndoStack(decryptedFull)
            state = EditorState.Loaded(decryptedFull, dirty = false, saving = false, baselineMtime = mtime, isEncrypted = true)
            refreshZettelkasten(decryptedFull)
            return
        }
        cryptoPassword = null
        pendingRawContent = content
        pendingEncryptedBlock = block
        pendingMtime = mtime
        state = EditorState.PasswordRequired()
    }

    /**
     * Tentative de déverrouillage d'une note chiffrée (voir [EditorState.PasswordRequired]) —
     * [onResult] reçoit `true` si le mot de passe était correct (l'état passe à [EditorState.Loaded]
     * avec le texte déchiffré), `false` sinon (le mot de passe reste à saisir, l'UI affiche
     * une erreur).
     */
    fun unlock(password: String, onResult: (Boolean) -> Unit) {
        val block = pendingEncryptedBlock
        val envelope = block?.envelope
        if (block == null || envelope == null) return onResult(false)
        viewModelScope.launch {
            val plaintext = withContext(Dispatchers.Default) { NoteCrypto.decrypt(envelope, password) }
            if (plaintext == null) {
                state = EditorState.PasswordRequired(attemptFailed = true)
                onResult(false)
                return@launch
            }
            cryptoPassword = password
            val decryptedFull = NoteCrypto.buildDecryptedText(pendingRawContent, block, plaintext)
            undoStack = EditorUndoStack(decryptedFull)
            state = EditorState.Loaded(decryptedFull, dirty = false, saving = false, baselineMtime = pendingMtime, isEncrypted = true)
            pendingEncryptedBlock = null
            refreshZettelkasten(decryptedFull)
            onResult(true)
        }
    }

    /**
     * Annuler la demande de mot de passe (voir [EditorState.PasswordRequired]) — au lieu de
     * fermer la note (ancien comportement), affiche le contenu BRUT du fichier tel quel
     * (titre en clair + bloc chiffré jamais déchiffré) : on peut éditer le texte autour du
     * bloc chiffré (ex. ajouter des lignes avant/après), mais pas voir ni modifier son
     * contenu réel. `cryptoPassword` reste `null` — [toDiskContent] réécrira alors ce texte
     * tel quel (aucune tentative de rechiffrement sans mot de passe connu), donc le bloc
     * chiffré traverse intact tant que l'utilisateur ne le modifie pas lui-même à la main.
     */
    fun viewEncryptedWithoutPassword() {
        if (state !is EditorState.PasswordRequired) return
        undoStack = EditorUndoStack(pendingRawContent)
        state = EditorState.Loaded(pendingRawContent, dirty = false, saving = false, baselineMtime = pendingMtime, isEncrypted = true)
        pendingEncryptedBlock = null
        viewModelScope.launch { refreshZettelkasten(pendingRawContent) }
    }

    /**
     * "Chiffrer la note" (menu "Plus d'actions") — une note en clair. Le CONTENU affiché/
     * édité ne change pas (il reste le texte en clair, [EditorState.Loaded.content]) : seul
     * le drapeau [EditorState.Loaded.isEncrypted] bascule, la note sera réellement rechiffrée
     * au prochain enregistrement (voir [toDiskContent]).
     */
    fun encryptNote(password: String) {
        val current = state as? EditorState.Loaded ?: return
        if (current.isEncrypted) return
        cryptoPassword = password
        state = current.copy(isEncrypted = true, dirty = true)
        scheduleAutosave()
    }

    /**
     * "Déchiffrer la note" (retrait définitif du chiffrement, menu "Plus d'actions") — le
     * fichier sera enregistré en clair au prochain enregistrement. Ne change pas non plus le
     * contenu affiché (déjà en clair pendant l'édition), seulement le drapeau et l'oubli du
     * mot de passe de session (plus la note n'est plus considérée chiffrée).
     */
    fun decryptNotePermanently() {
        val current = state as? EditorState.Loaded ?: return
        if (!current.isEncrypted) return
        cryptoPassword = null
        state = current.copy(isEncrypted = false, dirty = true)
        scheduleAutosave()
    }

    /** Le contenu tel qu'il doit être écrit sur le disque — rechiffré à la volée (nouveaux
     *  salt/nonce à chaque appel, jamais réutilisés, comme QOwnNotes) si la note est
     *  actuellement chiffrée ; identique à [EditorState.Loaded.content] sinon. */
    private suspend fun toDiskContent(current: EditorState.Loaded): String {
        if (!current.isEncrypted) return current.content
        val password = cryptoPassword ?: return current.content
        return withContext(Dispatchers.Default) { NoteCrypto.encryptNoteText(current.content, password) }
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
            // Relit toutes les notes liées : une fois par (ID, cible), pas à chaque sauvegarde.
            if (repairedLinkKey != id to currentTarget) {
                linkRepair.repairBacklinksFor(repositoryId, id, currentTarget, documentUri.toString())
                repairedLinkKey = id to currentTarget
            }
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
    /** Titres de niveau 1 des notes liées (lus sur le disque), par ID Zettelkasten. */
    /** Tags du dépôt avec leur nombre de notes, les plus fréquents d'abord. */
    fun loadTagCounts(onResult: (List<Pair<String, Int>>) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val strings = withContext(Dispatchers.IO) { AppDatabase.getInstance(app).noteDao().getAllTagStrings(repositoryId) }
            val counts = strings.flatMap { it.split(' ') }.filter { it.isNotEmpty() }.groupingBy { it }.eachCount()
            onResult(counts.toList().sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first }))
        }
    }

    /** Installe un greffon dans le dépôt de greffons partagés s'il y en a un, sinon dans le dépôt courant. */
    fun installPlugin(fileName: String, source: String, onResult: (Boolean) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                val dao = AppDatabase.getInstance(app).repositoryDao()
                val repository = AppSettings.getInstance(app).globalPluginsRepositoryId.value?.let { dao.getById(it) }
                    ?: dao.getById(repositoryId)
                repository != null && SafRepositoryAccess(app, Uri.parse(repository.treeUri)).installPlugin(fileName, source)
            }
            onResult(ok)
        }
    }

    fun resolveLinkTitles(zkIds: Set<String>, markdown: Boolean, onResult: (Map<String, String>) -> Unit) {
        if (zkIds.isEmpty()) return onResult(emptyMap())
        val app = getApplication<Application>()
        viewModelScope.launch {
            val titles = withContext(Dispatchers.IO) {
                val dao = AppDatabase.getInstance(app).noteDao()
                zkIds.mapNotNull { zkId ->
                    val note = dao.findByZkId(repositoryId, zkId) ?: return@mapNotNull null
                    runCatching { levelOneTitle(SafRepositoryAccess.readDocument(app, Uri.parse(note.documentUri)), markdown) }
                        .getOrNull()?.let { zkId to it }
                }.toMap()
            }
            onResult(titles)
        }
    }

    fun resolveZkLink(zkId: String, onResolved: (Note?) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val note = withContext(Dispatchers.IO) {
                AppDatabase.getInstance(app).noteDao().findByZkId(repositoryId, zkId)
            }
            onResolved(note)
        }
    }

    /** Sauvegarde manuelle (PLAN.md phase 6) : copie horodatée du contenu actuel de l'éditeur, y
     *  compris non enregistré. Passe par [toDiskContent] (comme `performSave`) — sinon une note
     *  chiffrée écrirait son corps EN CLAIR dans `backups/`, contournant le chiffrement. */
    fun createBackup(onResult: (String?) -> Unit) {
        val current = state as? EditorState.Loaded ?: return onResult(null)
        val app = getApplication<Application>()
        viewModelScope.launch {
            val snapshot = toDiskContent(current)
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
            val repository = withContext(Dispatchers.IO) {
                AppDatabase.getInstance(app).repositoryDao().getById(repositoryId)
            } ?: return@launch
            if (current.dirty) {
                val diskContent = toDiskContent(current)
                val written = withContext(Dispatchers.IO) {
                    runCatching {
                        SafRepositoryAccess.writeDocumentSafely(
                            app, Uri.parse(repository.treeUri), documentUri, fileName, diskContent,
                        )
                    }.getOrDefault(false)
                }
                if (written) {
                    val mtime = withContext(Dispatchers.IO) { SafRepositoryAccess.lastModified(app, documentUri) }
                    state = current.copy(dirty = false, saving = false, baselineMtime = mtime)
                }
            }
            val newUri = withContext(Dispatchers.IO) {
                SafRepositoryAccess(app, Uri.parse(repository.treeUri)).renameNoteFile(documentUri, trimmed)
            } ?: return@launch
            val resolvedName = withContext(Dispatchers.IO) {
                androidx.documentfile.provider.DocumentFile.fromSingleUri(app, newUri)?.name
            } ?: trimmed
            withContext(Dispatchers.IO) { runCatching { indexer.indexRepository(repository, forceFull = true) } }
            // Le favori (clé = URI, voir `NoteFavoritesStore`) suit la note à travers ce
            // second chemin de renommage (menu "Plus d'actions" de l'éditeur, distinct du
            // clic long dans `BrowserScreen`) — sinon il "disparaîtrait" silencieusement.
            val favoritesStore = NoteFavoritesStore.getInstance(app)
            if (favoritesStore.isFavorite(documentUri.toString())) {
                favoritesStore.rekey(documentUri.toString(), newUri.toString())
                DurableConfigSync.scheduleStateExport(app)
                withContext(Dispatchers.IO) { NoteShortcuts.refreshFavoriteShortcuts(app) }
            }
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
            val raw = withContext(Dispatchers.IO) {
                runCatching { SafRepositoryAccess.readDocument(app, backupUri) }.getOrNull()
            } ?: return@launch
            // Une sauvegarde d'une note chiffrée est elle-même chiffrée (voir [toDiskContent]) :
            // déchiffrer avec le mot de passe de session avant de charger, sinon le bloc
            // `qon-crypto` brut apparaîtrait tel quel comme "contenu" de la note.
            val password = cryptoPassword
            val block = if (password != null) NoteCrypto.findEncryptedBlock(raw) else null
            val envelope = block?.envelope
            val content = if (envelope != null) {
                val plaintext = withContext(Dispatchers.Default) { NoteCrypto.decrypt(envelope, password!!) }
                if (plaintext != null) NoteCrypto.buildDecryptedText(raw, block, plaintext) else raw
            } else {
                raw
            }
            updateContent(content)
            onRestored()
        }
    }

    /**
     * Greffons JS disponibles dans le sous-dossier `plugins/` du dépôt (menu "Plus
     * d'actions" — voir `~/src/zettelium/zettelium-plugins/CLAUDE.md` et [runPlugin]), plus
     * ceux du dépôt "source partagée" désigné dans les réglages
     * ([AppSettings.globalPluginsRepositoryId]), s'il y en a un — évite de dupliquer un
     * greffon dans chaque dépôt. En cas de nom identique dans les deux, le dépôt courant
     * l'emporte (même précédence custom-sur-défaut que les cartes hors ligne).
     * [PluginEntry.displayName] est `Plugin.name` (lu en évaluant chaque script — voir
     * `PluginHost.readName`), pas le nom de fichier, sinon celui-ci en repli.
     */
    fun loadPlugins(onResult: (List<com.zettelium.app.plugin.PluginEntry>) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val dao = AppDatabase.getInstance(app).repositoryDao()
            val repository = withContext(Dispatchers.IO) { dao.getById(repositoryId) }
                ?: return@launch onResult(emptyList())
            val globalRepositoryId = AppSettings.getInstance(app).globalPluginsRepositoryId.value
            val entries = withContext(Dispatchers.IO) {
                val local = SafRepositoryAccess(app, Uri.parse(repository.treeUri)).listPluginFiles()
                val files = if (globalRepositoryId == null || globalRepositoryId == repositoryId) {
                    local
                } else {
                    val global = dao.getById(globalRepositoryId)
                        ?.let { SafRepositoryAccess(app, Uri.parse(it.treeUri)).listPluginFiles() }
                        .orEmpty()
                    val localNames = local.map { it.name }.toSet()
                    (local + global.filter { it.name !in localNames }).sortedBy { it.name }
                }
                files.map { file ->
                    val source = runCatching { SafRepositoryAccess.readDocument(app, file.uri) }.getOrNull()
                    val displayName = source?.let { com.zettelium.app.plugin.PluginHost.readName(it, java.util.Locale.getDefault().language) } ?: file.name
                    com.zettelium.app.plugin.PluginEntry(file.uri, file.name, displayName, com.zettelium.app.plugin.declaresPluginOptions(source), source != null && com.zettelium.app.plugin.PluginApi.needsNewerApp(source))
                }
            }
            onResult(entries)
        }
    }

    /**
     * Choix déclarés par un greffon (`Plugin.choices`), à proposer à l'utilisateur avant
     * [runPlugin] ; liste vide si le greffon n'en déclare pas (ou illisible).
     */
    fun readPluginChoices(pluginUri: Uri, onResult: (List<com.zettelium.app.plugin.PluginChoice>) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val choices = withContext(Dispatchers.IO) {
                val source = runCatching { SafRepositoryAccess.readDocument(app, pluginUri) }.getOrNull()
                // Greffon trop récent : pas de question, [runPlugin] renvoie tout de suite la demande de mise à jour.
                source?.takeIf { !com.zettelium.app.plugin.PluginApi.needsNewerApp(it) }?.let { com.zettelium.app.plugin.PluginHost.readChoices(it, java.util.Locale.getDefault().language) }.orEmpty()
            }
            onResult(choices)
        }
    }

    /**
     * Exécute un greffon (voir [com.zettelium.app.plugin.PluginHost]) sur le contenu actuel
     * de la note, à partir de [cursor] (position du curseur au moment de l'appel), avec
     * [selection] (texte sélectionné, `""` si aucun) et [choice] (id choisi parmi
     * `Plugin.choices`, `""` sinon). Renvoie via [onResult] le résultat du greffon - texte de
     * remplacement (potentiellement porteur de [PLUGIN_CURSOR_MARKER]), message ou image à
     * afficher, voir [com.zettelium.app.plugin.PluginOutcome] - ou `null` en cas d'échec
     * (exception JS, `Plugin`/`Plugin.action` absent) ; la note n'est alors pas modifiée.
     * N'appelle PAS [updateContent] elle-même : c'est à l'appelant (`EditorScreen`) de retirer
     * le marqueur de curseur et de muter l'`Editable` directement (comme pour
     * `insertAtCursor`/`applyFormatting`) - le `TextWatcher` existant propage ensuite le
     * changement vers `updateContent` (dirty, autosave, pile annuler/rétablir), avec un
     * positionnement de curseur précis plutôt que le clamp générique de la reconciliation
     * `AndroidView.update`.
     */
    fun runPlugin(
        pluginUri: Uri,
        cursor: Int,
        selection: String,
        choice: String,
        onResult: (com.zettelium.app.plugin.PluginOutcome?) -> Unit,
    ) {
        val app = getApplication<Application>()
        val current = state as? EditorState.Loaded ?: return onResult(null)
        viewModelScope.launch {
            val source = withContext(Dispatchers.IO) {
                runCatching { SafRepositoryAccess.readDocument(app, pluginUri) }.getOrNull()
            } ?: return@launch onResult(null)
            val options = withContext(Dispatchers.IO) {
                runCatching {
                    val repository = AppDatabase.getInstance(app).repositoryDao().getById(repositoryId) ?: return@runCatching emptyMap()
                    val home = com.zettelium.app.plugin.PluginSettings.homeTreeUri(app, repository.treeUri)
                    val name = androidx.documentfile.provider.DocumentFile.fromSingleUri(app, pluginUri)?.name.orEmpty()
                    com.zettelium.app.plugin.PluginSettings.read(app, home).options[name].orEmpty()
                }.getOrDefault(emptyMap())
            }
            val result = withContext(Dispatchers.Default) {
                var effectiveSelection = selection
                if (effectiveSelection.isEmpty() && com.zettelium.app.plugin.PluginHost.usesClipboard(source)) {
                    val clipboard = app.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    effectiveSelection = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(app)?.toString().orEmpty()
                }
                com.zettelium.app.plugin.PluginHost.runAction(source, current.content, cursor, effectiveSelection, choice, java.util.Locale.getDefault().language, fileName.substringBeforeLast('.'), options, com.zettelium.app.data.storage.AppSettings.getInstance(app).markupPreference.value)
            }
            onResult(result)
        }
    }

    /** Nom libre proposé pour la nouvelle note d'un greffon, dans le dossier de la note ouverte. */
    fun proposeNoteName(name: String, onResult: (String) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val free = withContext(Dispatchers.IO) {
                val (access, _, parentId) = currentFolder() ?: return@withContext name
                com.zettelium.app.plugin.freeNoteName(name, access.childNames(parentId), AppSettings.getInstance(app).noteExtensionsList())
            }
            onResult(free)
        }
    }

    /** Crée [name] à côté de la note ouverte ; [onResult] reçoit `null` si le nom existe ou en cas d'échec. */
    fun createSiblingNote(name: String, onResult: (Pair<Uri, String>?, alreadyExists: Boolean) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            var exists = false
            val created = withContext(Dispatchers.IO) {
                val (access, folderPath, parentId) = currentFolder() ?: return@withContext null
                val fileName = com.zettelium.app.plugin.withNoteExtension(name, AppSettings.getInstance(app).noteExtensionsList())
                // SAF suffixe "(1)" au lieu de refuser un nom pris : vérifier avant.
                if (fileName.lowercase() in access.childNames(parentId)) {
                    exists = true
                    return@withContext null
                }
                val uri = access.createNoteFile(fileName, parentId) ?: return@withContext null
                Indexer(app).indexNote(repositoryId, uri, fileName, content = "", folderPath = folderPath)
                uri to fileName
            }
            onResult(created, exists)
        }
    }

    private suspend fun currentFolder(): Triple<SafRepositoryAccess, String, String>? {
        val app = getApplication<Application>()
        val database = AppDatabase.getInstance(app)
        val repository = database.repositoryDao().getById(repositoryId) ?: return null
        val folderPath = database.noteDao().getByUri(repositoryId, documentUri.toString())?.folderPath ?: ""
        val access = SafRepositoryAccess(app, Uri.parse(repository.treeUri))
        val parentId = access.folderDocumentId(folderPath) ?: return null
        return Triple(access, folderPath, parentId)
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

    private suspend fun noteRepository(): Pair<SafRepositoryAccess, String>? = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        val database = AppDatabase.getInstance(app)
        val repository = database.repositoryDao().getById(repositoryId) ?: return@withContext null
        val folder = database.noteDao().getByUri(repositoryId, documentUri.toString())?.folderPath ?: ""
        SafRepositoryAccess(app, Uri.parse(repository.treeUri)) to folder
    }

    private val noteStem: String
        get() = ZettelkastenLinks.stripNoteExtension(fileName, AppSettings.getInstance(getApplication()).noteExtensionsList())

    /** Chemin dépôt de l'image dont le lien contient la sélection, ou `null`. */
    fun imageAt(content: String, start: Int, end: Int, onResult: (String?) -> Unit) {
        val path = Attachments.imageRefs(content)
            .firstOrNull { (range, _) -> minOf(start, end) <= range.last + 1 && maxOf(start, end) >= range.first }?.second
            ?: return onResult(null)
        viewModelScope.launch {
            val folder = noteRepository()?.second ?: return@launch onResult(null)
            onResult(Attachments.resolve(folder, path))
        }
    }

    /** "Insérer une image" : copie dans le dépôt (voir `ImageFiles.import`) ; [onResult] reçoit la syntaxe à insérer. */
    fun insertImage(bytes: ByteArray, stem: String, ext: String, mimeType: String, onResult: (String?) -> Unit) {
        val app = getApplication<Application>()
        val settings = AppSettings.getInstance(app)
        viewModelScope.launch {
            val (access, folder) = noteRepository() ?: return@launch onResult(null)
            val idBase = if (settings.imageNaming.value == "id") zkId ?: noteStem else null
            val path = withContext(Dispatchers.IO) {
                runCatching { ImageFiles.import(app, access, folder, bytes, stem, ext, mimeType, idBase) }.getOrNull()
            }
            onResult(path?.let { Attachments.syntax(it, settings.markdownPreferred) })
        }
    }

    /** Chemins (relatifs au dépôt) des images citées dans [content] et présentes sur le disque. */
    fun existingImages(content: String, onResult: (List<String>) -> Unit) {
        viewModelScope.launch {
            val (access, folder) = noteRepository() ?: return@launch onResult(emptyList())
            onResult(
                withContext(Dispatchers.IO) {
                    val cache = HashMap<String, Set<String>>()
                    Attachments.imageRefs(content).mapNotNull { Attachments.resolve(folder, it.second) }.distinct().filter { path ->
                        val dir = path.substringBeforeLast('/', "")
                        path.substringAfterLast('/') in cache.getOrPut(dir) { access.folderFiles(dir).keys }
                    }
                },
            )
        }
    }

    /** Nouveaux noms proposés ; [mode] : `note`, `id` ou `free` (alors [freeName]). [indexed] : suffixe `.NN`. */
    fun planImageRenames(paths: List<String>, mode: String, freeName: String, indexed: Boolean, onResult: (Map<String, String>) -> Unit) {
        viewModelScope.launch {
            val (access, _) = noteRepository() ?: return@launch onResult(emptyMap())
            val base = when (mode) {
                "note" -> noteStem
                "id" -> zkId ?: noteStem
                else -> freeName
            }
            onResult(
                withContext(Dispatchers.IO) {
                    Attachments.planRenames(paths, base, indexed) { dir -> access.folderFiles(dir).keys }
                },
            )
        }
    }

    /** Taille (octets) et dernière modification (epoch ms) du fichier de la note. */
    fun noteInfo(onResult: (Long, Long) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val (size, mtime) = withContext(Dispatchers.IO) {
                val doc = androidx.documentfile.provider.DocumentFile.fromSingleUri(app, documentUri)
                (doc?.length() ?: 0L) to (doc?.lastModified() ?: 0L)
            }
            onResult(size, mtime)
        }
    }

    /** Supprime le fichier de la note puis nettoie favoris, onglet et index. */
    fun deleteNote(onDone: (Boolean) -> Unit) {
        val app = getApplication<Application>()
        autosaveJob?.cancel()
        viewModelScope.launch {
            val repository = withContext(Dispatchers.IO) {
                AppDatabase.getInstance(app).repositoryDao().getById(repositoryId)
            }
            if (repository == null) return@launch onDone(false)
            val note = withContext(Dispatchers.IO) { AppDatabase.getInstance(app).noteDao().getByUri(repositoryId, documentUri.toString()) }
            val relPath = note?.let { if (it.folderPath.isEmpty()) it.fileName else "${it.folderPath}/${it.fileName}" } ?: fileName
            val deleted = withContext(Dispatchers.IO) {
                SafRepositoryAccess(app, Uri.parse(repository.treeUri)).deleteNoteFile(documentUri)
            }
            if (deleted) {
                favoritesStore.setFavorite(documentUri.toString(), false)
                com.zettelium.app.data.storage.OpenTabsStore.getInstance(app).close(documentUri.toString())
                DurableConfigSync.scheduleStateExport(app)
                viewModelScope.launch(Dispatchers.IO) {
                    com.zettelium.app.data.storage.RepoSettingsFile.updateFavorites(app, Uri.parse(repository.treeUri)) { it.remove(relPath) }
                    Indexer(app).indexRepository(repository)
                }
            }
            onDone(deleted)
        }
    }

    /** Dépôt (URI de l'arbre), dossier et chemin de la note pour la gestion des images. */
    fun imageManagerInfo(onResult: (Uri, String, String) -> Unit) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val info = withContext(Dispatchers.IO) {
                val database = AppDatabase.getInstance(app)
                val repository = database.repositoryDao().getById(repositoryId) ?: return@withContext null
                val folder = database.noteDao().getByUri(repositoryId, documentUri.toString())?.folderPath ?: ""
                Triple(Uri.parse(repository.treeUri), folder, if (folder.isEmpty()) fileName else "$folder/$fileName")
            } ?: return@launch
            onResult(info.first, info.second, info.third)
        }
    }

    /** Retire du texte les lignes qui ne contiennent que l'image [path] (annulable comme une frappe). */
    fun removeImageLines(folder: String, path: String) {
        (state as? EditorState.Loaded)?.let { updateContent(Attachments.removeImageLines(it.content, folder, path)) }
    }

    /** Renomme les fichiers puis les liens : ici via [onRewritten], ailleurs dans le dépôt sur disque. */
    fun renameImages(renames: Map<String, String>, onDone: (Int) -> Unit) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val (access, folder) = noteRepository() ?: return@launch onDone(0)
            val done = withContext(Dispatchers.IO) { ImageFiles.renameFiles(app, access, renames) }
            if (done.isNotEmpty()) {
                (state as? EditorState.Loaded)?.let { updateContent(Attachments.rewrite(it.content, folder, done)) }
                save()
                withContext(Dispatchers.IO) { linkRepair.repairImageLinks(repositoryId, done, documentUri.toString()) }
            }
            onDone(done.size)
        }
    }

    /**
     * Bascule une case à cocher (round "listes") depuis l'aperçu — traitée comme une frappe
     * normale ([updateContent] : marque `dirty`, planifie l'autosave, alimente la pile
     * annuler/rétablir), même raisonnement que [restoreBackup] : l'utilisateur garde la main
     * (bouton "Enregistrer", garde-fous de sortie/conflit externe existants) plutôt qu'une
     * écriture directe du fichier au tap. [index] : indice fourni par `EditorScreen`
     * (`Txt2TagsChecklist.assignIndices`, résolu à partir de l'item de liste cliqué) — pas de
     * mutation si la case n'existe plus (contenu déjà modifié entre-temps).
     */
    fun toggleChecklistItem(index: Int) {
        val current = state as? EditorState.Loaded ?: return
        val newContent = Txt2TagsChecklist.toggle(current.content, index) ?: return
        updateContent(newContent)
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
        // `diskContent` : rechiffré à la volée si la note est chiffrée (voir [toDiskContent])
        // — `snapshot` (texte en clair) reste ce qui alimente `refreshZettelkasten` et la
        // comparaison de fin de fonction, seule l'écriture SAF/l'indexation portent sur les
        // octets réellement écrits sur le disque.
        val diskContent = toDiskContent(current)
        val writeSucceeded = withContext(Dispatchers.IO) {
            val treeUri = AppDatabase.getInstance(app).repositoryDao().getById(repositoryId)?.treeUri?.let { Uri.parse(it) }
            // writeDocumentSafely (round 42, CLAUDE.md) : passe par un fichier de secours
            // dans backups/ avant d'écraser le fichier existant, pour ne pas perdre la note
            // si l'écriture principale est interrompue en cours de route.
            val succeeded = runCatching {
                SafRepositoryAccess.writeDocumentSafely(app, treeUri, documentUri, fileName, diskContent)
            }.getOrDefault(false)
            // Réindexation incrémentale "au save" (PLAN.md phase 4) : pas besoin de
            // rescanner tout le dépôt, on connaît déjà le contenu écrit. Ne doit
            // jamais faire échouer la sauvegarde elle-même si l'indexation plante.
            runCatching { indexer.indexNote(repositoryId, documentUri, fileName, diskContent) }
            succeeded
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
        // Même détection chiffrement qu'à l'ouverture (voir [applyLoadedContent]) : si un
        // mot de passe de session est déjà connu et fonctionne encore, redéchiffre
        // silencieusement (ce n'est pas une "nouvelle ouverture" — la note était déjà
        // déverrouillée avant ce rechargement, déclenché par un conflit externe) ; sinon
        // re-demande le mot de passe plutôt que d'afficher le texte chiffré brut.
        applyLoadedContent(content, mtime)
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
