package com.zettelium.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zettelium.app.R

/** Choix d'ouverture d'un lien : onglet courant ou nouvel onglet. */
@Composable
internal fun LinkOpenChoiceDialog(onCurrent: () -> Unit, onNewTab: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.editor_link_open_title)) },
        text = {
            Column {
                TextButton(onClick = onCurrent) { Text(stringResource(R.string.editor_link_open_current)) }
                TextButton(onClick = onNewTab) { Text(stringResource(R.string.editor_link_open_new_tab)) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/** Nom, taille et dernière modification de la note (menu Maintenance). */
@Composable
internal fun NoteInfoDialog(documentName: String, size: Long, mtime: Long, onDismiss: () -> Unit) {
    val sizeText = if (size < 1024) "$size o" else String.format("%.1f Ko (%d o)", size / 1024.0, size)
    val dateText = if (mtime > 0) java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.MEDIUM).format(java.util.Date(mtime)) else "?"
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.editor_note_info)) },
        text = {
            Column {
                Text(documentName, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(8.dp))
                Text(String.format(stringResource(R.string.editor_info_size), sizeText))
                Text(String.format(stringResource(R.string.editor_info_modified), dateText))
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.colorpicker_ok)) } },
    )
}

/** Confirmation de suppression de la note ouverte. */
@Composable
internal fun DeleteNoteDialog(documentName: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.browser_delete_note_title)) },
        text = { Text(String.format(stringResource(R.string.browser_delete_note_text), documentName)) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(stringResource(R.string.browser_delete_note_confirm)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}
