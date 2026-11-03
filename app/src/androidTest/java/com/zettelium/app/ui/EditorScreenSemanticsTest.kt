package com.zettelium.app.ui

import android.app.Application
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.AccessibilityAction
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasText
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
import java.io.File

/**
 * Premier test INSTRUMENTÉ de ce projet (nécessite un appareil/émulateur réel — jamais
 * vérifiable dans l'environnement de développement habituel de ce projet, voir CLAUDE.md ;
 * exécuté ici sur un vrai téléphone connecté). Pilote d'un inventaire d'UI comparable
 * Android/desktop/web (demande explicite de l'utilisateur) : dump de l'arbre
 * `SemanticsNode` de Compose — même mécanisme et même format de sortie que
 * `EditorScreenSemanticsTest` côté `zettelium-desktop` (même nom de classe/fichier,
 * délibérément, pour qu'un futur diff inter-plateformes retrouve facilement les deux).
 *
 * Un test instrumenté tourne DANS LE MÊME PROCESS que l'appli réellement installée sur
 * l'appareil — sur le téléphone de l'utilisateur, `com.zettelium.app` est installé depuis
 * le 2026-07-10 avec probablement de VRAIS dépôts/notes. Deux précautions non négociables,
 * jamais touché aux vraies données de l'utilisateur :
 * 1. [AppDatabase.useInMemoryDatabaseForTests] AVANT tout accès — sans ça, `AppDatabase
 *    .getInstance` figerait le singleton sur le vrai fichier `zettelium.db` de l'utilisateur.
 * 2. Le document de test est écrit dans le `cacheDir` de l'instrumentation (jamais un
 *    dossier SAF réel) et lu via une URI `file://` — `SafRepositoryAccess.readDocument`
 *    utilise `ContentResolver.openInputStream`, qui gère nativement ce schéma sans avoir
 *    besoin d'un vrai arbre de document SAF pour une simple lecture.
 *
 * Même piège que côté desktop (voir son `EditorScreenSemanticsTest`, round 8/8bis) : PAS de
 * `waitForIdle()` — le curseur clignotant du champ d'édition reprogramme indéfiniment son
 * propre effet, `waitForIdle()` n'atteint donc jamais un état "inactif". `autoAdvance =
 * false` + quelques frames manuelles suffisent, la sémantique est déjà stable bien avant.
 */
class EditorScreenSemanticsTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test(timeout = 30_000)
    fun dumpEditorScreenSemanticsTree() {
        val instrumentationContext = InstrumentationRegistry.getInstrumentation().targetContext
        val application = instrumentationContext.applicationContext as Application

        // Bascule vers une base en mémoire AVANT tout accès à AppDatabase.getInstance —
        // voir la doc de classe, non négociable.
        AppDatabase.useInMemoryDatabaseForTests(application)

        val noteContent = """
            = Titre =
            Un paragraphe avec **gras** et //italique//.

            == Sous-titre ==
            - [ ] Une case à cocher
            - Un item de liste
        """.trimIndent()
        val noteFile = File(instrumentationContext.cacheDir, "ui-inventory-note.txt").apply {
            writeText(noteContent, Charsets.UTF_8)
        }
        val documentUri: Uri = Uri.fromFile(noteFile)

        val repositoryId = runBlocking {
            AppDatabase.getInstance(application).repositoryDao().insert(
                Repository(
                    treeUri = "content://ui-inventory-pilote/tree/inutilisé",
                    displayName = "repo-pilote",
                ),
            )
        }

        composeTestRule.setContent {
            EditorScreen(
                repositoryId = repositoryId,
                documentUri = documentUri,
                documentName = noteFile.name,
                application = application,
                onBack = {},
                onOpenNote = { _, _ -> },
                onOpenNoteInNewTab = { _, _ -> },
                onSwitchTab = {},
                onCloseTab = {},
                onOpenSettings = {},
                onOpenTagSearch = {},
            )
        }
        // Ni `mainClock.autoAdvance = false` (testé : bloque aussi la coroutine
        // `Dispatchers.IO` de `EditorViewModel.init`, jamais rendue au thread principal —
        // `ProgressBarRangeInfo` encore présent 5s plus tard) NI `waitForIdle()`/`waitUntil`
        // seuls (testé : reviennent AVANT que le résultat de cette coroutine d'arrière-plan
        // soit visible dans l'arbre de sémantique — le mécanisme d'"idle" de Compose/Espresso
        // ne semble pas suivre une coroutine lancée par le ViewModel indépendamment de la
        // composition). Sondage direct et borné à la place : interroge l'arbre RÉEL en
        // boucle avec un vrai `Thread.sleep` (thread de test, jamais le thread principal),
        // sans dépendre d'aucun mécanisme de synchronisation Compose/Espresso.
        //
        // N'attend PAS l'apparition du texte de la note ("Titre") dans l'arbre — diagnostiqué
        // (log temporaire direct sur `EditorViewModel.state`, retiré après coup) : l'état
        // passe bien à `Loaded` avec le BON contenu, mais ce contenu ne traverse jamais
        // l'arbre `SemanticsNode` de Compose. Cause structurelle, pas un bug de ce test :
        // l'éditeur Android (contrairement à desktop) utilise une VRAIE vue Android
        // (`FlingEditText`, un `EditText` enveloppé via `AndroidView`, voir `EditorScreen.kt`
        // plus bas), pas un `BasicTextField` Compose pur — son contenu texte n'est pas
        // exposé par cette API sans un pont d'accessibilité supplémentaire, hors périmètre
        // de ce pilote. Attend l'absence de `ProgressBarRangeInfo` à la place (signal
        // atteignable : confirme la sortie de l'état "Chargement", capture donc bien la
        // barre d'appli/TOC/backlinks une fois calculés).
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            val stillLoading = dumpSemanticsTree(composeTestRule.onRoot().fetchSemanticsNode()).contains("ProgressBarRangeInfo")
            if (!stillLoading) break
            Thread.sleep(200)
        }

        val root = composeTestRule.onRoot().fetchSemanticsNode()
        val dump = dumpSemanticsTree(root)
        val nodeCount = dump.lineSequence().count { it.isNotBlank() }

        // Doublage vers Logcat (survit à une désinstallation de l'appli après le test,
        // contrairement au fichier écrit plus bas — constaté round X : `connectedDebugAndroidTest`
        // a désinstallé l'appli juste après un premier essai réussi, effaçant le fichier avec).
        dump.lines().forEachIndexed { i, line -> android.util.Log.i("UI_INVENTORY", "%04d %s".format(i, line)) }

        // Écrit dans le stockage externe spécifique à l'appli (pas de permission requise,
        // API 26+) — récupérable ensuite via `adb pull`, même esprit que le fichier produit
        // côté desktop (`app/build/ui-inventory/desktop-EditorScreen.txt`).
        val outputDir = File(instrumentationContext.getExternalFilesDir(null), "ui-inventory").apply { mkdirs() }
        File(outputDir, "android-EditorScreen.txt").writeText(dump, Charsets.UTF_8)

        assertTrue("l'arbre de sémantique de EditorScreen ne devrait jamais être (quasi) vide", nodeCount > 5)
    }
}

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
