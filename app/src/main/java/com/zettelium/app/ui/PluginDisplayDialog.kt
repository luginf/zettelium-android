package com.zettelium.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.zettelium.app.R
import com.zettelium.app.plugin.PluginOutcome
import kotlin.math.floor

/** Zone de silence autour du code, en modules (QR : 4, code-barres : 10 - minimums des normes). */
private fun quietZone(bars: Boolean) = if (bars) 10 else 4

/** Rapport largeur/hauteur de la zone dessinée : carré pour un QR code, large pour un code-barres. */
fun pluginDisplayAspect(display: PluginOutcome.Display): Float {
    val q = quietZone(display.bars)
    val width = (display.modules.first().length + 2 * q).toFloat()
    return if (display.bars) 2f else width / (display.modules.size + 2 * q)
}

/** Dessine [display] dans toute la zone disponible, centré, noir sur blanc. */
@Composable
private fun PluginDisplayCanvas(display: PluginOutcome.Display, modifier: Modifier) {
    val q = quietZone(display.bars)
    val cols = display.modules.first().length + 2 * q
    val rows = if (display.bars) 1 else display.modules.size + 2 * q
    Canvas(modifier = modifier) {
        drawRect(Color.White)
        // Taille de module entière quand c'est possible : bords nets, lecture fiable.
        val module = if (display.bars) size.width / cols
        else minOf(size.width / cols, size.height / rows).let { if (it >= 1f) floor(it) else it }
        val originX = (size.width - module * cols) / 2f
        val originY = if (display.bars) 0f else (size.height - module * rows) / 2f
        val fullHeight = size.height
        // Code-barres à deux rangs (ex. EAN-13) : le 1er à 85 % de hauteur, le 2e (repères de garde) à 100 %.
        val shortHeight = if (display.modules.size > 1) fullHeight * 0.85f else fullHeight
        display.modules.forEachIndexed { y, line ->
            var x = 0
            while (x < line.length) {
                if (line[x] != '1') { x++; continue }
                val start = x
                while (x < line.length && line[x] == '1') x++
                drawRect(
                    Color.Black,
                    topLeft = Offset(originX + (start + q) * module, originY + if (display.bars) 0f else (y + q) * module),
                    size = Size((x - start) * module, if (!display.bars) module else if (y == 0) shortHeight else fullHeight),
                )
            }
        }
    }
}

/**
 * Affiche l'image produite par un greffon (`Plugin.action` -> `{display: ...}`) : toujours noir
 * sur fond blanc, quel que soit le thème, pour rester lisible par un lecteur. Un tap sur l'image
 * la passe en plein écran (nouveau tap : retour au dialogue).
 */
@Composable
fun PluginDisplayDialog(display: PluginOutcome.Display, onDismiss: () -> Unit) {
    var fullscreen by remember { mutableStateOf(false) }
    if (fullscreen) {
        Dialog(
            onDismissRequest = { fullscreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize().background(Color.White).safeDrawingPadding().clickable { fullscreen = false }.padding(16.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Paysage : un code-barres s'allonge sur toute la largeur (et la hauteur) disponibles ;
                // en portrait il garde son rapport largeur/hauteur.
                val stretch = display.bars && maxWidth > maxHeight
                PluginDisplayCanvas(
                    display,
                    if (stretch) Modifier.fillMaxSize() else Modifier.aspectRatio(pluginDisplayAspect(display)),
                )
            }
        }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = if (display.title.isNotBlank()) ({ Text(display.title) }) else null,
        text = {
            Column {
                PluginDisplayCanvas(
                    display,
                    Modifier.fillMaxWidth().aspectRatio(pluginDisplayAspect(display)).clickable { fullscreen = true },
                )
                if (display.caption.isNotBlank()) {
                    Text(display.caption, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}
