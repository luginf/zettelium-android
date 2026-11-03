package com.zettelium.app.ui

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.zettelium.app.R
import com.zettelium.app.data.AppDatabase
import com.zettelium.app.data.Note
import com.zettelium.app.data.storage.AppSettings
import com.zettelium.app.data.storage.NoteFavoritesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Normalizer

/** [labelRes]/[fieldLabelRes] : pas de `String` en dur, ce fichier n'est pas `@Composable`
 *  (simple enum top-level) — résolus via `stringResource` au point d'affichage. */
enum class SearchMode(val labelRes: Int, val fieldLabelRes: Int) {
    NAME(R.string.search_mode_name, R.string.search_label_filename),
    CONTENT(R.string.search_mode_content, R.string.search_label_content),
    TAG(R.string.search_mode_tag, R.string.search_label_tag),
    /** Notes sans ID Zettelkasten ; la saisie sert seulement de filtre sur le nom de fichier. */
    NO_ID(R.string.search_mode_no_id, R.string.search_label_filename),
}

/** Portée de la recherche — le dépôt courant (comportement historique) ou tous les dépôts enregistrés. */
enum class SearchScope(val labelRes: Int) {
    THIS_REPOSITORY(R.string.search_scope_this_repository),
    ALL_REPOSITORIES(R.string.search_scope_all_repositories),
}

/**
 * Construit un motif de recherche par sous-chaîne (`LIKE`) à partir de la saisie
 * utilisateur, ou `null` si vide — voir `NoteDao.searchByName`/`searchByContent`/
 * `searchByTag` et consorts.
 *
 * **Round 46 (correctif d'un bug de fond du round 41)** : la version précédente
 * construisait une requête FTS4 `"token1 token2"*` ("phrase query" avec préfixe sur le
 * dernier terme), pensée pour éviter que "à voir" matche une note contenant "voir" et "à"
 * séparés ailleurs dans le texte. Vérifié directement en sqlite3 sur le VRAI schéma de
 * l'appli (FTS4, pas FTS5) : `"phrase"*` ne fait PAS de préfixe sur le dernier terme en
 * FTS4 (contrairement à FTS5, où cette syntaxe est documentée — la vérification du round 41
 * avait dû être faite par erreur contre une table FTS5) ; `body MATCH '"inform"*'` ne
 * trouvait RIEN dans un texte contenant "informatique", alors que `body MATCH 'inform*'`
 * (non guillemeté) le trouvait. Concrètement : toute recherche où le DERNIER mot tapé
 * n'est pas encore un mot complet — le cas courant en tapant au fil de l'eau — ne
 * remontait donc plus AUCUN résultat depuis le round 41, régression jamais détectée faute
 * de test sur device avant ce retour utilisateur ("inform" ne trouve pas "informatique").
 *
 * Remplacé entièrement par du `LIKE '%motif%'` (jetons joints par un espace, donc toujours
 * adjacents et dans l'ordre — règle le problème "à voir" du round 41 tout aussi bien qu'une
 * phrase query, sans les limites de FTS4) : couvre à la fois l'exigence d'adjacence du
 * round 41 ET la recherche par sous-chaîne demandée ensuite (round 45, "juste une partie de
 * mot") en un seul mécanisme, plus simple que les deux requêtes fusionnées du round 45.
 * `_` est un caractère joker pour `LIKE` — échappé ici puisque les jetons peuvent en porter
 * un (tag/nom de fichier en `snake_case`) ; `%` ne peut pas apparaître, déjà filtré.
 */
private fun buildLikePattern(raw: String, mode: SearchMode): String? {
    val cleaned = if (mode == SearchMode.TAG) raw.removePrefix("#") else raw
    val tokens = cleaned.trim().split(Regex("\\s+"))
        .map { token -> token.filter { it.isLetterOrDigit() || it == '_' || it == '-' } }
        .filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return null
    return tokens.joinToString(" ") { it.replace("_", "\\_") }.lowercase()
}

private val DIACRITICS_REGEX = Regex("\\p{Mn}+")

/** Repli casse/accents (réglage `AppSettings.searchAccentSensitive`) : par défaut, ignore
 *  accents ET casse ("depart" trouve "départ") — même mécanisme que web/desktop. Utilisé
 *  côté Kotlin (pas SQL) car `LOWER()` de SQLite ne replie que la casse ASCII. */
