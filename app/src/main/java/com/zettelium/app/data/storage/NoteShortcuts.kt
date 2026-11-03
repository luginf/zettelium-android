package com.zettelium.app.data.storage

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.zettelium.app.MainActivity
import com.zettelium.app.R
import com.zettelium.app.data.AppDatabase

private const val EXTRA_REPOSITORY_ID = "com.zettelium.app.shortcut.repositoryId"
private const val EXTRA_DOCUMENT_URI = "com.zettelium.app.shortcut.documentUri"
private const val EXTRA_DOCUMENT_NAME = "com.zettelium.app.shortcut.documentName"

/** Action du raccourci statique "Nouvelle note" (voir `res/xml/shortcuts.xml`) — interprétée
 *  par [resolveDeepLink]. */
const val SHORTCUT_ACTION_NEW_NOTE = "com.zettelium.app.shortcut.NEW_NOTE"

/** Cible d'un raccourci d'application tout juste lancé (voir [resolveDeepLink]) — consommée
 *  une seule fois par `AppNavigation`. */
sealed interface PendingDeepLink {
    data class OpenNote(val repositoryId: Long, val documentUri: Uri, val documentName: String) : PendingDeepLink
    data object NewNote : PendingDeepLink
}

/**
 * Raccourcis d'application (appui long sur l'icône Zettelium, retour utilisateur explicite —
 * synergie avec les favoris qui viennent d'être ajoutés) : raccourcis DYNAMIQUES pour les
 * notes favorites (voir `NoteFavoritesStore`), reconstruits intégralement à chaque
 * changement de favori plutôt que patchés (un renommage change à la fois l'id et le
 * libellé — reconstruire est plus simple/robuste qu'un diff incrémental, et
 * `setDynamicShortcuts` remplace l'ensemble en une fois, pas d'orphelin à nettoyer à la
 * main). Le raccourci STATIQUE "Nouvelle note" est déclaré une fois pour toutes dans
 * `res/xml/shortcuts.xml`, pas géré ici.
 *
 * Best-effort : toute erreur (launcher qui refuse, quota dépassé...) est avalée, jamais
 * remontée à l'utilisateur — un raccourci manquant n'est jamais aussi grave qu'une action
 * bloquée.
 */
object NoteShortcuts {
    // La plupart des launchers Android limitent bien au-delà de 4 (`ShortcutManager
    // .getMaxShortcutCountPerActivity()`, souvent 4-5) — 4 reste lisible dans un menu
    // d'appui long sans avoir à interroger cette limite dynamiquement.
    private const val MAX_SHORTCUTS = 4

    fun openNoteIntent(context: Context, repositoryId: Long, documentUri: Uri, documentName: String): Intent =
        Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            putExtra(EXTRA_REPOSITORY_ID, repositoryId)
            putExtra(EXTRA_DOCUMENT_URI, documentUri.toString())
            putExtra(EXTRA_DOCUMENT_NAME, documentName)
        }

    /** `null` si [intent] ne porte aucune cible de raccourci reconnue (lancement normal de
     *  l'appli depuis l'icône du launcher) — voir [PendingDeepLink]. Appelé par
     *  `MainActivity` (`onCreate`/`onNewIntent`, ce dernier pour `launchMode="singleTask"` —
     *  l'appli déjà ouverte reste sur la même Activity au lieu d'en empiler une seconde). */
    fun resolveDeepLink(intent: Intent?): PendingDeepLink? {
        intent ?: return null
        val repositoryId = intent.getLongExtra(EXTRA_REPOSITORY_ID, -1L).takeIf { it != -1L }
        val documentUri = intent.getStringExtra(EXTRA_DOCUMENT_URI)?.let(Uri::parse)
        val documentName = intent.getStringExtra(EXTRA_DOCUMENT_NAME)
        if (repositoryId != null && documentUri != null && documentName != null) {
            return PendingDeepLink.OpenNote(repositoryId, documentUri, documentName)
        }
        if (intent.action == SHORTCUT_ACTION_NEW_NOTE) return PendingDeepLink.NewNote
        return null
    }

    /** Reconstruit les raccourcis dynamiques à partir des favoris actuels — appelé après
     *  chaque mutation de [NoteFavoritesStore] (bascule/renommage/déplacement/suppression/
     *  restauration). Les favoris les plus récemment modifiés d'abord (l'ordre d'un
     *  `Set<String>` issu de `SharedPreferences` n'est pas garanti stable). */
    suspend fun refreshFavoriteShortcuts(context: Context) {
        runCatching {
            val favoriteUris = NoteFavoritesStore.getInstance(context).snapshot()
            if (favoriteUris.isEmpty()) {
                ShortcutManagerCompat.removeAllDynamicShortcuts(context)
                return
            }
            val notes = AppDatabase.getInstance(context).noteDao().getByUris(favoriteUris.toList())
                .sortedByDescending { it.lastModified }
                .take(MAX_SHORTCUTS)
            val icon = IconCompat.createWithResource(context, R.drawable.ic_shortcut_favorite)
            val shortcuts = notes.map { note ->
                ShortcutInfoCompat.Builder(context, note.documentUri)
                    .setShortLabel(note.fileName)
                    .setIcon(icon)
                    .setIntent(openNoteIntent(context, note.repositoryId, Uri.parse(note.documentUri), note.fileName))
                    .build()
            }
            ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
        }
    }
}
