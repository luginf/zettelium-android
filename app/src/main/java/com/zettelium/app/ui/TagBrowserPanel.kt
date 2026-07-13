package com.zettelium.app.ui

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

/**
 * Liste des tags distincts (portée courante de `SearchScreen` : dépôt courant ou tous les
 * dépôts) avec leur nombre d'occurrences, du plus fréquent au moins fréquent — permet de
 * parcourir les tags existants plutôt que de devoir en deviner/taper un de mémoire. Tap
 * pour lancer une recherche par ce tag (voir `SearchViewModel.loadTagCounts`).
 *
 * `LazyColumn`, pas un `Column` + `forEach` : même correction que `TocPanel`/
 * `BacklinksPanel` (round 8) — un `Column` simple ne défile pas dans `ModalBottomSheet`.
 */
@Composable
fun TagBrowserPanel(
    tagCounts: List<Pair<String, Int>>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.search_tags_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        if (tagCounts.isEmpty()) {
            Text(
                stringResource(R.string.search_tags_empty),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        } else {
            LazyColumn {
                items(tagCounts, key = { it.first }) { (tag, count) ->
                    ListItem(
                        headlineContent = { Text("#$tag") },
                        trailingContent = { Text(count.toString()) },
                        modifier = Modifier.clickable { onSelect(tag) },
                    )
                }
            }
        }
    }
}
