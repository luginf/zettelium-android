package com.zettelium.app.data.storage

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.room.withTransaction
import com.zettelium.app.data.AppDatabase
import com.zettelium.app.data.Link
import com.zettelium.app.data.Note
import com.zettelium.app.data.NoteFts
import com.zettelium.app.data.Repository
import com.zettelium.app.parser.Txt2TagsParser
import com.zettelium.app.parser.ZettelkastenLinks
import com.zettelium.app.parser.extractTitle
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "Indexer"

// Un verrou par dépôt, partagé entre toutes les instances d'`Indexer` (pas un champ
// d'instance : `BrowserViewModel`/`EditorViewModel` créent chacun leur propre `Indexer`).
// Sans ça, plusieurs déclencheurs concurrents pour le MÊME dépôt (ouverture du
// navigateur, delete/rename/move, réindexation forcée par changement de réglage)
// peuvent chacun lire un instantané Room/SAF avant que l'autre n'ait commité sa
// transaction, et l'un peut ensuite écraser/ressusciter les lignes de l'autre.
private val repositoryMutexes = ConcurrentHashMap<Long, Mutex>()
private fun mutexForRepository(repositoryId: Long): Mutex =
    repositoryMutexes.computeIfAbsent(repositoryId) { Mutex() }

/**
 * (Ré)indexation d'un dépôt vers Room/FTS — projection reconstructible,
 * jamais de donnée métier qui n'existerait que dans Room (CLAUDE.md).
 *
 * Deux modes, correspondant à PLAN.md section 8 phase 4 :
 *  - [indexRepository] : scan complet d'un dépôt (à l'ouverture du
 *    navigateur, ou pour rafraîchir manuellement) — efface puis reconstruit
 *    tout l'index de ce dépôt.
 *  - [indexNote] : réindexation incrémentale d'une seule note (appelée
 *    après une sauvegarde réussie dans l'éditeur), sans rescanner tout le
 *    dépôt.
 */
class Indexer(private val context: Context) {
    private val database = AppDatabase.getInstance(context)

    /**
     * [forceFull] contourne le cache incrémental par mtime (reparse tout, même les
     * fichiers inchangés) — nécessaire quand un réglage qui affecte le résultat du
     * parsing change sans qu'aucun fichier ne soit touché, ex. `AppSettings.idPattern`
     * (voir `AppSettings.setIdPattern` round 12 : une note déjà indexée gardait un
     * `zkId` figé, calculé avec l'ancien motif, tant que son fichier n'était pas
     * modifié — bug réel rapporté par l'utilisateur, motif custom "ignoré").
     */
    suspend fun indexRepository(repository: Repository, forceFull: Boolean = false) = mutexForRepository(repository.id).withLock {
        val files = runCatching {
            // Récursif (round 11bis, "gérer les sous-dossiers") : recherche/tags/backlinks
            // doivent couvrir tout l'arbre, pas seulement la racine — voir
            // `SafRepositoryAccess.listAllNoteFilesRecursive`.
            SafRepositoryAccess(context, Uri.parse(repository.treeUri)).listAllNoteFilesRecursive()
        }.getOrElse {
            Log.e(TAG, "Impossible de lister les fichiers du dépôt ${repository.id}", it)
            return@withLock
        }
        val existingByUri = database.noteDao().getAllForRepository(repository.id).associateBy { it.documentUri }
        val currentUris = files.map { it.uri.toString() }.toSet()
        val now = System.currentTimeMillis()

        // Auto-guérison (round 12bis) : si le motif d'ID a changé depuis la dernière
        // réindexation *complète* de CE dépôt (peu importe si c'est via `setIdPattern`
        // ou parce que le motif était déjà configuré avant la mise à jour de l'appli —
        // voir `AppSettings.needsIdPatternReindex`), force une passe complète ici, sans
        // attendre une action explicite de l'utilisateur.
        val settings = AppSettings.getInstance(context)
        val idPatternChanged = settings.needsIdPatternReindex(repository.id)
        val effectiveForceFull = forceFull || idPatternChanged

        // Une note dont le contenu est illisible ou dont le parsing échoue (syntaxe
        // inattendue dans un vrai fichier utilisateur, pas couverte par les tests) ne
        // doit jamais faire planter l'indexation des AUTRES notes du dépôt — on
        // l'ignore et on continue, plutôt que de laisser une exception remonter et
        // tuer la coroutine (donc l'appli, cf. incident "plante après ajout de dépôt").
        //
        // Ne relit/reparse que les fichiers nouveaux ou modifiés depuis la dernière
        // indexation (comparaison sur le mtime SAF réel, stocké dans Note.lastModified) :
        // rouvrir un gros dépôt (300+ fichiers) sans ce filtre relit et reparse TOUT à
        // chaque fois (~20s rapportés par l'utilisateur pour 360 fichiers), alors que
        // rien n'a changé la plupart du temps. `mtime == 0L` (provider qui n'expose pas
        // cette métadonnée) désactive prudemment le cache pour ce fichier — on retombe
        // sur le comportement précédent (toujours reparser) plutôt que de risquer un
        // contenu périmé indéfiniment.
        val entries = files.mapNotNull { file ->
            val uri = file.uri.toString()
            val mtime = file.lastModified
            val existing = existingByUri[uri]
            if (!effectiveForceFull && existing != null && mtime != 0L && existing.lastModified == mtime) return@mapNotNull null
            runCatching {
                val content = SafRepositoryAccess.readDocument(context, file.uri)
                buildEntry(repository.id, uri, file.name, content, fileLastModified = mtime, indexedAt = now, folderPath = file.folderPath)
            }.getOrElse {
                Log.e(TAG, "Échec d'indexation de ${file.uri}", it)
                null
            }
        }
        val removedUris = existingByUri.keys - currentUris

        database.withTransaction {
            for (uri in removedUris) {
                database.noteDao().deleteFtsByUri(repository.id, uri)
                database.noteDao().deleteNoteByUri(repository.id, uri)
                database.linkDao().deleteLinksByUri(repository.id, uri)
            }
            for (entry in entries) {
                database.noteDao().deleteFtsByUri(repository.id, entry.note.documentUri)
                database.noteDao().deleteNoteByUri(repository.id, entry.note.documentUri)
                database.linkDao().deleteLinksByUri(repository.id, entry.note.documentUri)
                insertEntry(entry)
            }
        }
        if (idPatternChanged) settings.markIdPatternIndexed(repository.id, settings.idPattern.value)
    }

