package com.zettelium.app.ui

import android.app.Application
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zettelium.app.R
import com.zettelium.app.data.AppDatabase
import com.zettelium.app.graph.GraphLayout
import com.zettelium.app.graph.NoteGraph
import com.zettelium.app.graph.NoteRef
import com.zettelium.app.graph.LinkRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot

private enum class GraphMode { GRAPH, TREE }

/**
 * Graphe local des liens `[[cible|id]]` autour d'une note : voisins à 1-3 liens, en graphe
 * (zoom/déplacement, tap = ouvrir, appui long = recentrer) ou en arbre indenté.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GraphScreen(
    repositoryId: Long,
    centerDocumentUri: String,
    application: Application,
    onOpenNote: (Uri, String) -> Unit,
    onBack: () -> Unit,
) {
    var graph by remember { mutableStateOf<NoteGraph?>(null) }
    LaunchedEffect(repositoryId) {
        graph = withContext(Dispatchers.IO) {
            val db = AppDatabase.getInstance(application)
            val notes = db.noteDao().getAllForRepository(repositoryId)
                .map { NoteRef(it.documentUri, it.fileName, it.title, it.zkId) }
            val links = db.linkDao().edgesForRepository(repositoryId).map { LinkRef(it.fromDocumentUri, it.toZkId) }
            NoteGraph.build(notes, links)
        }
    }
    var center by remember { mutableStateOf(centerDocumentUri) }
    var depth by remember { mutableIntStateOf(2) }
    var mode by remember { mutableStateOf(GraphMode.GRAPH) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.graph_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.graph_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(mode == GraphMode.GRAPH, { mode = GraphMode.GRAPH }, { Text(stringResource(R.string.graph_mode_graph)) })
                FilterChip(mode == GraphMode.TREE, { mode = GraphMode.TREE }, { Text(stringResource(R.string.graph_mode_tree)) })
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.graph_depth), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(end = 4.dp))
                for (d in 1..3) FilterChip(depth == d, { depth = d }, { Text("$d") })
            }
            val g = graph
            when {
                g == null -> Unit
                !g.contains(center) -> Text(stringResource(R.string.graph_unindexed), Modifier.padding(16.dp))
                else -> {
                    val sub = remember(g, center, depth) { g.neighborhood(center, depth) }
                    if (sub.nodes.size <= 1) {
                        Text(stringResource(R.string.graph_no_links), Modifier.padding(16.dp))
                    } else if (mode == GraphMode.GRAPH) {
                        GraphCanvas(sub, center, onOpen = { key ->
                            sub.nodes[key]?.takeIf { !it.isGhost }?.let { onOpenNote(Uri.parse(it.key), it.fileName ?: it.title) }
                        }, onRecenter = { key -> if (sub.nodes[key]?.isGhost == false) center = key })
                    } else {
                        val rows = remember(sub, center, depth) { sub.tree(center, depth) }
                        LazyColumn(Modifier.fillMaxSize()) {
                            items(rows, key = { it.node.key }) { row ->
                                val n = row.node
                                Text(
                                    text = (if (row.depth > 0) "└ " else "") + n.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontStyle = if (n.isGhost) FontStyle.Italic else FontStyle.Normal,
                                    color = if (n.isGhost) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                        .clickable(enabled = !n.isGhost) { onOpenNote(Uri.parse(n.key), n.fileName ?: n.title) }
                                        .padding(start = (16 + row.depth * 20).dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GraphCanvas(
    graph: NoteGraph,
    center: String,
    onOpen: (String) -> Unit,
    onRecenter: (String) -> Unit,
) {
    // Centre en premier : GraphLayout le fixe à l'origine.
    val keys = remember(graph, center) { listOf(center) + graph.nodes.keys.filter { it != center } }
    var positions by remember(graph, center) { mutableStateOf<FloatArray?>(null) }
    LaunchedEffect(graph, center) {
        positions = withContext(Dispatchers.Default) {
            val index = keys.withIndex().associate { it.value to it.index }
            val edges = graph.edges.mapNotNull { e ->
                val a = index[e.from]; val b = index[e.to]
                if (a != null && b != null) a to b else null
            }
            GraphLayout.layout(keys.size, edges)
        }
    }
    var scale by remember(center) { mutableFloatStateOf(1f) }
    var pan by remember(center) { mutableStateOf(Offset.Zero) }
    val colors = MaterialTheme.colorScheme
    val unitPx = with(androidx.compose.ui.platform.LocalDensity.current) { 120.dp.toPx() }
    val nodeR = with(androidx.compose.ui.platform.LocalDensity.current) { 10.dp.toPx() }
    val textPx = with(androidx.compose.ui.platform.LocalDensity.current) { 12.dp.toPx() }
    val paint = remember(textPx, colors.onSurface) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = textPx; color = colors.onSurface.toArgb()
            textAlign = android.graphics.Paint.Align.CENTER
        }
    }
    Box(Modifier.fillMaxSize()) {
        val pos = positions
        Canvas(
            Modifier.fillMaxSize()
                .pointerInput(pos) {
                    detectTransformGestures { centroid, drag, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(0.3f, 4f)
                        // Zoom autour du point pincé, plus déplacement.
                        pan = (pan + drag - centroid) * (newScale / scale) + centroid
                        scale = newScale
                    }
                }
                .pointerInput(pos) {
                    fun hit(p: Offset): String? {
                        pos ?: return null
                        val o = Offset(size.width / 2f, size.height / 2f) + pan
                        var best: String? = null; var bestD = (nodeR * 2.2f)
                        for ((i, k) in keys.withIndex()) {
                            val c = o + Offset(pos[2 * i], pos[2 * i + 1]) * (unitPx * scale)
                            val d = hypot(c.x - p.x, c.y - p.y)
                            if (d < bestD) { bestD = d; best = k }
                        }
                        return best
                    }
                    detectTapGestures(onTap = { hit(it)?.let(onOpen) }, onLongPress = { hit(it)?.let(onRecenter) })
                },
        ) {
            if (pos == null) return@Canvas
            val o = Offset(size.width / 2f, size.height / 2f) + pan
            fun at(i: Int) = o + Offset(pos[2 * i], pos[2 * i + 1]) * (unitPx * scale)
            val index = keys.withIndex().associate { it.value to it.index }
            for (e in graph.edges) {
                val a = index[e.from] ?: continue; val b = index[e.to] ?: continue
                val pa = at(a); val pb = at(b)
                drawLine(colors.outline, pa, pb, strokeWidth = 1.5f)
                // Pointe de flèche côté cible.
                val dx = pb.x - pa.x; val dy = pb.y - pa.y; val len = hypot(dx, dy).coerceAtLeast(1f)
                val ux = dx / len; val uy = dy / len
                val tip = Offset(pb.x - ux * nodeR, pb.y - uy * nodeR)
                val l = Offset(tip.x - ux * 9f + uy * 5f, tip.y - uy * 9f - ux * 5f)
                val r = Offset(tip.x - ux * 9f - uy * 5f, tip.y - uy * 9f + ux * 5f)
                drawLine(colors.outline, tip, l, strokeWidth = 1.5f); drawLine(colors.outline, tip, r, strokeWidth = 1.5f)
            }
            for ((i, k) in keys.withIndex()) {
                val node = graph.nodes.getValue(k)
                val c = at(i)
                if (node.isGhost) {
                    drawCircle(colors.error, nodeR, c, style = Stroke(2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))))
                } else {
                    drawCircle(if (i == 0) colors.primary else colors.secondary, if (i == 0) nodeR * 1.5f else nodeR, c)
                }
                val label = node.title.let { if (it.length > 22) it.take(21) + "…" else it }
                drawContext.canvas.nativeCanvas.drawText(label, c.x, c.y + nodeR * 2.4f, paint)
            }
        }
    }
}

