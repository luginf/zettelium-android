package com.zettelium.app.plugin

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

class PluginVersionTest {
    private fun src(version: String?, body: String = "x") =
        "var Plugin = {\n" + (version?.let { "    version: \"$it\",\n" } ?: "") + "    action: function () { return '$body'; }\n};\n"

    @Test fun `reads the date`() {
        assertEquals("2026-12-03", PluginVersion.read(src("2026-12-03")))
        assertEquals("2026-12-03", PluginVersion.read("var Plugin = { version:'2026-12-03' }"))
        assertNull(PluginVersion.read(src(null)))
        assertNull(PluginVersion.read("var Plugin = { version: \"1.2\" }"))
    }

    @Test fun `same file is up to date`() {
        assertFalse(PluginVersion.updateAvailable(src("2026-12-03"), src("2026-12-03")))
        assertFalse(PluginVersion.updateAvailable(src("2026-12-03").replace("\n", "\r\n"), src("2026-12-03")))
    }

    @Test fun `newer date online`() {
        assertTrue(PluginVersion.updateAvailable(src("2026-11-28"), src("2026-12-03", "y")))
    }

    @Test fun `local edit with same or newer date is kept`() {
        assertFalse(PluginVersion.updateAvailable(src("2026-12-03", "edited"), src("2026-12-03")))
        assertFalse(PluginVersion.updateAvailable(src("2026-12-04"), src("2026-12-03", "y")))
    }

    @Test fun `missing date falls back to content`() {
        assertTrue(PluginVersion.updateAvailable(src(null), src("2026-12-03")))
        assertTrue(PluginVersion.updateAvailable(src("2026-12-03"), src(null, "y")))
    }
}
