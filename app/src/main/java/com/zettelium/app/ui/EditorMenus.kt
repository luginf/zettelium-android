package com.zettelium.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.vector.ImageVector
import com.zettelium.app.R

/** Actions que le menu "⋮" de l'éditeur déclenche : implémentées par `EditorScreen`, qui possède l'état. */
internal class EditorMenuActions(
    val dismiss: () -> Unit,
    val setPage: (String?) -> Unit,
    val insertId: () -> Unit,
    val openLinkPicker: () -> Unit,
    val goToId: () -> Unit,
    val openTagPicker: () -> Unit,
    val rename: () -> Unit,
    val info: () -> Unit,
    val delete: () -> Unit,
    val openImageManager: () -> Unit,
    val createBackup: () -> Unit,
    val openRestore: () -> Unit,
    val encrypt: () -> Unit,
    val decryptConfirm: () -> Unit,
    val openSearch: () -> Unit,
    val openReplace: () -> Unit,
    val enterDistractionFree: () -> Unit,
    val openGraph: () -> Unit,
    val pickImage: () -> Unit,
    val openPlugins: () -> Unit,
    val toggleKeepScreenOn: () -> Unit,
    val openSettings: () -> Unit,
    val openHelp: () -> Unit,
)

/** Contenu du menu "⋮" de l'éditeur : page principale, "zettelkasten" ou "maintenance". */
@Composable
internal fun EditorOverflowMenu(
    expanded: Boolean,
    page: String?,
    viewModel: EditorViewModel,
    previewMode: Boolean,
    isEncrypted: Boolean?,
    keepScreenOnEnabled: Boolean,
    a: EditorMenuActions,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = a.dismiss) {
    if (page == "zettelkasten") {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.settings_zettelkasten_header), style = MaterialTheme.typography.titleSmall) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null) },
            onClick = { a.setPage(null) },
        )
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_insert_id_desc)) },
            leadingIcon = { Icon(Icons.Filled._123, contentDescription = null) },
            onClick = {
                a.dismiss()
                a.insertId()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_insert_link_desc)) },
            leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null) },
            onClick = {
                a.dismiss()
                a.openLinkPicker()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_goto_id)) },
            leadingIcon = { Icon(Icons.Filled.GpsFixed, contentDescription = null) },
            onClick = {
                a.dismiss()
                a.goToId()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_insert_tag)) },
            leadingIcon = { Icon(Icons.Filled.Numbers, contentDescription = null) },
            onClick = {
                a.dismiss()
                a.openTagPicker()
            },
        )
    } else if (page == "maintenance") {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_maintenance), style = MaterialTheme.typography.titleSmall) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null) },
            onClick = { a.setPage(null) },
        )
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.browser_rename_note)) },
            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
            onClick = {
                a.dismiss()
                a.rename()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_note_info)) },
            leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
            onClick = {
                a.dismiss()
                a.info()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_delete_note)) },
            leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
            onClick = {
                a.dismiss()
                a.delete()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.image_manager_menu_note)) },
            leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null) },
            onClick = {
                a.dismiss()
                a.openImageManager()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_create_backup)) },
            leadingIcon = { Icon(Icons.Filled.History, contentDescription = null) },
            onClick = {
                a.dismiss()
                a.createBackup()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_restore_backup)) },
            leadingIcon = { Icon(Icons.Filled.Restore, contentDescription = null) },
            onClick = {
                a.dismiss()
                a.openRestore()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(if (viewModel.isFavorite) R.string.browser_unfavorite_note else R.string.browser_favorite_note)) },
            leadingIcon = {
                Icon(if (viewModel.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder, contentDescription = null)
            },
            onClick = {
                a.dismiss()
                viewModel.toggleFavorite()
            },
        )
        // Chiffrement façon QOwnNotes (voir `NoteCrypto`) - l'action
        // proposée dépend de l'état courant de la note (jamais les deux
        // en même temps).
        if (isEncrypted == false) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_encrypt_note)) },
                leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                onClick = {
                    a.dismiss()
                    a.encrypt()
                },
            )
        }
        if (isEncrypted == true) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_decrypt_note)) },
                leadingIcon = { Icon(Icons.Filled.LockOpen, contentDescription = null) },
                onClick = {
                    a.dismiss()
                    a.decryptConfirm()
                },
            )
        }
    } else {
        if (!previewMode) {
            // Annuler/rétablir dédiés (demande explicite) - placés en tête,
            // ce sont les actions d'édition les plus fondamentales. Grisés
            // (pas masqués) quand il n'y a rien à défaire/refaire, comme
            // "Enregistrer" plus haut dans la barre d'appli.
            DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_undo)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null) },
                enabled = viewModel.canUndo,
                onClick = {
                    a.dismiss()
                    viewModel.undo()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_redo)) },
                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = null) },
                enabled = viewModel.canRedo,
                onClick = {
                    a.dismiss()
                    viewModel.redo()
                },
            )
        }
        // Recherche disponible aussi en aperçu : repasse alors en édition (la
        // recherche opère sur l'éditeur natif) puis ouvre la barre.
        DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_search_desc)) },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            onClick = {
                a.dismiss()
                a.openSearch()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_replace_desc)) },
            leadingIcon = { Icon(Icons.Filled.FindReplace, contentDescription = null) },
            onClick = {
                a.dismiss()
                a.openReplace()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_distraction_free)) },
            leadingIcon = { Icon(Icons.Filled.Fullscreen, contentDescription = null) },
            onClick = {
                a.dismiss()
                a.enterDistractionFree()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_open_graph)) },
            leadingIcon = { Icon(Icons.Filled.Hub, contentDescription = null) },
            onClick = {
                a.dismiss()
                a.openGraph()
            },
        )
        if (!previewMode) {
            SubMenuEntry(R.string.settings_zettelkasten_header, Icons.Filled.Numbers) { a.setPage("zettelkasten") }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.editor_insert_image_desc)) },
                leadingIcon = { Icon(Icons.Filled.Image, contentDescription = null) },
                onClick = {
                    a.dismiss()
                    a.pickImage()
                },
            )
        }
        // Sépare les actions d'édition (haut) de celles de la note (favori, renommer...).
        HorizontalDivider()
        // Greffons JS (voir ~/src/zettelium/zettelium-plugins/CLAUDE.md,
        // première version) - exécute un script du sous-dossier
        // "plugins" du dépôt sur le contenu actuel de la note.
        DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_plugins)) },
            leadingIcon = { Icon(Icons.Filled.Build, contentDescription = null) },
            onClick = {
                a.dismiss()
                a.openPlugins()
            },
        )
        SubMenuEntry(R.string.editor_maintenance, Icons.Filled.Handyman) { a.setPage("maintenance") }
        // Reflète/écrit le même réglage global qu'Réglages > Éditeur
        // (AppSettings.keepScreenOnEnabled) - pas un état par note,
        // simple raccourci pour l'activer/désactiver sans quitter la
        // fiche en cours (demande explicite).
        DropdownMenuItem(
            text = { Text(stringResource(R.string.editor_keep_screen_on)) },
            leadingIcon = {
                Icon(
                    if (keepScreenOnEnabled) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                    contentDescription = null,
                )
            },
            onClick = {
                a.dismiss()
                a.toggleKeepScreenOn()
            },
        )
        // Réglages accessibles depuis n'importe quelle fiche (retour
        // utilisateur), pas seulement depuis l'écran d'accueil. Simple
        // empilement de l'écran Réglages - l'éditeur reste dans la pile,
        // son ViewModel (et donc un éventuel contenu non enregistré)
        // survit à l'aller-retour, pas de garde-fou nécessaire.
        DropdownMenuItem(
            text = { Text(stringResource(R.string.settings_title)) },
            leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
            onClick = {
                a.dismiss()
                a.openSettings()
            },
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.help_title)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.HelpOutline, contentDescription = null) },
            onClick = {
                a.dismiss()
                a.openHelp()
            },
        )
    }
    }
}

/** Entrée du menu "⋮" qui ouvre un sous-menu. */
@Composable
internal fun SubMenuEntry(label: Int, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(label)) },
        leadingIcon = { Icon(icon, contentDescription = null) },
        trailingIcon = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null) },
        onClick = onClick,
    )
}
