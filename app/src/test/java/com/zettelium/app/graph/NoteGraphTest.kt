package com.zettelium.app.graph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteGraphTest {
    private fun note(n: Int) = NoteRef("uri$n", "n$n.txt", "Note $n", "id2026010${n}x000000")
    private fun link(from: Int, to: Int) = LinkRef("uri$from", "id2026010${to}x000000")

    // 1 -> 2 -> 3 -> 4, et 5 isolée
    private val graph = NoteGraph.build((1..5).map(::note), listOf(link(1, 2), link(2, 3), link(3, 4)))

    @Test fun `build resolves links to notes and keeps all notes as nodes`() {
        assertEquals(5, graph.nodes.size)
        assertEquals(listOf(GraphEdge("uri1", "uri2"), GraphEdge("uri2", "uri3"), GraphEdge("uri3", "uri4")), graph.edges)
    }

    @Test fun `broken link becomes a ghost node`() {
        val g = NoteGraph.build(listOf(note(1)), listOf(LinkRef("uri1", "id99999999x999999")))
        val ghost = g.nodes.getValue("ghost:id99999999x999999")
        assertTrue(ghost.isGhost)
        assertEquals(1, g.edges.size)
    }

    @Test fun `self links and duplicate links are ignored`() {
        val g = NoteGraph.build(listOf(note(1), note(2)), listOf(link(1, 1), link(1, 2), link(1, 2)))
        assertEquals(1, g.edges.size)
    }

    @Test fun `links from unknown notes are ignored`() {
        val g = NoteGraph.build(listOf(note(1)), listOf(LinkRef("inconnue", "id20260101x000000")))
        assertTrue(g.edges.isEmpty())
    }

    @Test fun `neighborhood follows links in both directions up to depth`() {
        val n1 = graph.neighborhood("uri2", 1)
        assertEquals(setOf("uri1", "uri2", "uri3"), n1.nodes.keys)
        assertEquals(2, n1.edges.size)
        assertEquals(setOf("uri1", "uri2", "uri3", "uri4"), graph.neighborhood("uri2", 2).nodes.keys)
        assertFalse(graph.neighborhood("uri2", 3).contains("uri5"))
    }

    @Test fun `neighborhood of an unknown note is empty`() {
        assertTrue(graph.neighborhood("nope", 2).nodes.isEmpty())
    }

    @Test fun `tree lists each note once with its minimal depth, cycles cut`() {
        val cyc = NoteGraph.build((1..3).map(::note), listOf(link(1, 2), link(2, 3), link(3, 1)))
        val rows = cyc.tree("uri1", 3)
        assertEquals(3, rows.size)
        assertEquals(listOf(0, 1, 1), rows.map { it.depth })
    }

    @Test fun `tree is in preorder and respects max depth`() {
        val rows = graph.tree("uri2", 1)
        assertEquals(listOf("uri2", "uri1", "uri3"), rows.map { it.node.key })
        assertEquals(listOf(0, 1, 1), rows.map { it.depth })
    }

    @Test fun `layout is deterministic, finite and keeps the center at the origin`() {
        val edges = listOf(0 to 1, 0 to 2, 1 to 3)
        val a = GraphLayout.layout(4, edges)
        val b = GraphLayout.layout(4, edges)
        assertTrue(a.contentEquals(b))
        assertTrue(a.all { it.isFinite() })
        assertEquals(0f, a[0]); assertEquals(0f, a[1])
    }

    @Test fun `layout separates nodes`() {
        val p = GraphLayout.layout(3, listOf(0 to 1, 0 to 2))
        val d = Math.hypot((p[2] - p[4]).toDouble(), (p[3] - p[5]).toDouble())
        assertTrue(d > 0.3)
    }
}
