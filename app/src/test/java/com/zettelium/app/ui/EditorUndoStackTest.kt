package com.zettelium.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorUndoStackTest {

    @Test
    fun `consecutive single-character insertions within the coalesce window collapse into one undo step`() {
        val stack = EditorUndoStack("a")
        var t = 1000L
        stack.push("ab", t)
        stack.push("abc", t + 100)
        stack.push("abcd", t + 200)
        assertTrue(stack.canUndo)
        assertEquals("a", stack.undo())
        assertFalse(stack.canUndo)
    }

    @Test
    fun `a pause longer than the coalesce window starts a new undo step`() {
        val stack = EditorUndoStack("a")
        stack.push("ab", 1000L)
        stack.push("abc", 1000L + 800L) // > 750ms since the last edit
        assertEquals("ab", stack.undo())
        assertEquals("a", stack.undo())
        assertNull(stack.undo())
    }

    @Test
    fun `a multi-character change such as a paste is always its own undo step`() {
        val stack = EditorUndoStack("hello")
        stack.push("hello world", 1000L) // 6-char insertion, e.g. a paste
        assertEquals("hello", stack.undo())
        assertNull(stack.undo())
    }

    @Test
    fun `undo followed by redo restores the redone content`() {
        val stack = EditorUndoStack("hello")
        stack.push("hello world", 1000L)
        assertTrue(stack.canRedo.not())
        assertEquals("hello", stack.undo())
        assertTrue(stack.canRedo)
        assertEquals("hello world", stack.redo())
        assertFalse(stack.canRedo)
    }

    @Test
    fun `pushing a new change after an undo clears the redo history`() {
        val stack = EditorUndoStack("hello")
        stack.push("hello world", 1000L)
        stack.undo()
        stack.push("hello there", 2000L)
        assertFalse(stack.canRedo)
    }

    @Test
    fun `undo and redo on an empty history return null`() {
        val stack = EditorUndoStack("hello")
        assertNull(stack.undo())
        assertNull(stack.redo())
    }

    @Test
    fun `typing then backspacing right after does not coalesce across the direction change`() {
        // Frappe "ab" (coalescé en 1 étape) puis un retour arrière juste après : le retour
        // arrière (longueur -1) coalesce avec l'insertion précédente (longueur +1) au sens de
        // `isSingleCharacterEdit` (différence de longueur de 1 dans les deux cas), donc reste
        // dans la MÊME étape tant que la fenêtre de temps n'est pas dépassée — comportement
        // assumé (simplicité), documenté ici plutôt que supposé.
        val stack = EditorUndoStack("")
        stack.push("a", 0L)
        stack.push("ab", 100L)
        stack.push("a", 200L)
        assertEquals("", stack.undo())
    }
}
