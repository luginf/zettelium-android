package com.zettelium.app.data.storage

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val TAG = "BackupManager"

/**
 * Sauvegarde manuelle d'une note : copie horodatée dans un sous-dossier
 * `backups/` du dépôt (PLAN.md phase 6, pattern `backupFile()` de
 * writhdeck-android — adapté en SAF/`DocumentFile`, jamais de `java.io.File`
 * sur un dossier de dépôt, voir CLAUDE.md). Ce nom de sous-dossier
 * (`SafRepositoryAccess.BACKUPS_DIR_NAME`) est explicitement exclu de la
 * navigation par dossier et de l'indexation récursive (round 11bis, "gérer
 * les sous-dossiers") — sinon les sauvegardes apparaîtraient comme des notes
 * normales dans le navigateur/la recherche.
 */
class BackupManager(private val context: Context) {
    /** Crée une copie horodatée de [content] et retourne son nom, ou `null` en cas d'échec. */
    fun backup(repositoryTreeUri: Uri, fileName: String, content: String): String? = runCatching {
        val root = DocumentFile.fromTreeUri(context, repositoryTreeUri) ?: return@runCatching null
        val backupsDir = root.findFile(SafRepositoryAccess.BACKUPS_DIR_NAME)?.takeIf { it.isDirectory }
            ?: root.createDirectory(SafRepositoryAccess.BACKUPS_DIR_NAME)
            ?: return@runCatching null
        val dot = fileName.lastIndexOf('.')
        val base = if (dot > 0) fileName.substring(0, dot) else fileName
        val ext = if (dot > 0) fileName.substring(dot) else ""
        val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH'h'mm'm'ss", Locale.US).format(Date())
        val backupName = "${base}_$timestamp$ext"
        // mimeType "application/octet-stream" plutôt que "text/plain" : certains
        // DocumentsProvider ajoutent l'extension canonique du mimeType au nom de
        // fichier s'il ne la porte pas déjà (ici .txt), ce qui dupliquerait
        // l'extension déjà présente dans backupName (ex. "note.md" -> "note.md.txt").
        // "application/octet-stream" n'a pas d'extension canonique, donc le nom
        // demandé est conservé tel quel par les providers usuels.
        val backupFile = backupsDir.createFile("application/octet-stream", backupName) ?: return@runCatching null
        SafRepositoryAccess.writeDocument(context, backupFile.uri, content)
        backupFile.name ?: backupName
    }.getOrElse {
        Log.e(TAG, "Échec de la sauvegarde de $fileName", it)
        null
    }
}
