package com.zettelium.app.data.storage

import org.junit.Assert.assertEquals
import org.junit.Test

class TagExtractorTest {

    @Test
    fun `extracts simple inline tags`() {
        assertEquals(setOf("tag1", "tag2"), TagExtractor.extract("#tag1 in text with #tag2"))
    }

    @Test
    fun `does not extract markdown atx headings`() {
        assertEquals(emptySet<String>(), TagExtractor.extract("## Title\n### Another title"))
    }

    @Test
    fun `does not extract url anchors`() {
        assertEquals(emptySet<String>(), TagExtractor.extract("see http://example.com/page#section for details"))
    }

    @Test
    fun `extracts unicode and hyphenated tags`() {
        assertEquals(setOf("idée", "deep-work"), TagExtractor.extract("une #idée sur le #deep-work"))
    }

    @Test
    fun `deduplicates repeated tags`() {
        assertEquals(setOf("tag"), TagExtractor.extract("#tag appears #tag twice"))
    }

    @Test
    fun `tag at start of line is recognised`() {
        assertEquals(setOf("todo"), TagExtractor.extract("#todo finish the report"))
    }

    @Test
    fun `bare hash with no following word chars is not a tag`() {
        assertEquals(emptySet<String>(), TagExtractor.extract("just a # symbol"))
    }
}
