package com.zettelium.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Backlink Zettelkasten — une occurrence de `[[cible|zkId]]` trouvée dans une
 * note. Projection reconstructible (voir CLAUDE.md), alimentée par
 * [com.zettelium.app.data.storage.Indexer] en même temps que `notes`/`notes_fts`,
 * pas une table indépendante à maintenir à la main.
 *
 * Clé par `fromDocumentUri` (pas `fromNoteId`) : `notes.id` est régénéré à
 * chaque réindexation (delete + insert, PK auto), donc un FK stable sur l'ID
 * ne survivrait pas à un simple save — cohérent avec le pattern déjà utilisé
 * par `NoteDao.deleteFtsByUri`/`deleteNoteByUri`.
 */
@Entity(
    tableName = "links",
    indices = [
        Index("repositoryId"),
        Index(value = ["repositoryId", "fromDocumentUri"]),
        Index(value = ["repositoryId", "toZkId"]),
    ],
)
data class Link(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val repositoryId: Long,
    val fromDocumentUri: String,
    val toZkId: String,
    val rawTarget: String,
)