    /**
     * [folderPath] : si fourni (note tout juste créée dans un sous-dossier, voir
     * `BrowserViewModel.createNote`), utilisé tel quel. Sinon préserve le `folderPath`
     * existant en base — une sauvegarde normale ne déplace jamais le fichier, pas besoin
     * (et pas moyen simple) de le redéterminer ici.
     */
    suspend fun indexNote(repositoryId: Long, documentUri: Uri, fileName: String, content: String, folderPath: String? = null) =
        mutexForRepository(repositoryId).withLock {
            val entry = runCatching {
                val mtime = SafRepositoryAccess.lastModified(context, documentUri)
                val resolvedFolderPath = folderPath
                    ?: database.noteDao().getByUri(repositoryId, documentUri.toString())?.folderPath
                    ?: ""
                buildEntry(repositoryId, documentUri.toString(), fileName, content, fileLastModified = mtime, indexedAt = System.currentTimeMillis(), folderPath = resolvedFolderPath)
            }.getOrElse {
                Log.e(TAG, "Échec d'indexation de $documentUri", it)
                return@withLock
            }
            database.withTransaction {
                database.noteDao().deleteFtsByUri(repositoryId, entry.note.documentUri)
                database.noteDao().deleteNoteByUri(repositoryId, entry.note.documentUri)
                database.linkDao().deleteLinksByUri(repositoryId, entry.note.documentUri)
                insertEntry(entry)
            }
        }

    private suspend fun insertEntry(entry: IndexEntry) {
        val noteId = database.noteDao().insertNote(entry.note)
        database.noteDao().insertFts(entry.toFts(noteId))
        for (link in entry.links) {
            database.linkDao().insertLink(
                Link(
                    repositoryId = entry.note.repositoryId,
                    fromDocumentUri = entry.note.documentUri,
                    toZkId = link.zkId,
                    rawTarget = link.rawTarget,
                ),
            )
        }
    }

    private fun buildEntry(
        repositoryId: Long,
        documentUri: String,
        fileName: String,
        content: String,
        fileLastModified: Long,
        indexedAt: Long,
        folderPath: String = "",
    ): IndexEntry {
        val blocks = Txt2TagsParser.parse(content)
        val title = extractTitle(blocks, fallback = fileName)
        val tags = TagExtractor.extract(content)
        val zkId = ZettelkastenLinks.extractId(fileName, content, AppSettings.getInstance(context).compiledIdRegex())
        val links = ZettelkastenLinks.findLinks(content)
        val note = Note(
            repositoryId = repositoryId,
            documentUri = documentUri,
            fileName = fileName,
            folderPath = folderPath,
            title = title,
            zkId = zkId,
            lastModified = fileLastModified,
            lastIndexed = indexedAt,
        )
        return IndexEntry(note, content, tags, links)
    }

    private data class IndexEntry(
        val note: Note,
        val content: String,
        val tags: Set<String>,
        val links: List<ZettelkastenLinks.LinkRef>,
    ) {
        fun toFts(noteId: Long) = NoteFts(
            rowid = noteId,
            fileName = note.fileName,
            title = note.title,
            body = content,
            tags = tags.joinToString(" "),
        )
    }
}
