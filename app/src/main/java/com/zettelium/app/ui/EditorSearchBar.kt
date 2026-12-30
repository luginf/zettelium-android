package com.zettelium.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.zettelium.app.R

/**
 * Barre de recherche dans le texte en cours d'édition (`EditorScreen`, menu
 * "Plus d'actions" -> "Rechercher") — affichée sous la barre d'appli plutôt
 * qu'en fenêtre modale, pour rester visible pendant qu'on navigue les
 * correspondances. Contrairement à zettelium-web (barre équivalente
 * `#ed-search-bar` avec surlignage de TOUTES les correspondances), le
 * `FlingEditText` natif montre déjà sa propre sélection en surbrillance —
 * cette barre ne fait donc que piloter cette sélection (voir
 * `EditorScreen.jumpToMatch`), pas de rendu de correspondances ici.
 *
 * [matchIndex] est -1 tant qu'aucune correspondance n'a été sélectionnée
 * (champ vide, ou requête sans correspondance) — le compteur affiche alors
 * juste le texte "aucun résultat" existant plutôt qu'un "0/0" confus.
 */
@Composable
fun EditorSearchBar(
    query: String,
    matchCount: Int,
    matchIndex: Int,
    focusRequester: FocusRequester,
    onQueryChange: (String) -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    replacement: String? = null,
    onReplacementChange: (String) -> Unit = {},
    onReplace: () -> Unit = {},
    onReplaceAll: () -> Unit = {},
) {
    Column {
    Row(
        modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f).focusRequester(focusRequester),
            singleLine = true,
            placeholder = { Text(stringResource(R.string.editor_search_placeholder)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onNext() }),
        )
        if (query.isNotEmpty()) {
            Text(
                if (matchIndex >= 0) {
                    stringResource(R.string.editor_search_match_count, matchIndex + 1, matchCount)
                } else {
                    stringResource(R.string.search_no_results)
                },
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        IconButton(onClick = onPrev, enabled = matchCount > 0) {
            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = stringResource(R.string.editor_search_prev_desc))
        }
        IconButton(onClick = onNext, enabled = matchCount > 0) {
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.editor_search_next_desc))
        }
        IconButton(onClick = onClose) {
            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
        }
    }
    // Ligne de remplacement, seulement pour "Rechercher et remplacer".
    if (replacement != null) {
        Column(Modifier.padding(horizontal = 8.dp)) {
            OutlinedTextField(
                value = replacement,
                onValueChange = onReplacementChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text(stringResource(R.string.editor_replace_placeholder)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onReplace() }),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onReplace, enabled = matchCount > 0) { Text(stringResource(R.string.editor_replace_one)) }
                TextButton(onClick = onReplaceAll, enabled = matchCount > 0) { Text(stringResource(R.string.editor_replace_all)) }
            }
        }
    }
    }
}
