package com.zettelium.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.res.stringResource
import com.zettelium.app.R

/** Image en plein écran : pincer = zoom, glisser = déplacer, double appui = 1x / 2,5x, Retour = fermer. */
@Composable
fun ZoomableImageDialog(bitmap: ImageBitmap, title: String, onDismiss: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(IntSize.Zero) }

    // Le point [at] (coordonnées de la boîte) reste sous le pointeur.
    fun zoom(factor: Float, at: Offset) {
        val next = (scale * factor).coerceIn(1f, 8f)
        val f = next / scale
        val center = Offset(box.width / 2f, box.height / 2f)
        scale = next
        offset = clampOffset((at - center) * (1 - f) + offset * f, scale, box)
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
            Box(Modifier.fillMaxSize()) {
                Image(
                    bitmap = bitmap,
                    contentDescription = title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().clipToBounds()
                        .onSizeChanged { box = it }
                        .pointerInput(Unit) {
                            detectTransformGestures { centroid, pan, gestureZoom, _ ->
                                if (gestureZoom != 1f) zoom(gestureZoom, centroid)
                                offset = clampOffset(offset + pan, scale, box)
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = { at ->
                                if (scale > 1f) { scale = 1f; offset = Offset.Zero } else zoom(2.5f, at)
                            })
                        }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
                Row(Modifier.fillMaxWidth().align(Alignment.TopStart).background(Color.Black.copy(alpha = 0.6f)).statusBarsPadding().padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.image_close)) }
                }
            }
        }
    }
}

/** L'image agrandie ne quitte pas la boîte. */
private fun clampOffset(offset: Offset, scale: Float, box: IntSize): Offset {
    val maxX = box.width * (scale - 1) / 2
    val maxY = box.height * (scale - 1) / 2
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}
