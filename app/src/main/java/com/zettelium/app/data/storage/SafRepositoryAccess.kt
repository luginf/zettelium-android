package com.zettelium.app.data.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.documentfile.provider.DocumentFile
import com.zettelium.app.parser.Attachments

/**
 * Wrapper `DocumentFile` autour d'un dépôt (dossier SAF). Aucun `java.io.File`
 * ici — voir CLAUDE.md, "Ne jamais faire". C'est le seul point d'accès aux
 * fichiers d'un dépôt ; l'indexeur et l'éditeur passeront par cette classe.
 */
class SafRepositoryAccess(
    private val context: Context,
    private val treeUri: Uri,
) {
    /** Racine du dépôt, ou `null` si l'URI n'est plus accessible (dossier déplacé/retiré). */
    fun root(): DocumentFile? = DocumentFile.fromTreeUri(context, treeUri)

    /**
     * Contenu direct (sous-dossiers + fichiers notes) d'UN dossier du dépôt —
     * [parentDocumentId] nul = racine. Un seul niveau, pas récursif : c'est la
     * navigation par dossier de `BrowserScreen` (round 11bis, "gérer les
     * sous-dossiers"). Voir [listAllNoteFilesRecursive] pour l'indexation, qui
     * elle doit couvrir tout l'arbre (recherche/tags/backlinks).
     */
    fun listChildren(parentDocumentId: String? = null): FolderContents {
        val documentId = parentDocumentId
            ?: runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return FolderContents(emptyList(), emptyList())
        val folders = mutableListOf<FolderEntry>()
        val files = mutableListOf<NoteFile>()
        val images = mutableListOf<NoteFile>()
        val listImages = AppSettings.getInstance(context).listImages.value
        queryChildren(documentId) { id, name, mime, modified ->
            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                if (name != BACKUPS_DIR_NAME) folders.add(FolderEntry(id, name))
            } else if (Attachments.isImageName(name)) {
                if (listImages) images.add(NoteFile(DocumentsContract.buildDocumentUriUsingTree(treeUri, id), name, modified))
            } else if (isNoteFileName(name)) {
                files.add(NoteFile(DocumentsContract.buildDocumentUriUsingTree(treeUri, id), name, modified))
            }
        }
        return FolderContents(folders.sortedBy { it.name }, files.sortedBy { it.name }, images.sortedBy { it.name })
    }

    /**
     * Tous les fichiers notes du dépôt, sous-dossiers compris (parcours récursif en
     * profondeur) — pour l'indexation : recherche/tags/backlinks doivent couvrir tout
     * l'arbre, pas seulement la racine. [NoteFile.folderPath] porte le chemin relatif
     * (vide à la racine, `"A/B"` pour un fichier dans `A/B`), affiché dans les résultats
     * de recherche pour donner le contexte (voir `SearchScreen`). `backups/` est
     * explicitement exclu (voir `BackupManager` — sinon les copies horodatées
     * apparaîtraient comme des notes normales dans le navigateur/la recherche).
     */
    fun listAllNoteFilesRecursive(): List<NoteFile> {
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return emptyList()
        val result = mutableListOf<NoteFile>()
        walk(rootId, "", result)
        return result.sortedBy { "${it.folderPath}/${it.name}" }
    }

    private fun walk(documentId: String, folderPath: String, out: MutableList<NoteFile>) {
        queryChildren(documentId) { id, name, mime, modified ->
            if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                if (name != BACKUPS_DIR_NAME) {
                    walk(id, if (folderPath.isEmpty()) name else "$folderPath/$name", out)
                }
            } else if (isNoteFileName(name)) {
                val uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
                out.add(NoteFile(uri, name, modified, folderPath))
            }
        }
    }

    /** Image du dépôt : [path] relatif à la racine, avec `/`. */
    class RepoImage(val uri: Uri, val path: String, val sizeBytes: Long) {
        val name: String get() = path.substringAfterLast('/')
    }

    /** Images et notes de tout le dépôt, une requête par dossier ; ni `backups/` ni `plugins/`. */
    class RepoScan(val images: List<RepoImage>, val notes: List<NoteFile>)

    fun scanImagesAndNotes(): RepoScan {
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return RepoScan(emptyList(), emptyList())
        val images = mutableListOf<RepoImage>()
        val notes = mutableListOf<NoteFile>()
        fun walkAll(documentId: String, folderPath: String) {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                DocumentsContract.Document.COLUMN_SIZE,
            )
            val folders = mutableListOf<Pair<String, String>>()
            runCatching {
                context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    while (cursor.moveToNext()) {
                        val id = cursor.getString(0)
                        val name = cursor.getString(1) ?: continue
                        val mime = cursor.getString(2)
                        val modified = cursor.getLong(3)
                        val size = if (cursor.isNull(4)) 0L else cursor.getLong(4)
                        val path = if (folderPath.isEmpty()) name else "$folderPath/$name"
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (name != BACKUPS_DIR_NAME && name != PLUGINS_DIR_NAME) folders.add(id to path)
                        } else if (Attachments.isImageName(name)) {
                            images.add(RepoImage(DocumentsContract.buildDocumentUriUsingTree(treeUri, id), path, size))
                        } else if (isNoteFileName(name)) {
                            notes.add(NoteFile(DocumentsContract.buildDocumentUriUsingTree(treeUri, id), name, modified, folderPath, size))
                        }
                    }
                }
            }
            for ((id, path) in folders) walkAll(id, path)
        }
        walkAll(rootId, "")
        return RepoScan(images.sortedBy { it.path.lowercase() }, notes)
    }

    /**
     * Requête SQL unique par dossier (nom, mimetype, date de modification) — jamais
     * `DocumentFile.listFiles()` + les getters `.name`/`.isFile`/`.lastModified()`, qui
     * déclenchent chacun leur PROPRE requête `ContentResolver` par enfant (coûteux sur
     * un gros dépôt, voir SKILLS.md "N+1 SAF").
     */
    private inline fun queryChildren(
        documentId: String,
        onEntry: (id: String, name: String, mime: String, modified: Long) -> Unit,
    ) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, documentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val modifiedIndex = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (cursor.moveToNext()) {
                    val name = cursor.getString(nameIndex) ?: continue
                    onEntry(cursor.getString(idIndex), name, cursor.getString(mimeIndex), cursor.getLong(modifiedIndex))
                }
            }
        }
    }

    /**
     * Crée un nouveau fichier note vide dans [parentDocumentId] (racine du dépôt si
     * `null`). La première extension configurée ([AppSettings.noteExtensionsList]) est
     * ajoutée si [name] ne porte déjà une des extensions reconnues. Mimetype
     * `application/octet-stream` (pas `text/plain`) :
     * certains `DocumentsProvider` renomment le fichier pour faire correspondre son
     * extension au mimetype donné si celle-ci ne leur est pas déjà familière (`.t2t`
     * n'est pas une extension `text/plain` reconnue) — `octet-stream` n'a pas
     * d'extension canonique, donc le nom fourni est conservé tel quel.
     */
    fun createNoteFile(name: String, parentDocumentId: String? = null): Uri? {
        val fileName = if (isNoteFileName(name)) name else name + defaultNoteExtension()
        // `DocumentsContract.createDocument` sur l'URI de document ARBRE du parent, PAS
        // `DocumentFile.fromSingleUri(...).createFile(...)` : `fromSingleUri` renvoie un
        // `SingleDocumentFile` dont `createFile()` lève `UnsupportedOperationException`
        // (nœud "document unique", pas un répertoire d'arbre) — plantait dès qu'on visait
        // un sous-dossier (round 14, déplacement/création en sous-dossier). L'API bas niveau
        // fonctionne uniformément pour la racine comme pour un sous-dossier.
        val parentDocId = parentDocumentId
            ?: runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
            ?: return null
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
        return runCatching {
            DocumentsContract.createDocument(context.contentResolver, parentUri, "application/octet-stream", fileName)
        }.getOrNull()
    }

    /**
     * Sauvegardes existantes pour [fileName] (voir `BackupManager`, nommage
     * `<base>_<timestamp><ext>`), triées de la plus récente à la plus ancienne — pour la
     * restauration depuis l'éditeur (menu "Plus d'actions"). Réutilise [queryChildren]
     * (une requête par dossier, pas de N+1) plutôt que `DocumentFile.findFile`/`listFiles`.
     */
    fun listBackupsFor(fileName: String): List<NoteFile> {
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return emptyList()
        var backupsDocId: String? = null
        queryChildren(rootId) { id, name, mime, _ ->
            if (mime == DocumentsContract.Document.MIME_TYPE_DIR && name == BACKUPS_DIR_NAME) backupsDocId = id
        }
        val backupsId = backupsDocId ?: return emptyList()
        val dot = fileName.lastIndexOf('.')
        val base = if (dot > 0) fileName.substring(0, dot) else fileName
        val prefix = "${base}_"
        val result = mutableListOf<NoteFile>()
        queryChildren(backupsId) { id, name, mime, modified ->
            if (mime != DocumentsContract.Document.MIME_TYPE_DIR && name.startsWith(prefix)) {
                result.add(NoteFile(DocumentsContract.buildDocumentUriUsingTree(treeUri, id), name, modified))
            }
        }
        return result.sortedByDescending { it.lastModified }
    }

    /**
     * Fichiers de greffon (`.js`, voir `~/src/zettelium/zettelium-plugins/CLAUDE.md`) trouvés
     * dans le sous-dossier `plugins/` du dépôt — même technique que [listBackupsFor] (repérer
     * le sous-dossier dédié par une requête, puis lister son contenu par une seconde requête,
     * pas de `DocumentFile.listFiles()` N+1).
     */
    fun listPluginFiles(): List<NoteFile> {
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return emptyList()
        var pluginsDocId: String? = null
        queryChildren(rootId) { id, name, mime, _ ->
            if (mime == DocumentsContract.Document.MIME_TYPE_DIR && name == PLUGINS_DIR_NAME) pluginsDocId = id
        }
        val pluginsId = pluginsDocId ?: return emptyList()
        val result = mutableListOf<NoteFile>()
        queryChildren(pluginsId) { id, name, mime, modified ->
            if (mime != DocumentsContract.Document.MIME_TYPE_DIR && name.endsWith(".js", ignoreCase = true)) {
                result.add(NoteFile(DocumentsContract.buildDocumentUriUsingTree(treeUri, id), name, modified))
            }
        }
        return result.sortedBy { it.name }
    }

    /**
     * Écrit [source] dans `plugins/[fileName]` (dossier créé au besoin). N'écrase jamais :
     * `false` si le fichier existe déjà (`createDocument` créerait un doublon « (1) »).
     */
    fun installPlugin(fileName: String, source: String): Boolean {
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return false
        var pluginsDocId: String? = null
        queryChildren(rootId) { id, name, mime, _ ->
            if (mime == DocumentsContract.Document.MIME_TYPE_DIR && name == PLUGINS_DIR_NAME) pluginsDocId = id
        }
        return runCatching {
            val pluginsId = pluginsDocId ?: DocumentsContract.getDocumentId(
                DocumentsContract.createDocument(
                    context.contentResolver,
                    DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId),
                    DocumentsContract.Document.MIME_TYPE_DIR,
                    PLUGINS_DIR_NAME,
                )!!,
            )
            var exists = false
            queryChildren(pluginsId) { _, name, _, _ -> if (name.equals(fileName, ignoreCase = true)) exists = true }
            if (exists) return false
            val uri = DocumentsContract.createDocument(
                context.contentResolver,
                DocumentsContract.buildDocumentUriUsingTree(treeUri, pluginsId),
                "application/octet-stream",
                fileName,
            )!!
            writeDocument(context, uri, source)
            true
        }.getOrDefault(false)
    }

    /**
     * Résout un chemin d'image relatif (syntaxe txt2tags `[chemin]`) vers son URI SAF, en
     * partant du dossier de la note ([noteFolderPath], vide à la racine) — gère `.`/`..`.
     * `null` si un segment du chemin n'existe pas (image manquante/déplacée) : la preview
     * retombe alors sur l'espace réservé textuel existant (voir `PreviewScreen`).
     */
    fun resolveRelativeImage(noteFolderPath: String, relativePath: String): Uri? {
        val noteSegments = if (noteFolderPath.isEmpty()) emptyList() else noteFolderPath.split("/")
        val relSegments = com.zettelium.app.parser.Attachments.decode(relativePath).split("/").filter { it.isNotEmpty() }
        val fileName = relSegments.lastOrNull() ?: return null
        val dirSegments = ArrayDeque(noteSegments)
        for (segment in relSegments.dropLast(1)) {
            when (segment) {
                "." -> Unit
                ".." -> if (dirSegments.isNotEmpty()) dirSegments.removeLast()
                else -> dirSegments.addLast(segment)
            }
        }
        var currentDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        for (segment in dirSegments) {
            var nextId: String? = null
            queryChildren(currentDocId) { id, name, mime, _ ->
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR && name == segment) nextId = id
            }
            currentDocId = nextId ?: return null
        }
        var result: Uri? = null
        queryChildren(currentDocId) { id, name, mime, _ ->
            if (mime != DocumentsContract.Document.MIME_TYPE_DIR && name == fileName) {
                result = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
            }
        }
        return result
    }

    /**
     * Copie le contenu de [input] dans un nouveau fichier nommé [displayName] à l'intérieur
     * du dossier [folderPath] du dépôt (vide = racine) — pour le sélecteur d'image de
     * l'éditeur (voir `EditorViewModel.insertImage`). En cas de collision de nom, SAF
     * suffixe automatiquement (`photo(1).jpg`) plutôt que d'écraser ou d'échouer — voir
     * SKILLS.md ; c'est le comportement voulu ici (jamais deux images distinctes écrasées
     * l'une par l'autre). Renvoie le nom RÉEL du fichier créé (peut différer de
     * [displayName] à cause de ce suffixe), ou `null` si le dossier est introuvable ou
     * l'écriture échoue. Même API bas niveau que [createNoteFile] (`DocumentsContract`
     * directement sur l'URI de document ARBRE du parent), pas `DocumentFile.createFile`.
     */
    fun copyFileInto(folderPath: String, displayName: String, mimeType: String, input: java.io.InputStream): String? {
        val currentDocId = folderDocumentId(folderPath) ?: return null
        val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, currentDocId)
        val newUri = runCatching {
            DocumentsContract.createDocument(context.contentResolver, parentUri, mimeType, displayName)
        }.getOrNull() ?: return null
        val written = runCatching {
            context.contentResolver.openOutputStream(newUri)?.use { output -> input.copyTo(output) } != null
        }.getOrDefault(false)
        if (!written) {
            runCatching { DocumentFile.fromSingleUri(context, newUri)?.delete() }
            return null
        }
        return DocumentFile.fromSingleUri(context, newUri)?.name
    }

    /** Document du dossier [folderPath] (relatif à la racine, `""` = racine), `null` si introuvable. */
    fun folderDocumentId(folderPath: String): String? {
        var currentDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        for (segment in folderPath.split("/").filter { it.isNotEmpty() }) {
            var nextId: String? = null
            queryChildren(currentDocId) { id, name, mime, _ ->
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR && name == segment) nextId = id
            }
            currentDocId = nextId ?: return null
        }
        return currentDocId
    }

    /** Document ID du dossier [name] à la racine, créé au besoin ; `null` en cas d'échec. */
    fun ensureRootFolder(name: String): String? {
        folderDocumentId(name)?.let { return it }
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull() ?: return null
        val rootUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, rootId)
        return runCatching {
            DocumentsContract.createDocument(context.contentResolver, rootUri, DocumentsContract.Document.MIME_TYPE_DIR, name)
        }.getOrNull()?.let(DocumentsContract::getDocumentId)
    }

    /** Fichiers d'un dossier du dépôt : nom exact -> URI. Vide si le dossier n'existe pas. */
    fun folderFiles(folderPath: String): Map<String, Uri> {
        val documentId = folderDocumentId(folderPath) ?: return emptyMap()
        val files = mutableMapOf<String, Uri>()
        queryChildren(documentId) { id, name, mime, _ ->
            if (mime != DocumentsContract.Document.MIME_TYPE_DIR) files[name] = DocumentsContract.buildDocumentUriUsingTree(treeUri, id)
        }
        return files
    }

    /** Noms (en minuscules) de tout ce que contient un dossier, en une seule requête. */
    fun childNames(documentId: String): Set<String> {
        val names = mutableSetOf<String>()
        queryChildren(documentId) { _, name, _, _ -> names.add(name.lowercase()) }
        return names
    }

    /** Supprime un fichier note (clic long dans `BrowserScreen`) — `false` si le document n'existe plus ou si la suppression échoue. */
    fun deleteNoteFile(documentUri: Uri): Boolean =
        DocumentFile.fromSingleUri(context, documentUri)?.delete() ?: false

    /**
     * Renomme un fichier note (clic long dans `BrowserScreen` / menu de l'éditeur).
     * L'extension de note est conservée si [newName] n'en porte pas déjà une reconnue
     * ([AppSettings.noteExtensionsList]) — même logique que [createNoteFile], pour ne pas
     * transformer `ma-note.t2t` en `ma-note-renommée` sans extension. Renvoie la NOUVELLE
     * URI du document (elle change avec le nom sous SAF) ou `null` en cas d'échec.
     */
    fun renameNoteFile(documentUri: Uri, newName: String): Uri? {
        val fileName = if (isNoteFileName(newName)) newName else newName + defaultNoteExtension()
        return runCatching {
            DocumentsContract.renameDocument(context.contentResolver, documentUri, fileName)
        }.getOrNull()
    }

    /**
     * Extensions actuellement reconnues comme notes (`AppSettings.noteExtensions`,
     * configurable — retour utilisateur : la liste `.txt`/`.t2t`/`.md` était codée en dur,
     * sans champ pour l'étendre). Lu à chaque appel (pas mis en cache dans le constructeur)
     * pour refléter un changement de réglage fait pendant que ce `SafRepositoryAccess` est
     * en vie, cohérent avec le reste des réglages lus depuis `AppSettings`. Si
     * `AppSettings.noteExtensionsFilterDisabled` est actif, TOUT fichier compte comme une
     * note (le filtre par extension est court-circuité entièrement) — `backups/` reste
     * exclu séparément (voir `listChildren`/`walk`, un dossier, pas une extension).
     */
    private fun isNoteFileName(name: String): Boolean {
        // Une image n'est jamais une note, même avec « tous les fichiers » : la lire comme texte plantait.
        if (Attachments.isImageName(name)) return false
        if (name == RepoSettingsFile.NAME) return false
        val settings = AppSettings.getInstance(context)
        if (settings.noteExtensionsFilterDisabled.value) return true
        return settings.noteExtensionsList().any { name.endsWith(it, ignoreCase = true) }
    }

    /** Extension par défaut ajoutée à un nom sans extension reconnue (création/renommage) — la première configurée. */
    private fun defaultNoteExtension(): String =
        AppSettings.getInstance(context).noteExtensionsList().first()

    companion object {
        /** Nom du sous-dossier de sauvegardes (voir `BackupManager`) — exclu de la navigation/l'indexation. */
        const val BACKUPS_DIR_NAME = "backups"

        /**
         * Nom du sous-dossier de greffons (voir `plugin/PluginHost.kt`, `listPluginFiles`).
         * Contrairement à [BACKUPS_DIR_NAME], PAS exclu de la navigation/l'indexation
         * (demande explicite : dossier "neutre", éditable comme n'importe quel autre —
         * les fichiers `.js` y apparaissent comme notes normales si leur extension est
         * reconnue, voir `AppSettings.noteExtensionsList`).
         */
        const val PLUGINS_DIR_NAME = "plugins"

        /** Prend un `treeUri` fraîchement choisi via `ACTION_OPEN_DOCUMENT_TREE` et persiste la permission. */
        fun persistPermission(context: Context, treeUri: Uri) {
            val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or
                android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        }

        /** Date de dernière modification (epoch ms) d'un document SAF, ou 0 si le provider ne l'expose pas. */
        fun lastModified(context: Context, documentUri: Uri): Long =
            DocumentFile.fromSingleUri(context, documentUri)?.lastModified() ?: 0L

        /** Lit le contenu texte d'un document SAF (UTF-8). */
        fun readDocument(context: Context, documentUri: Uri): String =
            context.contentResolver.openInputStream(documentUri)?.use { input ->
                input.bufferedReader(Charsets.UTF_8).readText()
            } ?: throw java.io.IOException("Impossible d'ouvrir $documentUri en lecture")

        /**
         * Écrit (remplace) le contenu texte d'un document SAF (UTF-8). Le mode "wt"
         * (write + truncate) est nécessaire : sans le "t", certains DocumentsProvider
         * n'effacent pas le contenu existant au-delà de la nouvelle longueur écrite.
         */
        fun writeDocument(context: Context, documentUri: Uri, content: String) {
            context.contentResolver.openOutputStream(documentUri, "wt")?.use { output ->
                output.write(content.toByteArray(Charsets.UTF_8))
            } ?: throw java.io.IOException("Impossible d'ouvrir $documentUri en écriture")
        }

        /**
         * Écrit [content] sur [documentUri] (note EXISTANTE qu'on écrase) en réduisant la
         * fenêtre de perte de données du mode `"wt"` de [writeDocument] (round 42, CLAUDE.md) :
         * [content] est d'abord écrit intégralement dans un fichier de secours NEUF
         * (`backups/.staging-<fileName>`, jamais tronqué puisqu'il n'existe pas encore) avant
         * de toucher au document existant. Préserver l'URI d'origine (backlinks/favoris/
         * curseur en dépendent) interdit un vrai remplacement atomique façon `rename(2)` — SAF
         * n'expose aucune opération qui fusionne deux documents en un seul ID — donc
         * l'écriture PRINCIPALE reste elle-même non-atomique ; mais si elle échoue ou est
         * interrompue, le fichier de secours reste sur le disque comme copie récupérable
         * (supprimé seulement après le succès de l'écriture principale) — [content] est déjà
         * les octets RÉELLEMENT écrits par l'appelant (chiffrés si la note l'est, voir
         * `EditorViewModel.toDiskContent`), jamais du texte en clair supplémentaire.
         * [repositoryTreeUri] `null` (dépôt introuvable) retombe silencieusement sur
         * [writeDocument] sans filet de sécurité plutôt que d'échouer la sauvegarde.
         */
        fun writeDocumentSafely(
            context: Context,
            repositoryTreeUri: Uri?,
            documentUri: Uri,
            fileName: String,
            content: String,
        ): Boolean {
            val staging = repositoryTreeUri?.let { runCatching { createStagingFile(context, it, fileName) }.getOrNull() }
                ?: return runCatching { writeDocument(context, documentUri, content) }.isSuccess
            if (runCatching { writeDocument(context, staging, content) }.isFailure) {
                deleteDocument(context, staging)
                return runCatching { writeDocument(context, documentUri, content) }.isSuccess
            }
            val mainWritten = runCatching { writeDocument(context, documentUri, content) }.isSuccess
            if (mainWritten) deleteDocument(context, staging)
            return mainWritten
        }

        private fun createStagingFile(context: Context, repositoryTreeUri: Uri, fileName: String): Uri? {
            val backupsDir = findOrCreateBackupsDir(context, repositoryTreeUri) ?: return null
            val stagingName = ".staging-$fileName"
            // Trace d'un crash précédent pendant l'écriture principale (voir kdoc ci-dessus) :
            // repartir d'un fichier de secours neuf plutôt que d'écraser l'ancien in-place.
            findChild(context, backupsDir, stagingName)?.let { deleteDocument(context, it.first) }
            return DocumentsContract.createDocument(context.contentResolver, backupsDir, "application/octet-stream", stagingName)
        }

        private fun deleteDocument(context: Context, uri: Uri) {
            runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
        }

        fun rootDocumentUri(treeUri: Uri): Uri =
            DocumentsContract.buildDocumentUriUsingTree(treeUri, DocumentsContract.getTreeDocumentId(treeUri))

        fun findOrCreateBackupsDir(context: Context, treeUri: Uri): Uri? {
            val root = rootDocumentUri(treeUri)
            val found = findChild(context, root, BACKUPS_DIR_NAME)
            if (found != null && found.second) return found.first
            return DocumentsContract.createDocument(
                context.contentResolver, root, DocumentsContract.Document.MIME_TYPE_DIR, BACKUPS_DIR_NAME,
            )
        }

        /**
         * Enfant [name] du dossier [parent] (URI, est-un-dossier) en une seule requête :
         * `DocumentFile.findFile` en relance une par enfant. `null` = absent ; une requête en
         * échec lève une exception, pour ne jamais créer de doublon « (1) ».
         */
        fun findChild(context: Context, parent: Uri, name: String): Pair<Uri, Boolean>? {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(parent, DocumentsContract.getDocumentId(parent))
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
            )
            val cursor = checkNotNull(context.contentResolver.query(childrenUri, projection, null, null, null))
            cursor.use {
                while (cursor.moveToNext()) {
                    if (cursor.getString(1) != name) continue
                    return DocumentsContract.buildDocumentUriUsingTree(parent, cursor.getString(0)) to
                        (cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR)
                }
            }
            return null
        }
    }
}

/** Sous-dossier d'un dépôt (nom, ID de document SAF) — voir `SafRepositoryAccess.listChildren`. */
data class FolderEntry(val documentId: String, val name: String)

/** Contenu d'UN niveau de dossier (pas récursif) — voir `SafRepositoryAccess.listChildren`. */
data class FolderContents(val folders: List<FolderEntry>, val files: List<NoteFile>, val images: List<NoteFile> = emptyList())

/**
 * Fichier note listé dans un dépôt (nom, URI, date de modification, chemin de dossier
 * relatif) — porté par une requête SAF unique par dossier (voir
 * `SafRepositoryAccess.listChildren`/`listAllNoteFilesRecursive`), pas un `DocumentFile`
 * dont chaque propriété redéclanche une requête. [folderPath] est vide pour un fichier à
 * la racine du dépôt, non utilisé par `listChildren` (un seul niveau, le dossier courant
 * est déjà connu du contexte d'appel).
 */
data class NoteFile(val uri: Uri, val name: String, val lastModified: Long, val folderPath: String = "", val sizeBytes: Long = 0)
