package com.zettelium.app.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Note indexée — une projection, pas la source de vérité (le fichier texte
 * l'est, voir CLAUDE.md). Reconstructible intégralement par réindexation
 * d'un dépôt : [com.zettelium.app.data.storage.Indexer].
 */
@Entity(
    tableName = "notes",
    indices = [
        Index("repositoryId"),
        Index(value = ["repositoryId", "documentUri"], unique = true),
    ],
)
data class Note(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val repositoryId: Long,
    val documentUri: String,
    val fileName: String,
    /** Chemin du sous-dossier relatif à la racine du dépôt (vide à la racine) — round 11bis, "gérer les sous-dossiers". */
    val folderPath: String = "",
    /** Première ligne / premier titre trouvé dans le document. */
    val title: String,
    /** ID Zettelkasten détecté (nom de fichier ou corps), voir `ZettelkastenLinks.extractId`. */
    val zkId: String?,
    val lastModified: Long,
    val lastIndexed: Long,
)
