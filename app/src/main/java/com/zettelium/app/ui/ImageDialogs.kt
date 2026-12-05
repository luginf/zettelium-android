package com.zettelium.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.zettelium.app.R
import com.zettelium.app.data.storage.AppSettings
import com.zettelium.app.data.storage.ImageFiles
import com.zettelium.app.data.storage.NoteFile
import com.zettelium.app.parser.Attachments
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Renommage demandé : [paths] relatifs au dépôt ; [mode] nul = à choisir ; [bulk] : toujours avec indice. */
data class ImageRenameRequest(val paths: List<String>, val mode: String? = null, val bulk: Boolean = false)

/** Choix du nom (si besoin) puis confirmation de la liste `ancien -> nouveau`. */
@Composable
fun ImageRenameDialog(
    request: ImageRenameRequest,
    plan: (paths: List<String>, mode: String, freeName: String, indexed: Boolean, onResult: (Map<String, String>) -> Unit) -> Unit,
    onConfirm: (Map<String, String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var mode by remember { mutableStateOf(request.mode ?: "note") }
    var freeName by remember { mutableStateOf("") }
    // Une question par image (Oui / Non / Tous) ; « Tous » demande une dernière confirmation.
    // Les noms déjà acceptés ne bougent pas quand on passe une image suivante.
    var candidates by remember { mutableStateOf<List<String>?>(null) }
    var index by remember { mutableStateOf(0) }
    var accepted by remember { mutableStateOf(emptyList<String>()) }
    var all by remember { mutableStateOf(false) }
    var renames by remember { mutableStateOf(emptyMap<String, String>()) }
    // Pendant un calcul, boutons inactifs : la question affichée n'est pas encore la bonne.
    var planning by remember { mutableStateOf(false) }
    fun replan(paths: List<String>, onPlanned: (Map<String, String>) -> Unit = {}) {
        planning = true
        plan(paths, mode, freeName, request.bulk || mode != "free") {
            renames = it
            planning = false
            onPlanned(it)
        }
    }
    fun preview() = replan(request.paths) {
        val found = it.keys.toList()
        candidates = found
        if (found.isNotEmpty()) replan(found.take(1))
    }
    fun answer(yes: Boolean) {
        val list = candidates ?: return
        if (yes) accepted = accepted + list[index]
        if (index + 1 < list.size) {
            index++
            replan(accepted + list[index])
        } else if (accepted.isEmpty()) {
            onDismiss()
        } else {
            onConfirm(renames.filterKeys { it in accepted })
        }
    }
    LaunchedEffect(Unit) { if (request.mode != null && request.mode != "free") preview() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.image_rename_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                val list = candidates
                if (list != null) {
                    if (list.isEmpty()) {
                        Text(stringResource(R.string.image_rename_none))
                    } else {
                        if (all) {
                            renames.forEach { (path, new) -> Text("${path.substringAfterLast('/')} → $new", Modifier.padding(vertical = 2.dp)) }
                        } else {
                            val path = list[index]
                            renames[path]?.let { new ->
                                val count = if (list.size > 1) " (${index + 1}/${list.size})" else ""
                                Text(stringResource(R.string.image_ask_one, path.substringAfterLast('/'), new) + count)
                            }
                        }
                        Text(stringResource(R.string.image_rename_links), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                    }
                } else {
                    if (request.mode == null) {
                        listOf(
                            "note" to R.string.image_rename_by_note,
                            "id" to R.string.image_rename_by_id,
                            "free" to R.string.image_rename_free,
                        ).forEach { (value, label) ->
                            Row(Modifier.fillMaxWidth().clickable { mode = value }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = mode == value, onClick = null)
                                Text(stringResource(label), Modifier.padding(start = 12.dp))
                            }
                        }
                    }
                    if (mode == "free") {
                        OutlinedTextField(value = freeName, onValueChange = { freeName = it }, singleLine = true, label = { Text(stringResource(R.string.image_rename_name)) })
                    }
                }
            }
        },
        confirmButton = {
            val list = candidates
            when {
                list == null -> TextButton(enabled = !planning && (mode != "free" || freeName.isNotBlank()), onClick = { preview() }) { Text(stringResource(R.string.image_rename_next)) }
                list.isEmpty() -> Unit
                all -> TextButton(enabled = !planning, onClick = { onConfirm(renames) }) { Text(stringResource(R.string.image_rename_confirm)) }
                else -> Row {
                    TextButton(enabled = !planning, onClick = { answer(true) }) { Text(stringResource(R.string.image_yes)) }
                    TextButton(enabled = !planning, onClick = { answer(false) }) { Text(stringResource(R.string.image_no)) }
                    if (list.size > 1) {
                        TextButton(enabled = !planning, onClick = {
                            all = true
                            replan(accepted + list.drop(index))
                        }) { Text(stringResource(R.string.image_all)) }
                    }
                }
            }
        },
        // Pendant les questions, Échap / Retour ou un clic hors du dialogue annule tout.
        dismissButton = {
            if (candidates.isNullOrEmpty() || all) TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) }
        },
    )
}

