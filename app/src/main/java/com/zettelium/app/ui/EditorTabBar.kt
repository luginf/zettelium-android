package com.zettelium.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zettelium.app.R
import com.zettelium.app.data.storage.OpenTabsStore

/** Bande d'onglets en bas de l'éditeur (masquée par l'appelant quand le clavier est ouvert). Appui long : menu « fermer les autres onglets ». */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EditorTabBar(
    tabs: List<OpenTabsStore.Tab>,
    activeUri: String?,
    onSelect: (OpenTabsStore.Tab) -> Unit,
    onClose: (OpenTabsStore.Tab) -> Unit,
    onNew: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onCloseOthers: ((OpenTabsStore.Tab) -> Unit)? = null,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(activeUri, tabs.size) {
        val index = tabs.indexOfFirst { it.documentUri == activeUri }
        if (index >= 0 && tabs.size > 1) scroll.animateScrollTo(scroll.maxValue * index / (tabs.size - 1))
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .navigationBarsPadding()
            .height(36.dp)
            .horizontalScroll(scroll),
    ) {
        tabs.forEach { tab ->
            val active = tab.documentUri == activeUri
            var menuOpen by remember { mutableStateOf(false) }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .height(36.dp)
                    .background(if (active) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainer)
                    .combinedClickable(
                        onClick = { if (!active) onSelect(tab) },
                        onLongClick = if (onCloseOthers != null && tabs.size > 1) ({ menuOpen = true }) else null,
                    )
                    .padding(start = 12.dp),
            ) {
                if (onCloseOthers != null) {
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.editor_tab_close_others)) },
                            onClick = { menuOpen = false; onCloseOthers(tab) },
                        )
                    }
                }
                Text(
                    tab.documentName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 140.dp),
                )
                val closeDesc = stringResource(R.string.editor_tab_close_desc)
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clickable { onClose(tab) }
                        .semantics { contentDescription = closeDesc },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(14.dp))
                }
            }
        }
        if (onNew != null) {
            val newDesc = stringResource(R.string.editor_tab_new)
            Box(
                modifier = Modifier.height(36.dp).width(44.dp).clickable(onClick = onNew).semantics { contentDescription = newDesc },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Liste verticale des onglets (feuille ouverte par le compteur de la barre du haut). */
@Composable
fun EditorTabList(
    tabs: List<OpenTabsStore.Tab>,
    activeUri: String?,
    onSelect: (OpenTabsStore.Tab) -> Unit,
    onClose: (OpenTabsStore.Tab) -> Unit,
    onNew: () -> Unit,
    onCloseOthers: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(0.dp)) {
        tabs.forEach { tab ->
            val active = tab.documentUri == activeUri
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable { onSelect(tab) }.padding(start = 24.dp),
            ) {
                Text(
                    tab.documentName,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(vertical = 14.dp),
                )
                val closeDesc = stringResource(R.string.editor_tab_close_desc)
                Box(
                    modifier = Modifier.size(48.dp).clickable { onClose(tab) }.semantics { contentDescription = closeDesc },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable(onClick = onNew).padding(horizontal = 24.dp, vertical = 14.dp),
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(stringResource(R.string.editor_tab_new), modifier = Modifier.padding(start = 12.dp))
        }
        if (tabs.size > 1) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable(onClick = onCloseOthers).padding(horizontal = 24.dp, vertical = 14.dp),
            ) {
                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(stringResource(R.string.editor_tab_close_others), modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
}