fun foldForSearch(s: String, sensitive: Boolean = false): String {
    if (sensitive) return s
    return Normalizer.normalize(s, Normalizer.Form.NFD).replace(DIACRITICS_REGEX, "").lowercase()
}

/** Équivalent de [buildLikePattern] pour la recherche insensible aux accents : même
 *  tokenisation/adjacence, mais le résultat est reployé (pas juste lowercase) pour être
 *  comparé avec `String.contains`, pas `LIKE`. */
private fun buildFoldedQuery(raw: String, mode: SearchMode): String? {
    val cleaned = if (mode == SearchMode.TAG) raw.removePrefix("#") else raw
    val tokens = cleaned.trim().split(Regex("\\s+"))
        .map { token -> token.filter { it.isLetterOrDigit() || it == '_' || it == '-' } }
        .filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return null
    return foldForSearch(tokens.joinToString(" "))
}

/**
 * Extrait de contenu centré sur la première correspondance de [query] ([contextWords] mots
 * avant/après, ignore les sauts de ligne) — recherche par CONTENU uniquement, pour ne pas
 * afficher toute une ligne (potentiellement très longue) ni le titre de la note (sans
 * rapport avec l'endroit où le terme a été trouvé). `null` si aucune correspondance.
 *
 * Toujours replié casse+accents ([foldForSearch], `sensitive = false`) pour LOCALISER la
 * correspondance, même en mode de recherche "sensible" (qui, côté SQL, reste de toute façon
 * insensible à la casse — `LOWER()`, voir `NoteDao`) : un repli plus permissif ne peut que
 * trouver AU MOINS la même correspondance, jamais la manquer.
 */
fun contentExcerpt(content: String, query: String, contextWords: Int = 10): String? {
    val q = foldForSearch(query)
    if (q.isBlank()) return null
    val folded = foldForSearch(content)
    val idx = folded.indexOf(q)
    if (idx < 0) return null
    val matchEnd = idx + q.length
    val charMargin = 400 // large marge en caractères pour ne jamais scanner tout le document
    val rawStart = (idx - charMargin).coerceAtLeast(0)
    val rawEnd = (matchEnd + charMargin).coerceAtMost(content.length)
    val beforeWords = content.substring(rawStart, idx).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val afterWords = content.substring(matchEnd, rawEnd).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val beforeTrimmed = beforeWords.takeLast(contextWords)
    val afterTrimmed = afterWords.take(contextWords)

    var snippet = listOf(beforeTrimmed.joinToString(" "), content.substring(idx, matchEnd).trim(), afterTrimmed.joinToString(" "))
        .filter { it.isNotEmpty() }
        .joinToString(" ")
        .replace(Regex("\\s+"), " ")
        .trim()
    if (rawStart > 0 || beforeWords.size > beforeTrimmed.size) snippet = "…$snippet"
    if (rawEnd < content.length || afterWords.size > afterTrimmed.size) snippet += "…"
    return snippet
}

