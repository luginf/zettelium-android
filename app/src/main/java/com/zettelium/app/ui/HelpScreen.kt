package com.zettelium.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.zettelium.app.R
import com.zettelium.app.parser.Txt2TagsParser

private const val PROJECT_URL = "https://github.com/luginf/zettelium-android"
private const val WEB_URL = "https://github.com/luginf/zettelium-web"
private const val DESKTOP_URL = "https://github.com/luginf/zettelium-desktop"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val blocks = remember(context) {
        val text = context.resources.openRawResource(R.raw.help).bufferedReader().use { it.readText() }
        Txt2TagsParser.parse(text, keepBlankLines = true)
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.help_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PreviewContent(blocks = blocks, onOpenZkLink = {}, onOpenTag = {}, modifier = Modifier.weight(1f))
            TextButton(onClick = { uriHandler.openUri(PROJECT_URL) }) { Text(stringResource(R.string.help_project)) }
            TextButton(onClick = { uriHandler.openUri(DESKTOP_URL) }) { Text("Zettelium Desktop (GitHub)") }
            TextButton(onClick = { uriHandler.openUri(WEB_URL) }) { Text("Zettelium Web (GitHub)") }
        }
    }
}
