package com.zettelium.app.ui

import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.zettelium.app.R
import com.zettelium.app.data.storage.ImageAudit
import com.zettelium.app.data.storage.ImageFiles
import com.zettelium.app.data.storage.SafRepositoryAccess
import com.zettelium.app.parser.Attachments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/** Note dont on gère les images : [path] relatif au dépôt, [folder] son dossier, [text] son texte courant. */
class ImageManagerNote(val path: String, val folder: String, val text: () -> String)

private fun kb(bytes: Long) = ((bytes + 1023) / 1024).toInt()

@Composable
private fun Thumbnail(uri: Uri) {
    val context = LocalContext.current
    var bitmap by remember(uri) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(uri) { bitmap = withContext(Dispatchers.IO) { ImageFiles.decode(context, uri, 160)?.asImageBitmap() } }
    Box(Modifier.size(56.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
        bitmap?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(56.dp)) }
    }
}

/**
 * Gestion des images : celles de la note ([note], effacer une à une) et les orphelines du dépôt
 * (aucune note ne les cite). [onNoteImageDeleted] reçoit le chemin dépôt d'une image de la note
 * effacée (l'éditeur en retire la ligne) ; [onChanged] : le contenu du dépôt a changé.
 * Les fichiers sont effacés définitivement, après confirmation.
 */
