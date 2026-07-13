package com.zettelium.app.ui

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zettelium.app.R
import com.zettelium.app.data.storage.NoteFile
import java.text.DateFormat

/**
 * Sauvegardes disponibles pour la note ouverte (`BackupManager`/
 * `SafRepositoryAccess.listBackupsFor`), triées de la plus récente à la plus ancienne —
 * tap pour charger son contenu dans l'éditeur (voir `EditorViewModel.restoreBackup`).
 * Chargement, pas écriture directe : l'utilisateur garde la main via "Enregistrer".
 *
 * `LazyColumn`, pas un `Column` + `forEach` : même correction que `TocPanel`/
 * `BacklinksPanel` (round 8) — un `Column` simple ne défile pas dans `ModalBottomSheet`.
 */
@Composable
fun BackupRestoreSheet(
    backups: List<NoteFile>,
    onSelect: (Uri) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dateFormatter = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.editor_restore_backup_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        if (backups.isEmpty()) {
            Text(
                stringResource(R.string.editor_restore_backup_empty),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        } else {
            LazyColumn {
                items(backups, key = { it.uri }) { backup ->
                    ListItem(
                        headlineContent = { Text(dateFormatter.format(java.util.Date(backup.lastModified))) },
                        supportingContent = { Text(backup.name) },
                        modifier = Modifier.clickable { onSelect(backup.uri) },
                    )
                }
            }
        }
    }
}
