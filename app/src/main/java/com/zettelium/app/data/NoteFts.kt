package com.zettelium.app.data

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.PrimaryKey

/**
 * Table virtuelle FTS4 pour la recherche par nom/contenu/tag. `rowid` doit
 * être égal à l'`id` de la [Note] correspondante (jointure manuelle, pas de
 * `contentEntity` Room — voir [com.zettelium.app.data.storage.Indexer] :
 * ça permet une réindexation delete+insert simple et garde le modèle
 * "projection reconstructible" explicite plutôt que de dépendre de la
 * synchronisation automatique de Room, peu fiable avec un contenu externe).
 */
@Fts4
@Entity(tableName = "notes_fts")
data class NoteFts(
    @PrimaryKey
    val rowid: Long,
    val fileName: String,
    val title: String,
    val body: String,
    /** Noms de tags séparés par des espaces, sans le `#` (voir TagExtractor). */
    val tags: String,
)