@Composable
fun ImageManagerDialog(
    treeUri: Uri,
    note: ImageManagerNote?,
    onNoteImageDeleted: (String) -> Unit,
    onChanged: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(0) }
    var audit by remember { mutableStateOf<ImageAudit.Result?>(null) }
    var scanned by remember { mutableStateOf(0) }
    var version by remember { mutableStateOf(0) }
    val cancelled = remember { AtomicBoolean(false) }
    val access = remember(treeUri) { SafRepositoryAccess(context, treeUri) }

    LaunchedEffect(version) {
        audit = null
        scanned = 0
        audit = withContext(Dispatchers.IO) {
            ImageAudit.scan(context, access, progress = { scanned = it }, cancelled = { cancelled.get() })
        }
    }
    DisposableEffect(Unit) { onDispose { cancelled.set(true) } }

    var message by remember { mutableStateOf<String?>(null) }
    var confirmOne by remember { mutableStateOf<String?>(null) }
    var confirmMany by remember { mutableStateOf<List<ImageAudit.ImageInfo>?>(null) }
    var checked by remember { mutableStateOf(setOf<String>()) }
    val deletedTemplate = stringResource(R.string.image_manager_deleted)

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = MaterialTheme.shapes.medium, tonalElevation = 6.dp, modifier = Modifier.padding(16.dp).fillMaxWidth().heightIn(max = 640.dp)) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.image_manager_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text(stringResource(R.string.image_close)) }
                }
                if (note != null) {
                    TabRow(selectedTabIndex = tab) {
                        Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.image_manager_this_note)) })
                        Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.image_manager_orphans)) })
                    }
                }
                val result = audit
                if (result == null) {
                    Text(stringResource(R.string.image_manager_scanning, scanned), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                }
                message?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 4.dp)) }
                if (note != null && tab == 0) {
                    NoteImages(note, result, onDelete = { confirmOne = it })
                } else {
                    OrphanImages(
                        result, checked,
                        onCheck = { path, on -> checked = if (on) checked + path else checked - path },
                        onSelectAll = { all -> checked = if (all) result?.orphans?.mapTo(HashSet()) { it.path } ?: emptySet() else emptySet() },
                        onDelete = { confirmMany = it },
                    )
                }
            }
        }
    }

    confirmOne?.let { path ->
        val image = audit?.images?.firstOrNull { it.path == path }
        val others = image?.let { audit?.usedBy(it, note?.path) }.orEmpty()
        AlertDialog(
            onDismissRequest = { confirmOne = null },
            title = { Text(stringResource(R.string.image_manager_delete_one, path.substringAfterLast('/'))) },
            text = {
                Column {
                    Text(stringResource(R.string.image_manager_remove_link))
                    if (others.isNotEmpty()) {
                        Text(stringResource(R.string.image_manager_still_used, others.take(5).joinToString(", ") + if (others.size > 5) "..." else ""), Modifier.padding(top = 8.dp))
                    }
                    Text(stringResource(R.string.image_manager_permanent), Modifier.padding(top = 8.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmOne = null
                    val target = image ?: return@TextButton
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) { access.deleteNoteFile(target.uri) }
                        if (ok) {
                            onNoteImageDeleted(path)
                            onChanged()
                            message = String.format(deletedTemplate, 1)
                            version++
                        }
                    }
                }) { Text(stringResource(R.string.image_manager_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmOne = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
    confirmMany?.let { images ->
        AlertDialog(
            onDismissRequest = { confirmMany = null },
            title = { Text(stringResource(R.string.image_manager_delete_many, images.size, images.sumOf { kb(it.sizeBytes) })) },
            text = { Text(stringResource(R.string.image_manager_permanent)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmMany = null
                    scope.launch {
                        val done = withContext(Dispatchers.IO) { images.count { access.deleteNoteFile(it.uri) } }
                        checked = emptySet()
                        onChanged()
                        message = String.format(deletedTemplate, done)
                        version++
                    }
                }) { Text(stringResource(R.string.image_manager_delete)) }
            },
            dismissButton = { TextButton(onClick = { confirmMany = null }) { Text(stringResource(android.R.string.cancel)) } },
        )
    }
}

@Composable
private fun NoteImages(note: ImageManagerNote, audit: ImageAudit.Result?, onDelete: (String) -> Unit) {
    val paths = remember(audit) {
        Attachments.imageRefs(note.text()).mapNotNull { Attachments.resolve(note.folder, it.second) }.distinct()
    }
    if (paths.isEmpty()) {
        Text(stringResource(R.string.image_manager_none_note), Modifier.padding(vertical = 12.dp))
        return
    }
    LazyColumn(Modifier.padding(top = 8.dp)) {
        items(paths) { path ->
            val info = audit?.images?.firstOrNull { it.path == path }
            val others = info?.let { audit.usedBy(it, note.path) }.orEmpty()
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (info != null) Thumbnail(info.uri) else Box(Modifier.size(56.dp))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(path, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (audit != null) {
                        Text(
                            if (info != null) "${kb(info.sizeBytes)} Ko" else stringResource(R.string.image_manager_missing),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (info != null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                        )
                    }
                    if (others.isNotEmpty()) {
                        Text(
                            stringResource(R.string.image_manager_used_elsewhere, others.take(3).joinToString(", ") + if (others.size > 3) "..." else ""),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                // Effacer seulement une fois les autres notes analysées : sinon on ne sait pas qui l'utilise.
                IconButton(enabled = info != null, onClick = { onDelete(path) }) {
                    Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.image_manager_delete))
                }
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun OrphanImages(
    audit: ImageAudit.Result?,
    checked: Set<String>,
    onCheck: (String, Boolean) -> Unit,
    onSelectAll: (Boolean) -> Unit,
    onDelete: (List<ImageAudit.ImageInfo>) -> Unit,
) {
    if (audit == null) return
    val orphans = audit.orphans
    Text(stringResource(R.string.image_manager_orphans_hint), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
    if (audit.encrypted + audit.unreadable > 0) {
        Text(
            stringResource(R.string.image_manager_encrypted_warning, audit.encrypted + audit.unreadable),
            color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp),
        )
    }
    if (orphans.isEmpty()) {
        Text(stringResource(R.string.image_manager_none_orphans), Modifier.padding(vertical = 12.dp))
        return
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
        TextButton(onClick = { onSelectAll(true) }) { Text(stringResource(R.string.image_manager_select_all)) }
        TextButton(onClick = { onSelectAll(false) }) { Text(stringResource(R.string.image_manager_select_none)) }
    }
    TextButton(enabled = checked.isNotEmpty(), onClick = { onDelete(orphans.filter { it.path in checked }) }) {
        Text(stringResource(R.string.image_manager_delete_checked, checked.size))
    }
    LazyColumn(Modifier.heightIn(max = 420.dp)) {
        items(orphans) { image ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = image.path in checked, onCheckedChange = { onCheck(image.path, it) })
                Thumbnail(image.uri)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(image.path, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${kb(image.sizeBytes)} Ko", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider()
        }
    }
}
