package com.zettelium.app.ui

import android.annotation.SuppressLint
import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.zettelium.app.R

/**
 * Politique de sécurité imposée à toute page de greffon : scripts et styles inline seulement,
 * aucun réseau - un greffon HTML ne doit pas rouvrir l'accès que le bac à sable QuickJS refuse.
 */
private const val PLUGIN_CSP =
    "default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data: blob:; media-src data: blob:"

/** Enveloppe le corps HTML d'un greffon dans une page complète portant la CSP ci-dessus. */
fun pluginHtmlDocument(body: String): String =
    "<!doctype html><html><head><meta charset=\"utf-8\">" +
        "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1,minimum-scale=0.2,maximum-scale=5,user-scalable=yes\">" +
        "<meta http-equiv=\"Content-Security-Policy\" content=\"$PLUGIN_CSP\">" +
        "</head><body>$body</body></html>"

/**
 * Affiche la page d'un greffon (`{display: {kind: "html", ...}}`, ex. partition ABC) par-dessus
 * l'éditeur dans une `WebView` durcie : JavaScript activé (la page l'embarque), mais réseau,
 * accès aux fichiers et navigation bloqués, aucun pont JS vers l'application. Pincement pour
 * zoomer/dézoomer.
 *
 * Superposition dans la fenêtre de l'activité, PAS un `Dialog` : une fenêtre de dialogue est
 * positionnée par le système indépendamment de l'encoche caméra, ce qui décalait la page et la
 * coupait à droite en paysage. L'icône "plein écran" masque la barre de titre et les barres
 * système (la marge de l'encoche reste respectée via `safeDrawingPadding`).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun PluginHtmlOverlay(title: String, html: String, onDismiss: () -> Unit) {
    var fullscreen by remember { mutableStateOf(false) }
    val view = LocalView.current
    BackHandler { if (fullscreen) fullscreen = false else onDismiss() }
    DisposableEffect(fullscreen) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (fullscreen) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).safeDrawingPadding()) {
        if (!fullscreen) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { fullscreen = true }) {
                    Icon(Icons.Filled.Fullscreen, contentDescription = stringResource(R.string.editor_plugin_fullscreen))
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close))
                }
            }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(Color.White.value.toInt())
                        settings.javaScriptEnabled = true
                        settings.setSupportZoom(true)
                        settings.builtInZoomControls = true
                        settings.displayZoomControls = false
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.domStorageEnabled = false
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.blockNetworkLoads = true
                        settings.mediaPlaybackRequiresUserGesture = true
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true
                        }
                        loadDataWithBaseURL(null, pluginHtmlDocument(html), "text/html", "utf-8", null)
                    }
                },
                onRelease = { it.destroy() },
            )
            if (fullscreen) {
                IconButton(onClick = { fullscreen = false }, modifier = Modifier.align(Alignment.TopEnd)) {
                    Icon(Icons.Filled.FullscreenExit, contentDescription = stringResource(R.string.editor_plugin_fullscreen_exit))
                }
            }
        }
    }
}
