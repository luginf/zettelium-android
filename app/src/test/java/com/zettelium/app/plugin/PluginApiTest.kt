package com.zettelium.app.plugin

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginApiTest {
    @Test
    fun `api level is read from the plugin header`() {
        assertEquals(1, PluginApi.required("var Plugin = { name: 'x' };"))
        assertEquals(7, PluginApi.required("var Plugin = {\n    version: \"2027-01-01\",\n    api: 7,\n};"))
        assertEquals(7, PluginApi.required("var Plugin = { api: 7, name: 'x' };"))
        assertEquals(1, PluginApi.required("// api: 9\nvar Plugin = { note: 'see api: 9' };"))
    }

    @Test
    fun `only levels above the current one need a newer app`() {
        assertFalse(PluginApi.needsNewerApp("var Plugin = { api: ${PluginApi.CURRENT} };"))
        assertTrue(PluginApi.needsNewerApp("var Plugin = { api: ${PluginApi.CURRENT + 1} };"))
    }
}
