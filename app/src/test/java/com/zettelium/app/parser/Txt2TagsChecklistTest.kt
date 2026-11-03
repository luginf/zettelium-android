package com.zettelium.app.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Txt2TagsChecklistTest {

    @Test
    fun `parseCheckbox recognizes an unchecked box and strips the marker`() {
        val result = Txt2TagsChecklist.parseCheckbox("[ ] acheter du pain")
        assertEquals(false to "acheter du pain", result)
    }

    @Test
    fun `parseCheckbox recognizes a checked box, case-insensitive`() {
        assertEquals(true to "fait", Txt2TagsChecklist.parseCheckbox("[x] fait"))
        assertEquals(true to "fait", Txt2TagsChecklist.parseCheckbox("[X] fait"))
    }

    @Test
    fun `parseCheckbox recognizes an empty-bracket unchecked box, no space required`() {
        assertEquals(false to "acheter du pain", Txt2TagsChecklist.parseCheckbox("[] acheter du pain"))
    }

    @Test
    fun `toggle also flips an empty-bracket unchecked box`() {
        assertEquals("- [x] tâche", Txt2TagsChecklist.toggle("- [] tâche", 0))
    }

    @Test
    fun `parseCheckbox returns null for plain list text`() {
        assertNull(Txt2TagsChecklist.parseCheckbox("pas une case à cocher"))
    }

    @Test
    fun `parseCheckbox returns null when the marker is not at the very start`() {
        assertNull(Txt2TagsChecklist.parseCheckbox("texte [ ] pas au début"))
    }

    @Test
    fun `parseCheckbox tolerates an empty label`() {
        assertEquals(false to "", Txt2TagsChecklist.parseCheckbox("[ ]"))
    }

    @Test
    fun `toggle flips an unchecked box to checked`() {
        val source = "- [ ] tâche"
        assertEquals("- [x] tâche", Txt2TagsChecklist.toggle(source, 0))
    }

    @Test
    fun `toggle flips a checked box back to unchecked`() {
        val source = "- [x] tâche"
        assertEquals("- [ ] tâche", Txt2TagsChecklist.toggle(source, 0))
    }

    @Test
    fun `toggle only touches the targeted index, in document order`() {
        val source = "- [ ] un\n- [ ] deux\n- [x] trois"
        assertEquals("- [ ] un\n- [x] deux\n- [x] trois", Txt2TagsChecklist.toggle(source, 1))
    }

    @Test
    fun `toggle finds checkboxes inside nested lists in source order`() {
        val source = "- [ ] parent\n  - [ ] enfant\n- [ ] suivant"
        assertEquals("- [ ] parent\n  - [x] enfant\n- [ ] suivant", Txt2TagsChecklist.toggle(source, 1))
        assertEquals("- [ ] parent\n  - [ ] enfant\n- [x] suivant", Txt2TagsChecklist.toggle(source, 2))
    }

    @Test
    fun `toggle ignores ordered list items`() {
        val source = "+ [ ] pas une vraie case (liste numérotée)"
        assertNull(Txt2TagsChecklist.toggle(source, 0))
    }

    @Test
    fun `toggle returns null for an out-of-range index`() {
        assertNull(Txt2TagsChecklist.toggle("- [ ] seule case", 1))
    }

    @Test
    fun `assignIndices numbers checkbox items in document order, skipping ordered lists`() {
        val source = "- [ ] un\n+ [ ] pas une case (liste numérotée)\n  - [ ] enfant imbriqué\n- texte normal\n- [x] deux"
        val blocks = Txt2TagsParser.parse(source)
        val indices = Txt2TagsChecklist.assignIndices(blocks)
        assertEquals(setOf(0, 1, 2), indices.values.toSet())
        assertEquals(3, indices.size)
    }

    @Test
    fun `assignIndices matches toggle's document order end to end`() {
        val source = "- [ ] un\n- [ ] deux\n  - [x] enfant"
        val blocks = Txt2TagsParser.parse(source)
        val indices = Txt2TagsChecklist.assignIndices(blocks)
        val listNode = blocks[0] as ListNode
        val childList = listNode.items[1].children[0] as ListNode
        assertEquals(0, indices[listNode.items[0]])
        assertEquals(1, indices[listNode.items[1]])
        assertEquals(2, indices[childList.items[0]])
        assertEquals("- [ ] un\n- [ ] deux\n  - [ ] enfant", Txt2TagsChecklist.toggle(source, 2))
    }
}
