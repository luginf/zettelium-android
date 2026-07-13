package com.zettelium.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Un dépôt Zettelkasten : un dossier physique accédé via SAF (Storage Access
 * Framework). [treeUri] est l'URI d'arbre de document persistée après
 * `takePersistableUriPermission` ; elle seule permet de retrouver le dossier
 * réel — cette table ne contient aucune donnée de note, uniquement la
 * référence au dépôt.
 */
@Entity(tableName = "repositories")
data class Repository(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val treeUri: String,
    val displayName: String,
    val order: Int = 0,
    /** Couleur d'identification du dépôt (hex `#RRGGBB`), nulle si non définie — préférence UI, pas une donnée métier. */
    val colorTag: String? = null,
    /**
     * Si `true`, les liens `[[cible|zkId]]` réparés/insérés pour ce dépôt gardent
     * l'extension de fichier (`.txt`/`.t2t`/`.md`) dans `cible`. Certains outils
     * Zettelkasten tiers (QOwnNotes, Zettelnotes) résolvent leurs liens wiki sans
     * extension — `false` par défaut pour rester compatible avec eux. Par dépôt
     * (pas global) : un même utilisateur peut avoir un dépôt partagé avec un de
     * ces outils et un autre dépôt propre à Zettelium.
     */
    val includeExtensionInLinks: Boolean = false,
)
