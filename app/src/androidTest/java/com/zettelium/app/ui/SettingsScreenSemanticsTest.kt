package com.zettelium.app.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.AccessibilityAction
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.AnnotatedString
import androidx.test.platform.app.InstrumentationRegistry
import com.zettelium.app.data.AppDatabase
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Même famille que `EditorScreenSemanticsTest` (round 48) : dump `SemanticsNode` de
 * `SettingsScreen`, pour l'inventaire d'UI comparable Android/desktop/web (demande explicite
 * de l'utilisateur, round "autres écrans"). `AppSettings.getInstance` lit les VRAIES
 * `SharedPreferences` de l'appli installée sur l'appareil — jamais écrit ici (aucun setter
 * appelé), donc sans risque pour les réglages réels de l'utilisateur, contrairement à
 * `AppDatabase` qui doit être basculée en mémoire par précaution (même geste que
 * `EditorScreenSemanticsTest`, `AppSettings` y fait référence en interne).
 */
class SettingsScreenSemanticsTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test(timeout = 30_000)
    fun dumpSettingsScreenSemanticsTree() {
        val instrumentationContext = InstrumentationRegistry.getInstrumentation().targetContext
        val application = instrumentationContext.applicationContext as Application

        AppDatabase.useInMemoryDatabaseForTests(application)

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            SettingsScreen(application = application, onBack = {}, onNavigateToEditorThemes = {})
        }
        repeat(5) { composeTestRule.mainClock.advanceTimeByFrame() }

        val root = composeTestRule.onRoot().fetchSemanticsNode()
        val dump = dumpSemanticsTree(root)
        val nodeCount = dump.lineSequence().count { it.isNotBlank() }

        dump.lines().forEachIndexed { i, line -> android.util.Log.i("UI_INVENTORY", "%04d %s".format(i, line)) }

        val outputDir = java.io.File(instrumentationContext.getExternalFilesDir(null), "ui-inventory").apply { mkdirs() }
        java.io.File(outputDir, "android-SettingsScreen.txt").writeText(dump, Charsets.UTF_8)

        assertTrue("l'arbre de sémantique de SettingsScreen ne devrait jamais être (quasi) vide", nodeCount > 5)
    }
}

// Dupliqué depuis `EditorScreenSemanticsTest` (fonctions top-level `private`, donc non
// partageables entre fichiers de test sans extraction).
private fun dumpSemanticsTree(root: SemanticsNode): String {
    val sb = StringBuilder()
    appendSemanticsNode(root, "", sb)
    return sb.toString()
}

private fun appendSemanticsNode(node: SemanticsNode, indent: String, sb: StringBuilder) {
    val props = node.config.joinToString(", ") { (key, value) ->
        val rendered = when (value) {
            is AccessibilityAction<*> -> "<action${value.label?.let { label -> ": $label" } ?: ""}>"
            is AnnotatedString -> "\"${value.text}\""
            else -> value.toString().let { if (it.length > 60) it.take(60) + "…" else it }
        }
        "${key.name}=$rendered"
    }
    sb.appendLine("$indent- [${node.id}] $props")
    node.children.forEach { appendSemanticsNode(it, "$indent  ", sb) }
}
