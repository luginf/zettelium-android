package com.zettelium.app.ui

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image as ComposeImage
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zettelium.app.R
import com.zettelium.app.parser.Block
import com.zettelium.app.parser.Bold
import com.zettelium.app.parser.CodeBlock
import com.zettelium.app.parser.Comment
import com.zettelium.app.parser.DefinitionList
import com.zettelium.app.parser.Heading
import com.zettelium.app.parser.HorizontalRule
import com.zettelium.app.parser.Image
import com.zettelium.app.parser.Inline
import com.zettelium.app.parser.Italic
import com.zettelium.app.parser.Link
import com.zettelium.app.parser.ListNode
import com.zettelium.app.parser.Mono
import com.zettelium.app.parser.Paragraph
import com.zettelium.app.parser.RawInline
import com.zettelium.app.parser.Strike
import com.zettelium.app.parser.Table
import com.zettelium.app.parser.TaggedInline
import com.zettelium.app.parser.Text as T2tText
import com.zettelium.app.parser.Underline
import com.zettelium.app.parser.ZkLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Rendu preview natif Compose à partir de l'AST [Block]/[Inline] produit par
 * `parser/Txt2TagsParser.kt` (phase 3, PLAN.md section 8). Pas de WebView —
 * voir PLAN.md section 2, "Rendu / preview".
 *
 * Images : un paragraphe réduit à une seule [Image] est rendu comme un vrai bitmap SAF
 * (voir [resolvedImages]/[PreviewImageView]) — le cas courant d'une image seule sur sa
 * ligne. Une [Image] mêlée à du texte dans un même paragraphe, ou dont le chemin n'a pas
 * pu être résolu (fichier manquant/déplacé), retombe sur un espace réservé textuel
 * ([appendInlines]) : `AnnotatedString` ne permet pas d'incruster un Composable arbitraire
 * au fil du texte sans l'API `InlineTextContent`, jugée disproportionnée pour ce cas rare.
 *
 * Simplifications assumées restantes (voir SKILLS.md) :
 *  - les liens txt2tags classiques (`[label url]`) sont stylés (couleur +
 *    soulignement) mais pas cliquables — seuls les liens Zettelkasten
 *    `[[cible|zkId]]` le sont ([onOpenZkLink]), la résolution de note par nom
 *    (sans ID) n'est pas dans le périmètre du plan.
 */
private const val ZK_LINK_TAG = "zk-link"

private data class PreviewColors(
    val heading: Color,
    val link: Color,
    val comment: Color,
    val codeBackground: Color,
    val tableBorder: Color,
    /** Résolu une fois ici (contexte composable) — `appendInlines` ne l'est pas, voir son usage. */
    val imagePlaceholderTemplate: String,
)

/**
 * Palette optionnelle pour l'aperçu, reprise du thème de couleurs actif de l'éditeur
 * (retour utilisateur : "garder le même thème que lors de l'édition"). `null` sur chaque
 * champ = couleur Material3 par défaut, comportement historique. Construite par
 * `EditorScreen` à partir des mêmes couleurs (`surfaceColor`/`textColor`/… ) que le
 * `FlingEditText`, pour que l'aperçu et l'édition soient visuellement cohérents.
 */
data class PreviewTheme(
    val background: Color,
    val text: Color,
    val heading: Color,
    val link: Color,
    val comment: Color,
    val codeBackground: Color,
    val tableBorder: Color,
)

@Composable
fun PreviewContent(
    blocks: List<Block>,
    onOpenZkLink: (String) -> Unit,
    modifier: Modifier = Modifier,
    // Hissé par l'appelant (pas `remember` interne) : `EditorScreen` en a besoin pour faire
    // défiler la preview jusqu'à un titre choisi dans la table des matières (`TocPanel`).
    listState: LazyListState = rememberLazyListState(),
    theme: PreviewTheme? = null,
    // Chemin d'image (tel qu'écrit dans le texte) -> URI SAF résolue, calculé par
    // l'appelant (`EditorViewModel.resolveImagePaths`, hors thread principal) — un chemin
    // absent de cette map retombe sur l'espace réservé textuel.
    resolvedImages: Map<String, Uri> = emptyMap(),
) {
    val colors = PreviewColors(
        heading = theme?.heading ?: MaterialTheme.colorScheme.primary,
        link = theme?.link ?: MaterialTheme.colorScheme.secondary,
        comment = theme?.comment ?: MaterialTheme.colorScheme.onSurfaceVariant,
        codeBackground = theme?.codeBackground ?: MaterialTheme.colorScheme.surfaceVariant,
        tableBorder = theme?.tableBorder ?: MaterialTheme.colorScheme.outline,
        imagePlaceholderTemplate = stringResource(R.string.preview_image_placeholder),
    )
    // Couleur du texte "normal" appliquée via `LocalContentColor` : `Text`/`ClickableText`
    // en héritent par défaut, donc le corps de note reprend la couleur de texte de l'éditeur
    // sans avoir à annoter chaque bloc. Fond peint sur la `LazyColumn` pour le même motif
    // que l'éditeur peint le sien (voir `surfaceColor` dans `EditorScreen.kt`).
    val background = theme?.background ?: MaterialTheme.colorScheme.background
    val contentColor = theme?.text ?: MaterialTheme.colorScheme.onSurface
    CompositionLocalProvider(LocalContentColor provides contentColor) {
        LazyColumn(
            modifier = modifier.background(background),
            state = listState,
            contentPadding = PaddingValues(16.dp),
        ) {
            items(blocks) { block -> BlockView(block, colors, depth = 0, onOpenZkLink, resolvedImages) }
        }
    }
}

