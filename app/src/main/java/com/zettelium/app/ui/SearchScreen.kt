package com.zettelium.app.ui

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zettelium.app.R
import com.zettelium.app.data.AppDatabase
import com.zettelium.app.data.Note
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** [labelRes]/[fieldLabelRes] : pas de `String` en dur, ce fichier n'est pas `@Composable`
 *  (simple enum top-level) — résolus via `stringResource` au point d'affichage. */
enum class SearchMode(val labelRes: Int, val fieldLabelRes: Int) {
    NAME(R.string.search_mode_name, R.string.search_label_filename),
    CONTENT(R.string.search_mode_content, R.string.search_label_content),
    TAG(R.string.search_mode_tag, R.string.search_label_tag),
}

/** Portée de la recherche — le dépôt courant (comportement historique) ou tous les dépôts enregistrés. */
enum class SearchScope(val labelRes: Int) {
    THIS_REPOSITORY(R.string.search_scope_this_repository),
    ALL_REPOSITORIES(R.string.search_scope_all_repositories),
}

/** Construit une requête FTS "préfixe" à partir de la saisie utilisateur, ou `null` si vide. */
private fun buildMatchQuery(raw: String, mode: SearchMode): String? {
    val cleaned = if (mode == SearchMode.TAG) raw.removePrefix("#") else raw
    val tokens = cleaned.trim().split(Regex("\\s+"))
        .map { token -> token.filter { it.isLetterOrDigit() || it == '_' || it == '-' } }
        .filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return null
    return tokens.joinToString(" ") { "$it*" }
}

class SearchViewModel(
    application: Application,
    private val repositoryId: Long,
) : AndroidViewModel(application) {
    private val dao = AppDatabase.getInstance(application).noteDao()

    var mode: SearchMode by mutableStateOf(SearchMode.NAME)
        private set
    var scope: SearchScope by mutableStateOf(SearchScope.THIS_REPOSITORY)
        private set
    var query: String by mutableStateOf("")
        private set
    var results: List<Note> by mutableStateOf(emptyList())
        private set

    /** Nom d'affichage par dépôt (chargé une fois, liste de dépôts rarement modifiée
     *  pendant qu'un écran de recherche est ouvert) — affiché à côté de chaque résultat
     *  en portée [SearchScope.ALL_REPOSITORIES] pour distinguer d'où vient la note. */
    var repositoryNames: Map<Long, String> by mutableStateOf(emptyMap())
        private set

    private var searchJob: Job? = null

    init {
        viewModelScope.launch {
            repositoryNames = AppDatabase.getInstance(application).repositoryDao()
                .getAllOnce().associate { it.id to it.displayName }
        }
    }

    fun selectMode(newMode: SearchMode) {
        mode = newMode
        runSearch()
    }

    fun selectScope(newScope: SearchScope) {
        scope = newScope
        runSearch()
    }

    fun updateQuery(newQuery: String) {
        query = newQuery
        runSearch()
    }

    private fun runSearch() {
        searchJob?.cancel()
        val matchQuery = buildMatchQuery(query, mode)
        if (matchQuery == null) {
            results = emptyList()
            return
        }
        searchJob = viewModelScope.launch {
            delay(200)
            results = if (scope == SearchScope.ALL_REPOSITORIES) {
                when (mode) {
                    SearchMode.NAME -> dao.searchByNameAllRepositories(matchQuery)
                    SearchMode.CONTENT -> dao.searchByContentAllRepositories(matchQuery)
                    SearchMode.TAG -> dao.searchByTagAllRepositories(matchQuery)
                }
            } else {
                when (mode) {
                    SearchMode.NAME -> dao.searchByName(repositoryId, matchQuery)
                    SearchMode.CONTENT -> dao.searchByContent(repositoryId, matchQuery)
                    SearchMode.TAG -> dao.searchByTag(repositoryId, matchQuery)
                }
            }
        }
    }

    /** Tags distincts (portée [scope] courante) avec leur nombre d'occurrences, triés du
     *  plus fréquent au moins fréquent puis par ordre alphabétique — voir `TagBrowserPanel`.
     *  `notes_fts.tags` porte les tags d'une note comme une chaîne espace-séparée (pas de
     *  table dédiée) : l'agrégation se fait ici en Kotlin plutôt qu'en SQL. */
    fun loadTagCounts(onResult: (List<Pair<String, Int>>) -> Unit) {
        viewModelScope.launch {
            val tagStrings = withContext(Dispatchers.IO) {
                if (scope == SearchScope.ALL_REPOSITORIES) {
                    dao.getAllTagStringsAllRepositories()
                } else {
                    dao.getAllTagStrings(repositoryId)
                }
            }
            val counts = mutableMapOf<String, Int>()
            for (tags in tagStrings) {
                for (tag in tags.split(' ')) {
                    if (tag.isNotEmpty()) counts[tag] = (counts[tag] ?: 0) + 1
                }
            }
            onResult(counts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).map { it.key to it.value })
        }
    }

    class Factory(
        private val application: Application,
        private val repositoryId: Long,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SearchViewModel(application, repositoryId) as T
    }
}

