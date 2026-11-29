package com.zettelium.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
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

/** Choix d'un tag existant (filtrable) ou saisie d'un nouveau. */
@Composable
fun TagPickerDialog(tags: List<Pair<String, Int>>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val needle = foldForSearch(query.trim().trimStart('#'))
    val matches = tags.filter { needle in foldForSearch(it.first) }
    val newTag = EditorFormatting.cleanTagName(query)?.takeIf { name -> tags.none { it.first == name } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.editor_insert_tag)) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(R.string.tag_picker_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.fillMaxWidth().height(260.dp).padding(top = 8.dp)) {
                    if (newTag != null) {
                        item { TagRow(stringResource(R.string.tag_picker_add, newTag)) { onPick(newTag) } }
                    } else if (tags.isEmpty()) {
                        item { Text(stringResource(R.string.tag_picker_empty)) }
                    }
                    items(matches, key = { it.first }) { (tag, count) -> TagRow("#$tag ($count)") { onPick(tag) } }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
private fun TagRow(label: String, onClick: () -> Unit) {
    Text(label, Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp))
}
