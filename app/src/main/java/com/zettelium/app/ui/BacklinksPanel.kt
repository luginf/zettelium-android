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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zettelium.app.R
import com.zettelium.app.data.Note

/**
 * Liste des notes qui référencent, via `[[cible|zkId]]`, l'ID Zettelkasten de
 * la note actuellement ouverte (PLAN.md section 5, "panneau de backlinks").
 * Affiché dans une feuille modale depuis `EditorScreen`, pas intégré en
 * permanence dans la mise en page de l'éditeur (garde le plein écran pour
 * l'édition, cohérent avec le mode aperçu qui remplace déjà tout l'écran).
 *
 * `LazyColumn`, pas un `Column` + `forEach` : au-delà d'un certain nombre
 * d'entrées, un `Column` simple ne défile pas dans `ModalBottomSheet` (les
 * dernières entrées devenaient inatteignables) — même correction que
 * `TocPanel.kt`.
 */
@Composable
fun BacklinksPanel(
    backlinks: List<Note>,
    onOpenNote: (Uri, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.backlinks_title, backlinks.size),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        if (backlinks.isEmpty()) {
            Text(
                stringResource(R.string.backlinks_empty),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        } else {
            LazyColumn {
                items(backlinks, key = { it.id }) { note ->
                    ListItem(
                        headlineContent = { Text(note.fileName) },
                        supportingContent = { if (note.title != note.fileName) Text(note.title) },
                        modifier = Modifier.clickable { onOpenNote(Uri.parse(note.documentUri), note.fileName) },
                    )
                }
            }
        }
    }
}
