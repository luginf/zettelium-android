package com.zettelium.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FolderCountsTest {
    @Test
    fun aggregatesSubfoldersIntoAncestorsPerRepository() {
        val counts = FolderCounts.aggregate(
            listOf(
                FolderCountRow(1, "", 1),
                FolderCountRow(1, "a", 1),
                FolderCountRow(1, "a/b", 2),
                FolderCountRow(2, "a", 5),
            ),
        )
        assertEquals(4, counts[1L to ""])
        assertEquals(3, counts[1L to "a"])
        assertEquals(2, counts[1L to "a/b"])
        assertEquals(5, counts[2L to ""])
        assertNull(counts[1L to "c"])
    }
}
