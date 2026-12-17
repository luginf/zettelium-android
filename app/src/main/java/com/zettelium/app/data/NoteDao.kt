package com.zettelium.app.data

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.Query

/** [Note] + le corps FTS associé — recherche par contenu insensible aux accents, repliée en
 *  Kotlin (voir `SearchScreen.foldForSearch` : `LOWER()` de SQLite ne replie que la casse
 *  ASCII, pas les accents). */
data class NoteWithBody(@Embedded val note: Note, val body: String)

/** [Note] + les tags FTS associés — même raisonnement que [NoteWithBody] pour la recherche
 *  par tag insensible aux accents. */
data class NoteWithTags(@Embedded val note: Note, val tags: String)

/** Nombre de notes indexées dans un dossier précis (hors sous-dossiers), voir [FolderCounts]. */
data class FolderCountRow(val repositoryId: Long, val folderPath: String, val n: Int)

@Dao
interface NoteDao {
    /** Notes par dossier et par dépôt, sans lire le contenu - alimente les compteurs de l'accueil et du navigateur. */
    @Query("SELECT repositoryId, folderPath, COUNT(*) AS n FROM notes GROUP BY repositoryId, folderPath")
    fun observeFolderCounts(): kotlinx.coroutines.flow.Flow<List<FolderCountRow>>

    @Insert
    suspend fun insertNote(note: Note): Long

    @Insert
    suspend fun insertFts(fts: NoteFts)

    // Les tables FTS4 ne suivent pas les suppressions de `notes` (pas de FK/cascade
    // sur une table virtuelle) — toujours effacer `notes_fts` AVANT `notes`, la
    // sous-requête a besoin des lignes `notes` pour retrouver les `rowid` à effacer.
    @Query("DELETE FROM notes_fts WHERE rowid IN (SELECT id FROM notes WHERE repositoryId = :repositoryId)")
    suspend fun deleteFtsForRepository(repositoryId: Long)

    @Query("DELETE FROM notes WHERE repositoryId = :repositoryId")
    suspend fun deleteNotesForRepository(repositoryId: Long)

    @Query(
        "DELETE FROM notes_fts WHERE rowid IN " +
            "(SELECT id FROM notes WHERE repositoryId = :repositoryId AND documentUri = :documentUri)",
    )
    suspend fun deleteFtsByUri(repositoryId: Long, documentUri: String)

    @Query("DELETE FROM notes WHERE repositoryId = :repositoryId AND documentUri = :documentUri")
    suspend fun deleteNoteByUri(repositoryId: Long, documentUri: String)

    /** Toutes les notes d'un dépôt — utilisé par `LinkRepair.repairAllLinks` (pas de scoping FTS ici). */
    @Query("SELECT * FROM notes WHERE repositoryId = :repositoryId")
    suspend fun getAllForRepository(repositoryId: Long): List<Note>

    /** Note existante par URI — `Indexer.indexNote` s'en sert pour préserver `folderPath` (une sauvegarde ne déplace jamais le fichier). */
    @Query("SELECT * FROM notes WHERE repositoryId = :repositoryId AND documentUri = :documentUri LIMIT 1")
    suspend fun getByUri(repositoryId: Long, documentUri: String): Note?

    /** Résout un lien Zettelkasten `[[cible|zkId]]` cliqué dans la preview vers sa note. */
    @Query("SELECT * FROM notes WHERE repositoryId = :repositoryId AND zkId = :zkId LIMIT 1")
    suspend fun findByZkId(repositoryId: Long, zkId: String): Note?

    /** Notes correspondant à un ensemble d'URI, tous dépôts confondus (les favoris —
     *  [com.zettelium.app.data.storage.NoteFavoritesStore] — ne sont pas scopés par dépôt) —
     *  utilisé par `NoteShortcuts` pour résoudre les raccourcis dynamiques. */
    @Query("SELECT * FROM notes WHERE documentUri IN (:documentUris)")
    suspend fun getByUris(documentUris: List<String>): List<Note>

    // Recherche par SOUS-CHAÎNE, sur `LIKE` plutôt que `MATCH` (round 46, correctif d'un bug
    // de fond du round 41) — voir `buildLikePattern` dans `SearchScreen.kt` pour la
    // construction du motif. `LOWER()` de SQLite ne plie que la casse ASCII, pas les
    // caractères accentués : vérifié directement en sqlite3 (`LOWER('ÉCRIRE')` renvoie
    // `'Écrire'`, pas `'écrire'`) — MAIS `notes_fts` n'a jamais eu de tokenizer Unicode
    // (`CREATE VIRTUAL TABLE ... USING FTS4(...)` sans `tokenize=unicode61`, voir
    // `AppDatabase.kt`) : la recherche `MATCH` qu'on remplace ici n'a donc JAMAIS été
    // insensible aux accents non plus (vérifié aussi en sqlite3 : `MATCH 'ecrire'` ne
    // trouvait déjà pas un `body` contenant "écrire") — passer à `LIKE` ne régresse rien sur
    // ce point, contrairement à ce qu'affirmait par erreur un commentaire précédent ici.
    //
    // `_` est un caractère joker pour `LIKE` (n'importe quel caractère) — échappé dans le
    // motif (voir `buildLikePattern`) puisque les jetons peuvent en porter un (tag/nom de
    // fichier en `snake_case`) ; `%` ne peut pas apparaître, déjà filtré en amont.

