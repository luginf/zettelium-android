package com.zettelium.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

@Dao
interface NoteDao {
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

    @Query(
        """
        SELECT notes.* FROM notes
        JOIN notes_fts ON notes.id = notes_fts.rowid
        WHERE notes.repositoryId = :repositoryId AND notes_fts.fileName MATCH :matchQuery
        ORDER BY notes.fileName
        """,
    )
    suspend fun searchByName(repositoryId: Long, matchQuery: String): List<Note>

    @Query(
        """
        SELECT notes.* FROM notes
        JOIN notes_fts ON notes.id = notes_fts.rowid
        WHERE notes.repositoryId = :repositoryId AND notes_fts.body MATCH :matchQuery
        ORDER BY notes.fileName
        """,
    )
    suspend fun searchByContent(repositoryId: Long, matchQuery: String): List<Note>

    @Query(
        """
        SELECT notes.* FROM notes
        JOIN notes_fts ON notes.id = notes_fts.rowid
        WHERE notes.repositoryId = :repositoryId AND notes_fts.tags MATCH :matchQuery
        ORDER BY notes.fileName
        """,
    )
    suspend fun searchByTag(repositoryId: Long, matchQuery: String): List<Note>

    // Variantes "tous les dépôts" (pas de filtre `repositoryId`) — recherche multi-dépôts
    // dans `SearchScreen`. `Note.repositoryId` reste sur chaque résultat pour ouvrir la
    // note dans le bon dépôt et afficher son nom en contexte.

    @Query(
        """
        SELECT notes.* FROM notes
        JOIN notes_fts ON notes.id = notes_fts.rowid
        WHERE notes_fts.fileName MATCH :matchQuery
        ORDER BY notes.fileName
        """,
    )
    suspend fun searchByNameAllRepositories(matchQuery: String): List<Note>

    @Query(
        """
        SELECT notes.* FROM notes
        JOIN notes_fts ON notes.id = notes_fts.rowid
        WHERE notes_fts.body MATCH :matchQuery
        ORDER BY notes.fileName
        """,
    )
    suspend fun searchByContentAllRepositories(matchQuery: String): List<Note>

    @Query(
        """
        SELECT notes.* FROM notes
        JOIN notes_fts ON notes.id = notes_fts.rowid
        WHERE notes_fts.tags MATCH :matchQuery
        ORDER BY notes.fileName
        """,
    )
    suspend fun searchByTagAllRepositories(matchQuery: String): List<Note>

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
}
