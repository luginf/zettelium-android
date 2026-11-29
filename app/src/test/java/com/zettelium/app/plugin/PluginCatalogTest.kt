package com.zettelium.app.plugin

import org.junit.Assert.assertEquals
import org.junit.Test

class PluginCatalogTest {
    @Test
    fun keepsOnlyScriptsFromTheOfficialRepository() {
        val base = "https://raw.githubusercontent.com/luginf/zettelium-plugins/main/plugins/"
        val listing = """[{"name":"a.js","download_url":"${base}a.js"},
            {"name":"README.md","download_url": "${base}README.md"},
            {"name":"sub","download_url":null},
            {"name":"x.js","download_url":"https://example.org/x.js"}]"""
        assertEquals(listOf("${base}a.js"), PluginCatalog.scriptUrls(listing))
    }
}
