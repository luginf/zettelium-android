package com.zettelium.app.ui

import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Alignment
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zettelium.app.R
import com.zettelium.app.parser.TocEntry

/**
 * Table des matières d'une note (PLAN.md phase 6quater, "voir writhdeck-android")
 * — liste des titres, indentée par niveau, tap pour naviguer. Affichée dans une
 * feuille modale depuis `EditorScreen`, même pattern que `BacklinksPanel`.
 * [onSelect] reçoit l'index de l'entrée tapée (pas l'entrée elle-même) : en
 * mode aperçu, `EditorScreen` doit le convertir en index de bloc `Heading`
 * dans l'AST pour faire défiler la preview jusqu'au bon endroit.
 *
 * `LazyColumn`, pas un `Column` + `forEach` : un `Column` simple ne défile
 * pas, donc au-delà d'un certain nombre d'entrées (dès que le haut de la
 * feuille atteint le haut de l'écran), les dernières entrées devenaient
 * inatteignables. `ModalBottomSheet` fournit des contraintes de hauteur
 * bornées à son contenu, donc un `LazyColumn` sans modifier de taille
 * explicite défile correctement dedans.
 */
@Composable
fun TocPanel(
    entries: List<TocEntry>,
    onSelect: (Int) -> Unit,
    onPin: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.editor_toc_desc),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 8.dp),
            )
            IconButton(onClick = onPin) {
                Icon(Icons.Outlined.PushPin, contentDescription = stringResource(R.string.editor_toc_pin))
            }
        }
        if (entries.isEmpty()) {
            Text(
                stringResource(R.string.editor_toc_empty),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
        } else {
            LazyColumn {
                itemsIndexed(entries) { index, entry ->
                    Text(
                        entry.title,
                        fontWeight = if (entry.level == 1) FontWeight.Bold else FontWeight.Normal,
                        fontSize = if (entry.level == 1) 16.sp else 14.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(index) }
                            .padding(start = (16 + (entry.level - 1) * 16).dp, top = 10.dp, bottom = 10.dp, end = 16.dp),
                    )
                }
            }
        }
    }
}

/** Table épinglée à droite de la note ; [current] : titre de la section en cours (-1 si aucune). */
@Composable
fun PinnedTocPanel(
    entries: List<TocEntry>,
    current: () -> Int,
    onSelect: (Int) -> Unit,
    onUnpin: () -> Unit,
    textColor: Color,
    highlightColor: Color,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val currentIndex by remember(current) { derivedStateOf(current) }
    LaunchedEffect(currentIndex, entries.size) {
        val visible = listState.layoutInfo.visibleItemsInfo
        if (currentIndex >= 0 && visible.none { it.index == currentIndex }) listState.animateScrollToItem(currentIndex)
    }
    Row(modifier) {
        VerticalDivider()
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.editor_toc_desc),
                    style = MaterialTheme.typography.labelLarge,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
                IconButton(onClick = onUnpin) {
                    Icon(Icons.Filled.PushPin, contentDescription = stringResource(R.string.editor_toc_unpin), tint = textColor)
                }
            }
            if (entries.isEmpty()) {
                Text(
                    stringResource(R.string.editor_toc_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = textColor,
                    modifier = Modifier.padding(8.dp),
                )
            }
            LazyColumn(state = listState) {
                itemsIndexed(entries) { index, entry ->
                    Text(
                        entry.title,
                        color = textColor,
                        fontWeight = if (entry.level == 1) FontWeight.Bold else FontWeight.Normal,
                        fontSize = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (index == currentIndex) highlightColor else Color.Transparent)
                            .clickable { onSelect(index) }
                            .padding(start = (8 + (entry.level - 1) * 10).dp, top = 10.dp, bottom = 10.dp, end = 8.dp),
                    )
                }
            }
        }
    }
}
