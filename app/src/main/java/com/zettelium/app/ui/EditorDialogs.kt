package com.zettelium.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zettelium.app.R
import com.zettelium.app.data.Note

/**
 * Sélecteur de note pour insérer un lien `[[fileName|zkId]]` — filtre par nom OU par ID
 * Zettelkasten au fil de la frappe (l'ID est affiché sous chaque nom ; le filtre par ID
 * sert notamment quand on colle un ID copié depuis une autre fiche).
 */
@Composable
internal fun ZkLinkPickerDialog(
    notes: List<Note>,
    onPick: (Note) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(notes, query) {
        if (query.isBlank()) notes else notes.filter {
            it.fileName.contains(query, ignoreCase = true) ||
                it.zkId?.contains(query, ignoreCase = true) == true
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {},
        title = { Text(stringResource(R.string.editor_insert_link_title)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.editor_filter_by_name)) },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (filtered.isEmpty()) {
                    Text(
                        stringResource(R.string.editor_no_zk_notes),
                        modifier = Modifier.padding(top = 12.dp),
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp).padding(top = 8.dp)) {
                        items(filtered, key = { it.id }) { note ->
                            ListItem(
                                headlineContent = { Text(note.fileName) },
                                supportingContent = { Text(note.zkId ?: "") },
                                modifier = Modifier.clickable { onPick(note) },
                            )
                        }
                    }
                }
            }
        },
    )
}

/**
 * Renommage de la note ouverte (menu "Plus d'actions" de l'éditeur) — champ pré-rempli
 * avec le nom courant, confirmation désactivée tant que le nom est vide ou inchangé.
 */
@Composable
internal fun RenameNoteDialog(
    currentName: String,
    onRename: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by remember { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.browser_rename_note_title)) },
        text = {
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                singleLine = true,
                label = { Text(stringResource(R.string.browser_new_note_label)) },
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(
                enabled = newName.isNotBlank() && newName.trim() != currentName,
                onClick = { onRename(newName) },
            ) {
                Text(stringResource(R.string.browser_rename_note_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

/**
 * Confirmation de sortie avec modifications non enregistrées ("Enregistrer les
 * modifications ?") — Enregistrer / Ignorer / Annuler, voir `handleBack` dans
 * `EditorScreen`.
 */
@Composable
internal fun ExitConfirmationDialog(
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.editor_exit_confirm_title)) },
        text = { Text(stringResource(R.string.editor_exit_confirm_text)) },
        confirmButton = {
            TextButton(onClick = onSave) {
                Text(stringResource(R.string.editor_save_action))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDiscard) {
                    Text(stringResource(R.string.editor_discard_action))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        },
    )
}

/**
 * "Fichier modifié en dehors de Zettelium" (voir [ExternalConflict]) —
 * Écraser avec mes modifications / Recharger / Annuler.
 */
@Composable
internal fun ExternalConflictDialog(
    onOverwrite: () -> Unit,
    onReload: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.editor_conflict_title)) },
        text = { Text(stringResource(R.string.editor_conflict_text)) },
        confirmButton = {
            TextButton(onClick = onOverwrite) {
                Text(stringResource(R.string.editor_conflict_overwrite))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onReload) {
                    Text(stringResource(R.string.editor_conflict_reload))
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        },
    )
}
