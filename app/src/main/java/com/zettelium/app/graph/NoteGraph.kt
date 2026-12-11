package com.zettelium.app.graph

import java.util.Random
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Note vue par le graphe : volontairement indépendante de Room pour rester testable en JVM pur. */
data class NoteRef(val documentUri: String, val fileName: String, val title: String, val zkId: String?)

/** Lien `[[cible|zkId]]` : note source (par URI) et ID visé. */
data class LinkRef(val fromDocumentUri: String, val toZkId: String)

/**
 * [key] = `documentUri` pour une vraie note, `ghost:<zkId>` pour un lien cassé (ID sans note).
 */
data class GraphNode(val key: String, val title: String, val fileName: String?, val isGhost: Boolean)

data class GraphEdge(val from: String, val to: String)

/** Ligne de la vue arbre : [depth] 0 = note centrale. */
data class TreeRow(val node: GraphNode, val depth: Int)

/**
 * Graphe des liens Zettelkasten d'un dépôt. Les liens sont orientés (source vers cible) mais
 * le voisinage et l'arbre les traitent comme non orientés : on veut voir aussi bien les notes
 * vers lesquelles on pointe que celles qui pointent vers nous.
 */
class NoteGraph(val nodes: Map<String, GraphNode>, val edges: List<GraphEdge>) {

    private val adjacency: Map<String, List<String>> by lazy {
        val m = HashMap<String, MutableSet<String>>()
        for (e in edges) {
            m.getOrPut(e.from) { LinkedHashSet() }.add(e.to)
            m.getOrPut(e.to) { LinkedHashSet() }.add(e.from)
        }
        m.mapValues { (_, v) -> v.sortedBy { nodes[it]?.title?.lowercase() ?: it } }
    }

    fun contains(key: String) = key in nodes

    /** Distance (en nombre de liens) de chaque nœud à [center], limitée à [depth]. */
    private fun distances(center: String, depth: Int): Map<String, Int> {
        val dist = LinkedHashMap<String, Int>()
        if (center !in nodes) return dist
        dist[center] = 0
        val queue = ArrayDeque<String>().apply { add(center) }
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            val d = dist.getValue(cur)
            if (d >= depth) continue
            for (n in adjacency[cur].orEmpty()) {
                if (n !in dist) { dist[n] = d + 1; queue.add(n) }
            }
        }
        return dist
    }

    /** Sous-graphe des nœuds à au plus [depth] liens de [center] (arêtes entre eux conservées). */
    fun neighborhood(center: String, depth: Int): NoteGraph {
        val keep = distances(center, depth).keys
        return NoteGraph(
            nodes = nodes.filterKeys { it in keep },
            edges = edges.filter { it.from in keep && it.to in keep },
        )
    }

    /**
     * Arbre couvrant en largeur depuis [center], émis en ordre préfixe (parent avant enfants,
     * enfants triés par titre). Chaque note n'y apparaît qu'une fois, à sa profondeur minimale,
     * ce qui coupe les cycles.
     */
    fun tree(center: String, maxDepth: Int): List<TreeRow> {
        val dist = distances(center, maxDepth)
        if (dist.isEmpty()) return emptyList()
        val children = HashMap<String, MutableList<String>>()
        for ((k, d) in dist) {
            if (d == 0) continue
            val parent = adjacency[k].orEmpty().firstOrNull { dist[it] == d - 1 } ?: continue
            children.getOrPut(parent) { ArrayList() }.add(k)
        }
        val rows = ArrayList<TreeRow>()
        fun walk(k: String, d: Int) {
            rows += TreeRow(nodes.getValue(k), d)
            children[k].orEmpty().sortedBy { nodes.getValue(it).title.lowercase() }.forEach { walk(it, d + 1) }
        }
        walk(center, 0)
        return rows
    }

    companion object {
        const val GHOST_PREFIX = "ghost:"

        fun build(notes: List<NoteRef>, links: List<LinkRef>): NoteGraph {
            val byUri = notes.associateBy { it.documentUri }
            val byZkId = HashMap<String, NoteRef>()
            for (n in notes) n.zkId?.let { byZkId.putIfAbsent(it, n) }
            val nodes = LinkedHashMap<String, GraphNode>()
            for (n in notes) nodes[n.documentUri] = GraphNode(n.documentUri, n.title.ifBlank { n.fileName }, n.fileName, false)
            val seen = HashSet<Pair<String, String>>()
            val edges = ArrayList<GraphEdge>()
            for (l in links) {
                if (l.fromDocumentUri !in byUri) continue
                val target = byZkId[l.toZkId]?.documentUri ?: (GHOST_PREFIX + l.toZkId).also {
                    nodes.putIfAbsent(it, GraphNode(it, l.toZkId, null, true))
                }
                if (target == l.fromDocumentUri) continue
                if (seen.add(l.fromDocumentUri to target)) edges += GraphEdge(l.fromDocumentUri, target)
            }
            return NoteGraph(nodes, edges)
        }
    }
}

/** Placement par forces (Fruchterman-Reingold), déterministe. Le nœud 0 reste fixé à l'origine. */
object GraphLayout {
    /** Retourne `[x0, y0, x1, y1, ...]` en unités abstraites (longueur d'arête idéale = 1). */
    fun layout(count: Int, edges: List<Pair<Int, Int>>, iterations: Int = 250): FloatArray {
        val pos = FloatArray(count * 2)
        if (count <= 1) return pos
        val rnd = Random(42)
        val radius = sqrt(count.toFloat())
        for (i in 1 until count) {
            val a = (2.0 * Math.PI * i / (count - 1)).toFloat() + rnd.nextFloat() * 0.3f
            val r = radius * (0.5f + rnd.nextFloat() * 0.5f)
            pos[2 * i] = cos(a) * r
            pos[2 * i + 1] = sin(a) * r
        }
        val disp = FloatArray(count * 2)
        var temp = radius * 0.5f
        val cool = temp / (iterations + 1)
        repeat(iterations) {
            disp.fill(0f)
            for (i in 0 until count) for (j in i + 1 until count) {
                var dx = pos[2 * i] - pos[2 * j]
                var dy = pos[2 * i + 1] - pos[2 * j + 1]
                var d2 = dx * dx + dy * dy
                if (d2 < 1e-4f) { dx = rnd.nextFloat() - 0.5f; dy = rnd.nextFloat() - 0.5f; d2 = dx * dx + dy * dy + 1e-4f }
                val f = 1f / d2 // k^2 / d, projeté sur le vecteur unitaire
                disp[2 * i] += dx * f; disp[2 * i + 1] += dy * f
                disp[2 * j] -= dx * f; disp[2 * j + 1] -= dy * f
            }
            for ((a, b) in edges) {
                val dx = pos[2 * a] - pos[2 * b]
                val dy = pos[2 * a + 1] - pos[2 * b + 1]
                val d = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-3f)
                val f = d // d^2 / k, projeté sur le vecteur unitaire
                disp[2 * a] -= dx / d * f; disp[2 * a + 1] -= dy / d * f
                disp[2 * b] += dx / d * f; disp[2 * b + 1] += dy / d * f
            }
            for (i in 1 until count) {
                val dx = disp[2 * i]; val dy = disp[2 * i + 1]
                val d = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-6f)
                val step = minOf(d, temp)
                pos[2 * i] += dx / d * step
                pos[2 * i + 1] += dy / d * step
            }
            temp -= cool
        }
        return pos
    }
}