/**
 * Chemins d'image (`[chemin]`) référencés dans l'AST, tous blocs confondus — pour que
 * l'appelant les résolve en URI SAF ([resolvedImages] ci-dessus) avant le rendu. Ne
 * descend que dans les inlines porteurs d'enfants (gras/italique/souligné/barré/lien) :
 * une image ne peut pas apparaître ailleurs dans la grammaire actuelle.
 */
fun collectImagePaths(blocks: List<Block>): Set<String> {
    val paths = mutableSetOf<String>()
    fun visitInlines(inlines: List<Inline>) {
        for (inline in inlines) {
            when (inline) {
                is Image -> paths.add(inline.path)
                is Bold -> visitInlines(inline.children)
                is Italic -> visitInlines(inline.children)
                is Underline -> visitInlines(inline.children)
                is Strike -> visitInlines(inline.children)
                is Link -> visitInlines(inline.label)
                else -> Unit
            }
        }
    }
    fun visitBlocks(blocks: List<Block>) {
        for (block in blocks) {
            when (block) {
                is Heading -> visitInlines(block.inlines)
                is Paragraph -> visitInlines(block.inlines)
                is ListNode -> block.items.forEach { visitInlines(it.inlines); visitBlocks(it.children) }
                is DefinitionList -> block.items.forEach { visitInlines(it.term); visitInlines(it.description) }
                is Table -> block.rows.forEach { row -> row.cells.forEach { visitInlines(it.inlines) } }
                else -> Unit
            }
        }
    }
    visitBlocks(blocks)
    return paths
}

/** Charge et affiche un bitmap SAF (hors thread principal) — voir [collectImagePaths]. */
@Composable
private fun PreviewImageView(uri: Uri, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var bitmap by remember(uri) { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(uri) {
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            }.getOrNull()?.asImageBitmap()
        }
    }
    bitmap?.let {
        ComposeImage(
            bitmap = it,
            contentDescription = null,
            modifier = modifier.fillMaxWidth(),
            contentScale = ContentScale.FillWidth,
        )
    }
}

/**
 * `Text` cliquable : suit un lien Zettelkasten si l'utilisateur tape sur le span annoté
 * [ZK_LINK_TAG].
 *
 * La couleur est résolue explicitement depuis [LocalContentColor] quand [style] n'en
 * spécifie pas : `ClickableText` est un composant *foundation*, pas Material3 — il
 * ignore `LocalContentColor` et rend une couleur non spécifiée en noir pur. Le
 * `CompositionLocalProvider` posé par [PreviewContent] ne suffisait donc pas : tout le
 * corps de note (paragraphes, listes, tableaux) restait noir quel que soit le thème de
 * l'éditeur (retour utilisateur) — seuls les titres (couleur explicite) et les puces de
 * liste (`Text` Material3) suivaient déjà le thème.
 */
@Composable
private fun InlineText(
    text: AnnotatedString,
    onOpenZkLink: (String) -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = TextStyle.Default,
) {
    val resolvedStyle = if (style.color.isSpecified) style else style.copy(color = LocalContentColor.current)
    ClickableText(
        text = text,
        modifier = modifier,
        style = resolvedStyle,
        onClick = { offset ->
            text.getStringAnnotations(ZK_LINK_TAG, offset, offset).firstOrNull()?.let { onOpenZkLink(it.item) }
        },
    )
}

