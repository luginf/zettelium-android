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
import com.zettelium.app.data.Repository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Même famille que `EditorScreenSemanticsTest` (round 48) : dump `SemanticsNode` de
 * `BrowserScreen`, pour l'inventaire d'UI comparable Android/desktop/web (demande explicite
 * de l'utilisateur, round "autres écrans").
 *
 * Contrairement à `EditorScreen` (qui lit un simple `file://` via `ContentResolver`),
 * `BrowserScreen` liste un dépôt via `DocumentFile.fromTreeUri` — une vraie autorisation
 * SAF (accordée par un geste utilisateur via le sélecteur de dossier) est nécessaire, ce
 * qu'un test ne peut pas obtenir par lui-même. Décision explicite de l'utilisateur : plutôt
 * qu'inventer un mécanisme de test fragile, ce test pointe vers un des VRAIS dépôts déjà
 * autorisés sur l'appareil (treeUri lu en lecture seule dans le `zettelium.db` réel avant ce
 * round, jamais modifié) — le dump reflète donc les VRAIS noms de fichiers de ce dépôt, pas
 * des données synthétiques. Aucune écriture, aucune suppression : `listChildren` seul.
 *
 * Le dépôt de test (id Room `AppDatabase.useInMemoryDatabaseForTests`) est un NOUVEL id en
 * mémoire pointant vers ce treeUri réel — la base réelle de l'utilisateur n'est jamais
 * touchée (voir la doc de classe d'`EditorScreenSemanticsTest` pour le garde-fou
 * `useInMemoryDatabaseForTests`, repris ici à l'identique).
 */
class BrowserScreenSemanticsTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test(timeout = 30_000)
    fun dumpBrowserScreenSemanticsTree() {
        val instrumentationContext = InstrumentationRegistry.getInstrumentation().targetContext
        val application = instrumentationContext.applicationContext as Application

        AppDatabase.useInMemoryDatabaseForTests(application)

        // treeUri réel du dépôt "gitnotes" de l'utilisateur, déjà autorisé sur cet appareil —
        // voir la doc de classe. Lecture seule (listChildren), jamais modifié par ce test.
        val realTreeUri = "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2Fgitnotes"

        val repositoryId = runBlocking {
            AppDatabase.getInstance(application).repositoryDao().insert(
                Repository(
                    treeUri = realTreeUri,
                    displayName = "gitnotes",
                ),
            )
        }

        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            BrowserScreen(
                repositoryId = repositoryId,
                application = application,
                onOpenNote = { _, _ -> },
                onSearch = {},
                onBack = {},
            )
        }
        repeat(5) { composeTestRule.mainClock.advanceTimeByFrame() }

        // Même sondage borné que `EditorScreenSemanticsTest` (round 48) plutôt que
        // `waitForIdle()` — le mécanisme d'"idle" de Compose/Espresso ne suit pas fiablement
        // une coroutine `Dispatchers.IO` lancée indépendamment de la composition (ici, le
        // scan SAF du dépôt dans `BrowserViewModel`).
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            val stillLoading = dumpSemanticsTree(composeTestRule.onRoot().fetchSemanticsNode()).contains("ProgressBarRangeInfo")
            if (!stillLoading) break
            Thread.sleep(200)
        }

        val root = composeTestRule.onRoot().fetchSemanticsNode()
        val dump = dumpSemanticsTree(root)
        val nodeCount = dump.lineSequence().count { it.isNotBlank() }

        dump.lines().forEachIndexed { i, line -> android.util.Log.i("UI_INVENTORY", "%04d %s".format(i, line)) }

        val outputDir = java.io.File(instrumentationContext.getExternalFilesDir(null), "ui-inventory").apply { mkdirs() }
        java.io.File(outputDir, "android-BrowserScreen.txt").writeText(dump, Charsets.UTF_8)

        assertTrue("l'arbre de sémantique de BrowserScreen ne devrait jamais être (quasi) vide", nodeCount > 5)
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