/**
 * Recherche à 3 modes (nom / contenu / #tag) — voir PLAN.md phase 4. Scope au
 * dépôt courant par défaut (comportement historique), avec un sélecteur pour
 * étendre à tous les dépôts enregistrés (n'apparaît que s'il y en a plus d'un).
 * [onOpenNote] reçoit le `repositoryId` propre au résultat cliqué (pas
 * forcément [repositoryId], le dépôt d'où l'écran a été ouvert) — nécessaire
 * en portée "tous les dépôts", où un résultat peut appartenir à un autre dépôt.
 * Le 4e paramètre de [onOpenNote] porte le terme cherché — non nul seulement
 * pour un résultat de recherche de CONTENU — pour que l'éditeur puisse
 * ouvrir directement sur la première occurrence plutôt que de laisser
 * l'utilisateur la retrouver à la main dans le texte.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    repositoryId: Long,
    application: Application,
    onOpenNote: (Long, Uri, String, String?) -> Unit,
    onBack: () -> Unit,
    viewModel: SearchViewModel = viewModel(
        factory = SearchViewModel.Factory(application, repositoryId),
    ),
) {
    var showTagBrowser by remember { mutableStateOf(false) }
    var tagCounts by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.search_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    if (viewModel.mode == SearchMode.TAG) {
                        IconButton(onClick = {
                            viewModel.loadTagCounts { tagCounts = it }
                            showTagBrowser = true
                        }) {
                            Icon(Icons.AutoMirrored.Filled.Label, contentDescription = stringResource(R.string.search_browse_tags_desc))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp)) {
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SearchMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = viewModel.mode == mode,
                        onClick = { viewModel.selectMode(mode) },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = SearchMode.entries.size),
                    ) {
                        Text(stringResource(mode.labelRes))
                    }
                }
            }

            if (viewModel.repositoryNames.size > 1) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    SearchScope.entries.forEachIndexed { index, scope ->
                        SegmentedButton(
                            selected = viewModel.scope == scope,
                            onClick = { viewModel.selectScope(scope) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = SearchScope.entries.size),
                        ) {
                            Text(stringResource(scope.labelRes))
                        }
                    }
                }
            }

            OutlinedTextField(
                value = viewModel.query,
                onValueChange = { viewModel.updateQuery(it) },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                singleLine = true,
                label = { Text(stringResource(viewModel.mode.fieldLabelRes)) },
            )

            if (viewModel.query.isNotBlank() && viewModel.results.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(stringResource(R.string.search_no_results))
                }
            } else {
                LazyColumn(modifier = Modifier.fillMaxSize().padding(top = 8.dp)) {
                    items(viewModel.results, key = { it.id }) { note ->
                        ListItem(
                            headlineContent = { Text(note.fileName) },
                            supportingContent = {
                                // Nom du dépôt (portée "tous les dépôts" seulement) + chemin de
                                // sous-dossier (round 11bis) + titre si distinct du nom de
                                // fichier — le contexte aide à distinguer des notes de même nom.
                                val parts = buildList {
                                    if (viewModel.scope == SearchScope.ALL_REPOSITORIES) {
                                        viewModel.repositoryNames[note.repositoryId]?.let { add(it) }
                                    }
                                    if (note.folderPath.isNotEmpty()) add(note.folderPath)
                                    if (note.title != note.fileName) add(note.title)
                                }
                                if (parts.isNotEmpty()) Text(parts.joinToString(" · "))
                            },
                            modifier = Modifier.clickable {
                                val jumpTerm = if (viewModel.mode == SearchMode.CONTENT) viewModel.query else null
                                onOpenNote(note.repositoryId, Uri.parse(note.documentUri), note.fileName, jumpTerm)
                            },
                        )
                    }
                }
            }
        }
    }

    if (showTagBrowser) {
        ModalBottomSheet(onDismissRequest = { showTagBrowser = false }) {
            TagBrowserPanel(
                tagCounts = tagCounts,
                onSelect = { tag ->
                    showTagBrowser = false
                    viewModel.updateQuery(tag)
                },
            )
        }
    }
}
