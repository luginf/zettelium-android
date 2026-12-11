package com.zettelium.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

/** Arête brute pour le graphe : note source (URI) et ID visé. */
data class LinkEdgeRow(val fromDocumentUri: String, val toZkId: String)

@Dao
interface LinkDao {
    /** Tous les liens distincts d'un dépôt - alimente `NoteGraph.build` (écran Graphe). */
    @Query("SELECT DISTINCT fromDocumentUri, toZkId FROM links WHERE repositoryId = :repositoryId")
    suspend fun edgesForRepository(repositoryId: Long): List<LinkEdgeRow>

    @Insert
    suspend fun insertLink(link: Link)

    @Query("DELETE FROM links WHERE repositoryId = :repositoryId")
    suspend fun deleteLinksForRepository(repositoryId: Long)

    @Query("DELETE FROM links WHERE repositoryId = :repositoryId AND fromDocumentUri = :fromDocumentUri")
    suspend fun deleteLinksByUri(repositoryId: Long, fromDocumentUri: String)

    /** Notes qui référencent [zkId] via `[[cible|zkId]]`, dans le même dépôt — panneau de backlinks. */
    @Query(
        """
        SELECT DISTINCT notes.* FROM links
        JOIN notes ON notes.repositoryId = links.repositoryId AND notes.documentUri = links.fromDocumentUri
        WHERE links.repositoryId = :repositoryId AND links.toZkId = :zkId
        ORDER BY notes.fileName
        """,
    )
    suspend fun backlinksForZkId(repositoryId: Long, zkId: String): List<Note>
}
