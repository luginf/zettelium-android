package com.zettelium.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.zettelium.app.plugin.PluginChoice

/**
 * Interaction supplémentaire d'un greffon qui déclare `Plugin.choices` (ex. QR code ou Code
 * 128) : le choix est transmis à `Plugin.action` en 4e paramètre (voir `EditorScreen`).
 */
@Composable
fun PluginChoiceSheet(
    title: String,
    choices: List<PluginChoice>,
    onSelect: (PluginChoice) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        choices.forEach { choice ->
            ListItem(
                headlineContent = { Text(choice.label) },
                modifier = Modifier.clickable { onSelect(choice) },
            )
        }
    }
}