@Composable
private fun BlockView(
    block: Block,
    colors: PreviewColors,
    depth: Int,
    onOpenZkLink: (String) -> Unit,
    resolvedImages: Map<String, Uri>,
) {
    when (block) {
        is Heading -> InlineText(
            text = buildInlineAnnotatedString(block.inlines, colors),
            onOpenZkLink = onOpenZkLink,
            style = TextStyle(
                fontSize = headingSizeSp(block.level),
                fontWeight = FontWeight.Bold,
                color = colors.heading,
            ),
            modifier = Modifier.padding(vertical = 8.dp),
        )
        // Paragraphe réduit à une seule image : rendu comme un vrai bitmap si résolu (voir
        // doc de classe), sinon espace réservé textuel comme le reste des cas.
        is Paragraph -> {
            val onlyImage = block.inlines.singleOrNull() as? Image
            val resolvedUri = onlyImage?.let { resolvedImages[it.path] }
            if (onlyImage != null && resolvedUri != null) {
                PreviewImageView(resolvedUri, modifier = Modifier.padding(vertical = 4.dp))
            } else {
                InlineText(
                    text = buildInlineAnnotatedString(block.inlines, colors),
                    onOpenZkLink = onOpenZkLink,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
        }
        is Comment -> Unit // jamais rendu
        is HorizontalRule -> HorizontalDivider(modifier = Modifier.padding(vertical = 12.dp))
        is CodeBlock -> CodeBlockView(block, colors)
        is ListNode -> ListNodeView(block, colors, depth, onOpenZkLink, resolvedImages)
        is DefinitionList -> DefinitionListView(block, colors, onOpenZkLink)
        is Table -> TableView(block, colors, onOpenZkLink)
    }
}

private fun headingSizeSp(level: Int) = when (level) {
    1 -> 26.sp
    2 -> 22.sp
    3 -> 19.sp
    4 -> 17.sp
    else -> 15.sp
}

@Composable
private fun ListNodeView(
    list: ListNode,
    colors: PreviewColors,
    depth: Int,
    onOpenZkLink: (String) -> Unit,
    resolvedImages: Map<String, Uri>,
) {
    Column(modifier = Modifier.padding(start = (depth * 16).dp)) {
        list.items.forEachIndexed { index, item ->
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 2.dp)) {
                val marker = if (list.ordered) "${index + 1}." else "•"
                Text(marker, modifier = Modifier.padding(end = 8.dp))
                Column {
                    InlineText(buildInlineAnnotatedString(item.inlines, colors), onOpenZkLink)
                    item.children.forEach { child -> BlockView(child, colors, depth + 1, onOpenZkLink, resolvedImages) }
                }
            }
        }
    }
}

@Composable
private fun DefinitionListView(list: DefinitionList, colors: PreviewColors, onOpenZkLink: (String) -> Unit) {
    Column {
        list.items.forEach { item ->
            InlineText(
                buildInlineAnnotatedString(item.term, colors),
                onOpenZkLink,
                style = TextStyle(fontWeight = FontWeight.Bold),
            )
            if (item.description.isNotEmpty()) {
                InlineText(
                    buildInlineAnnotatedString(item.description, colors),
                    onOpenZkLink,
                    modifier = Modifier.padding(start = 16.dp),
                )
            }
        }
    }
}

@Composable
private fun TableView(table: Table, colors: PreviewColors, onOpenZkLink: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().border(1.dp, colors.tableBorder).padding(vertical = 4.dp)) {
        table.rows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth()) {
                row.cells.forEach { cell ->
                    Box(modifier = Modifier.weight(1f).padding(6.dp)) {
                        InlineText(
                            buildInlineAnnotatedString(cell.inlines, colors),
                            onOpenZkLink,
                            style = TextStyle(fontWeight = if (row.isHeader) FontWeight.Bold else FontWeight.Normal),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeBlockView(code: CodeBlock, colors: PreviewColors) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.codeBackground)
            .padding(8.dp),
    ) {
        code.lines.forEach { line ->
            Text(line.ifEmpty { " " }, fontFamily = FontFamily.Monospace, fontSize = 13.sp)
        }
    }
}

private fun buildInlineAnnotatedString(inlines: List<Inline>, colors: PreviewColors): AnnotatedString =
    buildAnnotatedString { appendInlines(inlines, colors) }

private fun androidx.compose.ui.text.AnnotatedString.Builder.appendInlines(
    items: List<Inline>,
    colors: PreviewColors,
) {
    for (inline in items) {
        when (inline) {
            is T2tText -> append(inline.text)
            is Bold -> {
                pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                appendInlines(inline.children, colors)
                pop()
            }
            is Italic -> {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                appendInlines(inline.children, colors)
                pop()
            }
            is Underline -> {
                pushStyle(SpanStyle(textDecoration = TextDecoration.Underline))
                appendInlines(inline.children, colors)
                pop()
            }
            is Strike -> {
                pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                appendInlines(inline.children, colors)
                pop()
            }
            is Mono -> {
                pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = colors.codeBackground))
                append(inline.text)
                pop()
            }
            is RawInline -> append(inline.text)
            is TaggedInline -> append(inline.text)
            is Link -> {
                pushStyle(SpanStyle(color = colors.link, textDecoration = TextDecoration.Underline))
                appendInlines(inline.label, colors)
                pop()
            }
            is ZkLink -> {
                pushStringAnnotation(ZK_LINK_TAG, inline.zkId)
                pushStyle(SpanStyle(color = colors.link, textDecoration = TextDecoration.Underline))
                append(inline.target)
                pop()
                pop()
            }
            is Image -> {
                pushStyle(SpanStyle(fontStyle = FontStyle.Italic, color = colors.comment))
                append(String.format(colors.imagePlaceholderTemplate, inline.path))
                pop()
            }
        }
    }
}
