package com.zettelium.app.data.storage

import android.content.Context
import android.net.Uri
import android.util.Log
import com.zettelium.app.data.AppDatabase
import com.zettelium.app.parser.Attachments
import com.zettelium.app.parser.ZettelkastenLinks

private const val TAG = "LinkRepair"

/**
 * Réparation des liens Zettelkasten `[[ancienNom|zkId]]` obsolètes (PLAN.md
 * section 5, "Garantie de résistance au renommage"). Repose sur l'index
 * `links`/`notes` (déjà à jour au moment de l'appel — donc toujours invoqué
 * *après* une (ré)indexation), jamais l'inverse.
 *
 * Deux entrées, comme `zettelkasten.qml` :
 *  - [repairBacklinksFor] : ciblé, à l'ouverture d'une note (rattrape un
 *    renommage fait hors de l'app depuis la dernière fois).
 *  - [repairAllLinks] : scan complet d'un dépôt, action manuelle.
 *
 * Chaque note touchée est réécrite via SAF puis réindexée (`Indexer.indexNote`)
 * pour que `notes`/`notes_fts`/`links` restent cohérents avec le fichier —
 * jamais de mise à jour de l'index qui ne reflèterait pas le fichier réel.
 */
class LinkRepair(private val context: Context) {
    private val database = AppDatabase.getInstance(context)
    private val indexer = Indexer(context)

    /**
     * Recherche, dans le même dépôt, les notes qui référencent [zkId] avec une
     * cible différente de [currentTarget] et les réécrit. [excludeDocumentUri]
     * évite de toucher le fichier actuellement ouvert dans l'éditeur (contenu
     * potentiellement non sauvegardé).
     */
    suspend fun repairBacklinksFor(
        repositoryId: Long,
        zkId: String,
        currentTarget: String,
        excludeDocumentUri: String,
    ) {
        val candidates = runCatching { database.linkDao().backlinksForZkId(repositoryId, zkId) }
            .getOrElse {
                Log.e(TAG, "Échec de lecture des backlinks pour $zkId", it)
                return
            }
        val treeUri = runCatching { database.repositoryDao().getById(repositoryId) }.getOrNull()?.treeUri?.let { Uri.parse(it) }
        for (note in candidates) {
            if (note.documentUri == excludeDocumentUri) continue
            repairNote(repositoryId, treeUri, note.documentUri, note.fileName) { content ->
                ZettelkastenLinks.repairLinks(content, zkId, currentTarget)
            }
        }
    }

    /** Scan complet d'un dépôt : reconstruit la table id -> nom courant, réécrit tous les liens obsolètes. Retourne le nombre de notes modifiées. */
    suspend fun repairAllLinks(repositoryId: Long): Int {
        val repository = runCatching { database.repositoryDao().getById(repositoryId) }.getOrNull()
        val includeExtension = repository?.includeExtensionInLinks ?: false
        val treeUri = repository?.treeUri?.let { Uri.parse(it) }
        val extensions = AppSettings.getInstance(context).noteExtensionsList()
        val notes = runCatching { database.noteDao().getAllForRepository(repositoryId) }
            .getOrElse {
                Log.e(TAG, "Échec de lecture des notes du dépôt $repositoryId", it)
                return 0
            }
        val currentTargetByZkId = notes.mapNotNull { note ->
            note.zkId?.let { it to ZettelkastenLinks.linkTarget(note.fileName, includeExtension, extensions) }
        }.toMap()
        var repairedCount = 0
        for (note in notes) {
            val repaired = repairNote(repositoryId, treeUri, note.documentUri, note.fileName) { content ->
                // Un seul scan générique du contenu (au lieu d'une compilation de regex +
                // un scan complet par zkId connu du dépôt, soit O(notes × zkId) au total) :
                // ne tente de réparer que les zkId réellement référencés dans CETTE note.
                val referencedZkIds = ZettelkastenLinks.findLinks(content).map { it.zkId }.toSet()
                var newContent = content
                for (zkId in referencedZkIds) {
                    val target = currentTargetByZkId[zkId] ?: continue
                    newContent = ZettelkastenLinks.repairLinks(newContent, zkId, target)
                }
                newContent
            }
            if (repaired) repairedCount++
        }
        return repairedCount
    }

    /** Après renommage d'images : met à jour leurs liens dans les autres notes du dépôt. Renvoie le nombre de notes modifiées. */
    suspend fun repairImageLinks(repositoryId: Long, renames: Map<String, String>, excludeDocumentUri: String): Int {
        val treeUri = database.repositoryDao().getById(repositoryId)?.treeUri?.let { Uri.parse(it) } ?: return 0
        var count = 0
        for (file in SafRepositoryAccess(context, treeUri).listAllNoteFilesRecursive()) {
            if (file.uri.toString() == excludeDocumentUri) continue
            val repaired = repairNote(repositoryId, treeUri, file.uri.toString(), file.name) { content ->
                if (Attachments.looksBinary(content)) content else Attachments.rewrite(content, file.folderPath, renames)
            }
            if (repaired) count++
        }
        return count
    }

    /** Lit, transforme, et — si le contenu a changé — réécrit + réindexe une note. Retourne `true` si modifiée. */
    private suspend fun repairNote(
        repositoryId: Long,
        repositoryTreeUri: Uri?,
        documentUri: String,
        fileName: String,
        transform: (String) -> String,
    ): Boolean = runCatching {
        val uri = Uri.parse(documentUri)
        val content = SafRepositoryAccess.readDocument(context, uri)
        val repaired = transform(content)
        if (repaired == content) return@runCatching false
        // writeDocumentSafely (round 42, CLAUDE.md) : fichier de secours dans backups/ avant
        // d'écraser une note existante — repairAllLinks peut réécrire beaucoup de notes d'affilée.
        SafRepositoryAccess.writeDocumentSafely(context, repositoryTreeUri, uri, fileName, repaired)
        indexer.indexNote(repositoryId, uri, fileName, repaired)
        Log.i(TAG, "Lien(s) réparé(s) dans \"$fileName\"")
        true
    }.getOrElse {
        Log.e(TAG, "Échec de réparation de $documentUri", it)
        false
    }
}