    @Query(
        """
        SELECT notes.* FROM notes
        JOIN notes_fts ON notes.id = notes_fts.rowid
        WHERE notes.repositoryId = :repositoryId AND LOWER(notes_fts.fileName) LIKE '%' || :likePattern || '%' ESCAPE '\'
        ORDER BY notes.fileName
        """,
    )
    suspend fun searchByName(repositoryId: Long, likePattern: String): List<Note>

    // Renvoie `body` (pas juste `Note`) : `SearchScreen.contentExcerpt` en a besoin pour
    // afficher le contexte réel autour de la correspondance, pas le titre de la note.
    @Query(
        """
        SELECT notes.*, notes_fts.body AS body FROM notes
        JOIN notes_fts ON notes.id = notes_fts.rowid
        WHERE notes.repositoryId = :repositoryId AND LOWER(notes_fts.body) LIKE '%' || :likePattern || '%' ESCAPE '\'
        ORDER BY notes.fileName
        """,
    )
    suspend fun searchByContent(repositoryId: Long, likePattern: String): List<NoteWithBody>

    @Query(
        """
        SELECT notes.* FROM notes
        JOIN notes_fts ON notes.id = notes_fts.rowid
        WHERE notes.repositoryId = :repositoryId AND LOWER(notes_fts.tags) LIKE '%' || :likePattern || '%' ESCAPE '\'
        ORDER BY notes.fileName
        """,
    )
    suspend fun searchByTag(repositoryId: Long, likePattern: String): List<Note>

    // Variantes "tous les dépôts" (pas de filtre `repositoryId`) — recherche multi-dépôts
    // dans `SearchScreen`. `Note.repositoryId` reste sur chaque résultat pour ouvrir la
    // note dans le bon dépôt et afficher son nom en contexte.

    @Query(
        """
        SELECT notes.* FROM notes
        JOIN notes_fts ON notes.id = notes_fts.rowid
        WHERE LOWER(notes_fts.fileName) LIKE '%' || :likePattern || '%' ESCAPE '\'
        ORDER BY notes.fileName
        """,
    )
    suspend fun searchByNameAllRepositories(likePattern: String): List<Note>

    @Query(
        """
        SELECT notes.*, notes_fts.body AS body FROM notes
        JOIN notes_fts ON notes.id = notes_fts.rowid
        WHERE LOWER(notes_fts.body) LIKE '%' || :likePattern || '%' ESCAPE '\'
        ORDER BY notes.fileName
        """,
    )
    suspend fun searchByContentAllRepositories(likePattern: String): List<NoteWithBody>

    @Query(
        """
        SELECT notes.* FROM notes
        JOIN notes_fts ON notes.id = notes_fts.rowid
        WHERE LOWER(notes_fts.tags) LIKE '%' || :likePattern || '%' ESCAPE '\'
        ORDER BY notes.fileName
        """,
    )
    suspend fun searchByTagAllRepositories(likePattern: String): List<Note>

    /** Toutes les chaînes de tags (espace-séparées) d'un dépôt — agrégation en Kotlin, voir `TagBrowserPanel`. */
    @Query(
        """
        SELECT notes_fts.tags FROM notes_fts
        JOIN notes ON notes.id = notes_fts.rowid
        WHERE notes.repositoryId = :repositoryId
        """,
    )
    suspend fun getAllTagStrings(repositoryId: Long): List<String>

    /** Variante "tous les dépôts" de [getAllTagStrings]. */
    @Query("SELECT tags FROM notes_fts")
    suspend fun getAllTagStringsAllRepositories(): List<String>

    // --- Recherche insensible aux accents (repliée en Kotlin, voir SearchScreen.foldForSearch)
    // : SQLite LOWER() ne replie que la casse ASCII, pas les accents (vérifié en sqlite3 —
    // voir le commentaire au-dessus de searchByName). `notes.fileName`/`.title` étant déjà
    // dupliqués hors FTS, la recherche par nom réutilise [getAllForRepository] ci-dessus sans
    // jointure ; contenu/tag ont besoin d'une jointure vers `notes_fts` pour `body`/`tags`.

    /** Variante "tous les dépôts" de [getAllForRepository]. */
    @Query("SELECT * FROM notes")
    suspend fun getAllNotes(): List<Note>

    @Query(
        """
        SELECT notes.*, notes_fts.body AS body FROM notes
        JOIN notes_fts ON notes.id = notes_fts.rowid
        WHERE notes.repositoryId = :repositoryId
        """,
    )
    suspend fun getAllWithBodyForRepository(repositoryId: Long): List<NoteWithBody>

    @Query(
        """
        SELECT notes.*, notes_fts.body AS body FROM notes
        JOIN notes_fts ON notes.id = notes_fts.rowid
        """,
    )
    suspend fun getAllWithBodyAllRepositories(): List<NoteWithBody>

    @Query(
        """
        SELECT notes.*, notes_fts.tags AS tags FROM notes
        JOIN notes_fts ON notes.id = notes_fts.rowid
        WHERE notes.repositoryId = :repositoryId
        """,
    )
    suspend fun getAllWithTagsForRepository(repositoryId: Long): List<NoteWithTags>

    @Query(
        """
        SELECT notes.*, notes_fts.tags AS tags FROM notes
        JOIN notes_fts ON notes.id = notes_fts.rowid
        """,
    )
    suspend fun getAllWithTagsAllRepositories(): List<NoteWithTags>
}