class SearchViewModel(
    application: Application,
    // `null` : recherche ouverte depuis la page d'accueil (RepositoryPickerScreen), sans
    // dépôt ambiant — la portée "ce dépôt" n'a alors aucun sens, voir `scope` ci-dessous.
    private val repositoryId: Long?,
    // Non nuls seulement en arrivant d'un `#tag` cliqué dans l'aperçu de l'éditeur (voir
    // `EditorScreen`/`AppNavigation`, `Routes.SEARCH`) — ouvre directement en mode #Tag avec
    // ce tag déjà cherché, plutôt que de laisser l'utilisateur le retaper à la main.
    initialMode: SearchMode? = null,
    initialQuery: String? = null,
) : AndroidViewModel(application) {
    private val dao = AppDatabase.getInstance(application).noteDao()
    private val favoritesStore = NoteFavoritesStore.getInstance(application)

    var mode: SearchMode by mutableStateOf(initialMode ?: SearchMode.NAME)
        private set
    var scope: SearchScope by mutableStateOf(if (repositoryId == null) SearchScope.ALL_REPOSITORIES else SearchScope.THIS_REPOSITORY)
        private set
    var query: String by mutableStateOf(initialQuery ?: "")
        private set
    var results: List<Note> by mutableStateOf(emptyList())
        private set

    /** Extrait de contenu par note (clé `Note.id`), calculé UNIQUEMENT en mode
     *  [SearchMode.CONTENT] — voir [contentExcerpt]. Vide dans les autres modes. */
    var contentExcerpts: Map<Long, String> by mutableStateOf(emptyMap())
        private set

    /** Étoile de la barre d'appli : ne garder que les favoris. Requête vide = tous les
     *  favoris de la portée (quel que soit le mode). */
    var favoritesOnly: Boolean by mutableStateOf(false)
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
        if (!initialQuery.isNullOrEmpty()) runSearch()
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

    fun toggleFavoritesOnly() {
        favoritesOnly = !favoritesOnly
        runSearch()
    }

    private fun applyFavoritesFilter(notes: List<Note>): List<Note> =
        if (favoritesOnly) notes.filter { favoritesStore.isFavorite(it.documentUri) } else notes

    /**
     * `sensitive == false` (défaut) : le repli accent/casse ne peut pas passer par `LIKE`
     * (`LOWER()` de SQLite ne replie pas les accents, voir `NoteDao.searchByName`) — les
     * candidats sont donc chargés bruts (déjà en base, aucune lecture disque) puis filtrés
     * en Kotlin via [foldForSearch]. `sensitive == true` garde le chemin SQL `LIKE` d'origine,
     * inchangé.
     */
    private fun runSearch() {
        searchJob?.cancel()
        if (favoritesOnly && query.isBlank()) {
            searchJob = viewModelScope.launch {
                val pool = if (scope == SearchScope.ALL_REPOSITORIES || repositoryId == null) dao.getAllNotes() else dao.getAllForRepository(repositoryId!!)
                contentExcerpts = emptyMap()
                results = applyFavoritesFilter(pool).sortedBy { it.fileName }
            }
            return
        }
        if (mode == SearchMode.NO_ID) {
            val sensitive = AppSettings.getInstance(getApplication()).searchAccentSensitive.value
            val nameFilter = foldForSearch(query.trim(), sensitive)
            searchJob = viewModelScope.launch {
                val allRepos = scope == SearchScope.ALL_REPOSITORIES || repositoryId == null
                val pool = if (allRepos) dao.getAllNotes() else dao.getAllForRepository(repositoryId!!)
                contentExcerpts = emptyMap()
                results = applyFavoritesFilter(
                    pool.filter { it.zkId.isNullOrEmpty() && foldForSearch(it.fileName, sensitive).contains(nameFilter) }
                        .sortedBy { it.fileName },
                )
            }
            return
        }
        val sensitive = AppSettings.getInstance(getApplication()).searchAccentSensitive.value
        val likePattern = if (sensitive) buildLikePattern(query, mode) else null
        val foldedQuery = if (!sensitive) buildFoldedQuery(query, mode) else null
        if (sensitive && likePattern == null) {
            results = emptyList()
            return
        }
        if (!sensitive && foldedQuery == null) {
            results = emptyList()
            return
        }
        searchJob = viewModelScope.launch {
            delay(200)
            // `repositoryId == null` (recherche ouverte depuis la page d'accueil, sans dépôt
            // ambiant) implique forcément la portée "tous les dépôts" — `scope` y est déjà
            // initialisé en ce sens et l'UI ne propose pas d'autre choix dans ce cas, mais on
            // ne s'appuie pas uniquement sur `scope` pour éviter un `repositoryId!!` invalide.
            val allRepos = scope == SearchScope.ALL_REPOSITORIES || repositoryId == null
            var excerpts: Map<Long, String> = emptyMap()
            val found: List<Note> = if (sensitive) {
                when (mode) {
                    SearchMode.NAME -> if (allRepos) dao.searchByNameAllRepositories(likePattern!!) else dao.searchByName(repositoryId!!, likePattern!!)
                    SearchMode.CONTENT -> {
                        val withBody = if (allRepos) dao.searchByContentAllRepositories(likePattern!!) else dao.searchByContent(repositoryId!!, likePattern!!)
                        excerpts = withBody.associate { it.note.id to (contentExcerpt(it.body, query) ?: it.note.title) }
                        withBody.map { it.note }
                    }
                    SearchMode.TAG -> if (allRepos) dao.searchByTagAllRepositories(likePattern!!) else dao.searchByTag(repositoryId!!, likePattern!!)
                    SearchMode.NO_ID -> emptyList()
                }
            } else {
                when (mode) {
                    // Le nom seul, jamais le titre (première ligne/titre détecté) — un
                    // résultat "Nom" doit correspondre au NOM DE FICHIER, pas à un contenu
                    // qui n'a rien à voir avec ce qui a été tapé (retour utilisateur explicite).
                    SearchMode.NAME -> {
                        val pool = if (allRepos) dao.getAllNotes() else dao.getAllForRepository(repositoryId!!)
                        pool.filter { foldForSearch(it.fileName).contains(foldedQuery!!) }
                    }
                    SearchMode.CONTENT -> {
                        val pool = if (allRepos) dao.getAllWithBodyAllRepositories() else dao.getAllWithBodyForRepository(repositoryId!!)
                        val matched = pool.filter { foldForSearch(it.body).contains(foldedQuery!!) }
                        excerpts = matched.associate { it.note.id to (contentExcerpt(it.body, query) ?: it.note.title) }
                        matched.map { it.note }
                    }
                    SearchMode.TAG -> {
                        val pool = if (allRepos) dao.getAllWithTagsAllRepositories() else dao.getAllWithTagsForRepository(repositoryId!!)
                        pool.filter { foldForSearch(it.tags).contains(foldedQuery!!) }.map { it.note }
                    }
                    SearchMode.NO_ID -> emptyList()
                }.sortedBy { it.fileName }
            }
            contentExcerpts = excerpts
            results = applyFavoritesFilter(found)
        }
    }

    /** Tags distincts (portée [scope] courante) avec leur nombre d'occurrences, triés du
     *  plus fréquent au moins fréquent puis par ordre alphabétique — voir `TagBrowserPanel`.
     *  `notes_fts.tags` porte les tags d'une note comme une chaîne espace-séparée (pas de
     *  table dédiée) : l'agrégation se fait ici en Kotlin plutôt qu'en SQL. */
    fun loadTagCounts(onResult: (List<Pair<String, Int>>) -> Unit) {
        viewModelScope.launch {
            val tagStrings = withContext(Dispatchers.IO) {
                if (scope == SearchScope.ALL_REPOSITORIES || repositoryId == null) {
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
        private val repositoryId: Long?,
        private val initialMode: SearchMode? = null,
        private val initialQuery: String? = null,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            SearchViewModel(application, repositoryId, initialMode, initialQuery) as T
    }
}

/**
 * Recherche à 3 modes (nom / contenu / #tag) — voir PLAN.md phase 4. Scope au
 * dépôt courant par défaut (comportement historique), avec un sélecteur pour
 * étendre à tous les dépôts enregistrés (n'apparaît que s'il y en a plus d'un).
 * [repositoryId] `null` : recherche ouverte depuis la page d'accueil
 * (RepositoryPickerScreen, pas de dépôt ambiant) — la portée est alors toujours
 * "tous les dépôts", sans sélecteur (rien à choisir).
 * [onOpenNote] reçoit le `repositoryId` propre au résultat cliqué (pas
 * forcément [repositoryId], le dépôt d'où l'écran a été ouvert) — nécessaire
 * en portée "tous les dépôts", où un résultat peut appartenir à un autre dépôt.
 * Le 4e paramètre de [onOpenNote] porte le terme cherché — non nul seulement
 * pour un résultat de recherche de CONTENU — pour que l'éditeur puisse
 * ouvrir directement sur la première occurrence plutôt que de laisser
 * l'utilisateur la retrouver à la main dans le texte.
 * [initialMode]/[initialQuery] : non nuls seulement en arrivant d'un `#tag` cliqué dans
 * l'aperçu de l'éditeur (voir `EditorScreen`) — ouvre directement en mode #Tag avec ce tag
 * déjà cherché.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    repositoryId: Long?,
    application: Application,
    onOpenNote: (Long, Uri, String, String?) -> Unit,
    onBack: () -> Unit,
    initialMode: SearchMode? = null,
    initialQuery: String? = null,
    viewModel: SearchViewModel = viewModel(
        factory = SearchViewModel.Factory(application, repositoryId, initialMode, initialQuery),
    ),
) {
    var showTagBrowser by remember { mutableStateOf(false) }
    var tagCounts by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }

    // Insets du bas gérés par le contenu (voir plus bas) : Scaffold ne garde que les côtés.
    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Horizontal),
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(stringResource(R.string.search_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = {
                    // Favoris d'abord (demande explicite) : visible quel que soit le mode/la
                    // portée, contrairement à l'icône tags ci-dessous — pas seulement en #Tag.
                    IconButton(onClick = { viewModel.toggleFavoritesOnly() }) {
                        Icon(
                            if (viewModel.favoritesOnly) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = stringResource(R.string.search_sort_favorites_desc),
                        )
                    }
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
        // `imePadding()` : edge-to-edge, sans lui le clavier recouvre le bas de la liste. Pas de
        // padding fixe en bas ni d'inset de barre de navigation sur la colonne (c'était une bande
        // au-dessus du clavier, la hauteur de la barre de navigation étant comptée deux fois) : la
        // liste passe sous la barre de navigation et ne garde qu'une marge de défilement en fin de
        // liste (`contentPadding` ci-dessous), qui disparaît quand le clavier est ouvert.
        Column(modifier = Modifier.fillMaxSize().padding(padding).imePadding().padding(start = 16.dp, top = 16.dp, end = 16.dp)) {
            // 4 modes : sur une police système agrandie, deux lignes de deux boutons plutôt qu'un
            // libellé coupé.
            val modeRows = if (LocalDensity.current.fontScale > 1.15f) SearchMode.entries.chunked(2) else listOf(SearchMode.entries.toList())
            modeRows.forEachIndexed { rowIndex, rowModes ->
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(top = if (rowIndex > 0) 4.dp else 0.dp)) {
                    rowModes.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = viewModel.mode == mode,
                            onClick = { viewModel.selectMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = rowModes.size),
                            // Sans l'icône de coche, "Contenu" était coupé.
                            icon = {},
                        ) {
                            Text(stringResource(mode.labelRes), maxLines = 1, softWrap = false, fontSize = 13.sp)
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
                trailingIcon = {
                    if (viewModel.query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.updateQuery("") }) {
                            Icon(Icons.Filled.Clear, contentDescription = stringResource(R.string.search_clear))
                        }
                    }
                },
            )

            if ((viewModel.query.isNotBlank() || viewModel.mode == SearchMode.NO_ID) && viewModel.results.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(stringResource(R.string.search_no_results))
                }
            } else {
                val navInset = WindowInsets.navigationBars.exclude(WindowInsets.ime).asPaddingValues().calculateBottomPadding()
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(top = 8.dp),
                    contentPadding = PaddingValues(bottom = navInset + 8.dp),
                ) {
                    items(viewModel.results, key = { it.id }) { note ->
                        ListItem(
                            headlineContent = { Text(note.fileName) },
                            supportingContent = {
                                // Nom du dépôt (portée "tous les dépôts" seulement) + chemin de
                                // sous-dossier (round 11bis), puis soit l'extrait de contenu
                                // autour de la correspondance (mode Contenu — jamais le titre,
                                // sans rapport avec l'endroit où le terme a été trouvé), soit le
                                // titre si distinct du nom de fichier (modes Nom/Tag).
                                val parts = buildList {
                                    if (viewModel.scope == SearchScope.ALL_REPOSITORIES) {
                                        viewModel.repositoryNames[note.repositoryId]?.let { add(it) }
                                    }
                                    if (note.folderPath.isNotEmpty()) add(note.folderPath)
                                    if (viewModel.mode == SearchMode.CONTENT) {
                                        viewModel.contentExcerpts[note.id]?.let { add(it) }
                                    } else if (note.title != note.fileName) {
                                        add(note.title)
                                    }
                                }
                                // 3 lignes au plus (on cherche surtout QUEL fichier) et décalé vers
                                // la droite par rapport au nom du fichier.
                                if (parts.isNotEmpty()) {
                                    Text(
                                        parts.joinToString(" · "),
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = 16.dp),
                                    )
                                }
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
