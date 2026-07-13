package com.zettelium.app.ui

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zettelium.app.R
import com.zettelium.app.data.Repository
import com.zettelium.app.data.storage.FolderEntry
import com.zettelium.app.data.storage.NoteFile
import com.zettelium.app.data.storage.SafRepositoryAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sélecteur de destination pour déplacer une note (demande utilisateur : "déplacer un
 * fichier dans un des sous-dossiers, ou vers un autre dépôt"). Choix du dépôt de
 * destination (si plusieurs) + navigation dans son arborescence de sous-dossiers ; le
 * bouton "Déplacer ici" cible le dossier actuellement affiché. Désactivé quand la cible est
 * l'emplacement actuel de la note (même dépôt + même dossier) — un déplacement sur place
 * n'aurait aucun effet utile (et créerait un doublon suffixé, voir `moveNote`).
 */
@Composable
internal fun MoveNoteDialog(
    file: NoteFile,
    repositories: List<Repository>,
    currentRepositoryId: Long,
    currentFolderDocumentId: String?,
    onMove: (Repository, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    if (repositories.isEmpty()) return
    val context = LocalContext.current
    var selectedRepo by remember {
        mutableStateOf(repositories.firstOrNull { it.id == currentRepositoryId } ?: repositories.first())
    }
    // Chemin de navigation dans le dépôt sélectionné (vide = racine). Réinitialisé quand on
    // change de dépôt de destination.
    var folderPath by remember(selectedRepo.id) { mutableStateOf(emptyList<FolderEntry>()) }
    var repoMenuExpanded by remember { mutableStateOf(false) }

    // `null` = chargement en cours (première valeur), sinon la liste des sous-dossiers du
    // dossier courant. Rechargé à chaque changement de dépôt ou de dossier.
    val folders by produceState<List<FolderEntry>?>(null, selectedRepo.id, folderPath) {
        value = null
        value = withContext(Dispatchers.IO) {
            runCatching {
                SafRepositoryAccess(context, Uri.parse(selectedRepo.treeUri))
                    .listChildren(folderPath.lastOrNull()?.documentId).folders
            }.getOrDefault(emptyList())
        }
    }

    val targetParentDocumentId = folderPath.lastOrNull()?.documentId
    val isCurrentLocation = selectedRepo.id == currentRepositoryId && targetParentDocumentId == currentFolderDocumentId

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.browser_move_note_title)) },
        text = {
            Column {
                Text(
                    String.format(stringResource(R.string.browser_move_note_file), file.name),
                    style = MaterialTheme.typography.bodySmall,
                )

                // Sélecteur de dépôt (seulement s'il y en a plusieurs).
                if (repositories.size > 1) {
                    Box(modifier = Modifier.padding(top = 8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { repoMenuExpanded = true }
                                .padding(vertical = 8.dp),
                        ) {
                            Text(
                                String.format(stringResource(R.string.browser_move_note_repo), selectedRepo.displayName),
                                modifier = Modifier.weight(1f),
                            )
                            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(expanded = repoMenuExpanded, onDismissRequest = { repoMenuExpanded = false }) {
                            repositories.forEach { repo ->
                                DropdownMenuItem(
                                    text = { Text(repo.displayName) },
                                    onClick = {
                                        selectedRepo = repo
                                        repoMenuExpanded = false
                                    },
                                )
                            }
                        }
                    }
                }

                // Fil d'Ariane du dossier courant dans le dépôt sélectionné.
                Text(
                    breadcrumb(selectedRepo.displayName, folderPath),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                )
                HorizontalDivider()

                LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                    // Remonter d'un niveau (sauf à la racine).
                    if (folderPath.isNotEmpty()) {
                        item(key = "up") {
                            ListItem(
                                headlineContent = { Text(stringResource(R.string.browser_move_note_parent)) },
                                leadingContent = { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null) },
                                modifier = Modifier.clickable { folderPath = folderPath.dropLast(1) },
                            )
                        }
                    }
                    when (val current = folders) {
                        null -> item(key = "loading") {
                            Row(modifier = Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            }
                        }
                        else -> {
                            if (current.isEmpty() && folderPath.isEmpty()) {
                                item(key = "empty") {
                                    Text(
                                        stringResource(R.string.browser_move_note_no_subfolder),
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(vertical = 12.dp),
                                    )
                                }
                            }
                            items(current, key = { it.documentId }) { folder ->
                                ListItem(
                                    headlineContent = { Text(folder.name) },
                                    leadingContent = { Icon(Icons.Filled.Folder, contentDescription = null) },
                                    modifier = Modifier.clickable { folderPath = folderPath + folder },
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isCurrentLocation,
                onClick = { onMove(selectedRepo, targetParentDocumentId) },
            ) { Text(stringResource(R.string.browser_move_note_here)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

private fun breadcrumb(repoName: String, path: List<FolderEntry>): String =
    (listOf(repoName) + path.map { it.name }).joinToString(" / ")