/**
 * Image plus lourde que la limite : garder, ou réduire au choix sous [maxKb] Ko ou à un grand côté en
 * pixels ([dimensions] connues). `onResize(maxKb, maxSide)` : un seul des deux est > 0.
 */
@Composable
fun ImageTooBigDialog(
    sizeKb: Int,
    maxKb: Int,
    dimensions: Pair<Int, Int>?,
    canResize: Boolean,
    onResize: (maxKb: Int, maxSide: Int) -> Unit,
    onKeep: () -> Unit,
    onDismiss: () -> Unit,
) {
    val longest = dimensions?.let { maxOf(it.first, it.second) } ?: 0
    var byPixels by remember { mutableStateOf(false) }
    var kb by remember { mutableStateOf(maxKb.toString()) }
    var side by remember { mutableStateOf(Attachments.suggestedSide(longest).toString()) }
    val value = (if (byPixels) side else kb).toIntOrNull() ?: 0
    val useful = value > 0 && value < (if (byPixels) longest else sizeKb)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.image_too_big_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(if (canResize) R.string.image_too_big else R.string.image_too_big_gif, sizeKb, maxKb))
                dimensions?.let { (w, h) -> Text(stringResource(R.string.image_dimensions, w, h), Modifier.padding(top = 4.dp)) }
                if (canResize) {
                    @Composable
                    fun limit(pixels: Boolean, label: Int, text: String, onText: (String) -> Unit) {
                        Row(Modifier.padding(top = 8.dp).clickable { byPixels = pixels }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = byPixels == pixels, onClick = { byPixels = pixels })
                            OutlinedTextField(
                                value = text,
                                onValueChange = { onText(it.filter(Char::isDigit).take(6)); byPixels = pixels },
                                label = { Text(stringResource(label)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                singleLine = true,
                            )
                        }
                    }
                    limit(false, R.string.image_limit_kb, kb) { kb = it }
                    if (longest > 0) limit(true, R.string.image_limit_px, side) { side = it }
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onKeep) { Text(stringResource(R.string.image_keep)) }
                if (canResize) {
                    TextButton(enabled = useful, onClick = { if (byPixels) onResize(0, value) else onResize(value, 0) }) {
                        Text(stringResource(R.string.image_resize))
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(android.R.string.cancel)) } },
    )
}

/** Image listée dans le navigateur. */
@Composable
fun ImageViewerDialog(file: NoteFile, onDismiss: () -> Unit) {
    ZoomableImageUri(file.uri, file.name, onDismiss)
}

/** Visionneur plein écran d'une image SAF, décodée plus grande que dans l'aperçu pour le zoom. */
@Composable
fun ZoomableImageUri(uri: android.net.Uri, title: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var bitmap by remember(uri) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(uri) {
        bitmap = withContext(Dispatchers.IO) { ImageFiles.decode(context, uri, ImageFiles.MAX_SIDE)?.asImageBitmap() }
            ?: return@LaunchedEffect onDismiss()
    }
    bitmap?.let { ZoomableImageDialog(it, title, onDismiss) }
}

@Composable
fun ImageSettings(settings: AppSettings) {
    val listImages by settings.listImages
    val editorImagePreview by settings.editorImagePreview
    val location by settings.imageLocation
    val naming by settings.imageNaming
    var maxKb by remember { mutableStateOf(settings.imageMaxKb.value.toString()) }
    Text(stringResource(R.string.settings_images_header), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.settings_list_images), Modifier.weight(1f))
        Switch(checked = listImages, onCheckedChange = { settings.setListImages(it) })
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.settings_editor_image_preview), Modifier.weight(1f))
        Switch(checked = editorImagePreview, onCheckedChange = { settings.setEditorImagePreview(it) })
    }
    @Composable
    fun choice(selected: Boolean, label: Int, onClick: () -> Unit) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = selected, onClick = null)
            Text(stringResource(label), Modifier.padding(start = 12.dp))
        }
    }
    Text(stringResource(R.string.settings_image_location), Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
    choice(location != "media", R.string.settings_image_location_note) { settings.setImageLocation("note") }
    choice(location == "media", R.string.settings_image_location_media) { settings.setImageLocation("media") }
    Text(stringResource(R.string.settings_image_naming), Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
    choice(naming != "id", R.string.settings_image_naming_original) { settings.setImageNaming("original") }
    choice(naming == "id", R.string.settings_image_naming_id) { settings.setImageNaming("id") }
    OutlinedTextField(
        value = maxKb,
        onValueChange = { value ->
            maxKb = value.filter(Char::isDigit).take(6)
            settings.setImageMaxKb(maxKb.toIntOrNull() ?: 0)
        },
        label = { Text(stringResource(R.string.settings_image_max_kb)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    )
}
