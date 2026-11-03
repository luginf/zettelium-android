package com.zettelium.app

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.zettelium.app.data.storage.AppSettings
import com.zettelium.app.data.storage.NoteShortcuts
import com.zettelium.app.data.storage.PendingDeepLink
import com.zettelium.app.ui.theme.ZetteliumTheme

/**
 * `AppCompatActivity`, pas `ComponentActivity` : requis pour que
 * `AppCompatDelegate.setApplicationLocales()` (changement de langue, voir
 * `AppSettings.setAppLanguage`) recrée automatiquement l'activité — garantie
 * documentée par Google uniquement pour `AppCompatActivity`, pas pour une
 * `ComponentActivity` nue. Compose (`setContent`) fonctionne à l'identique
 * sur les deux, aucune perte fonctionnelle.
 *
 * `launchMode="singleTask"` (`AndroidManifest.xml`) — nécessaire pour les raccourcis
 * d'application (voir `NoteShortcuts`) : sans ça, taper un raccourci pendant que l'appli
 * est déjà ouverte empilerait une SECONDE instance de cette Activity au lieu de réutiliser
 * la même, ce qui casserait "retour" (deux piles de navigation Compose distinctes) et
 * dupliquerait l'état (ViewModels, singletons). `onNewIntent` reçoit alors l'intent du
 * raccourci sur l'instance existante.
 */
class MainActivity : AppCompatActivity() {
    /** État Compose observé par [AppNavigation] — mis à jour ici (pas seulement lu une fois
     *  dans `onCreate`) pour que `onNewIntent` (appli déjà ouverte) déclenche aussi la
     *  navigation, pas seulement un premier lancement à froid. */
    private var pendingDeepLink by mutableStateOf<PendingDeepLink?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingDeepLink = NoteShortcuts.resolveDeepLink(intent)
        setContent {
            val settings = AppSettings.getInstance(application)
            val keepScreenOn by settings.keepScreenOnEnabled
            LaunchedEffect(keepScreenOn) {
                if (keepScreenOn) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            ZetteliumTheme(settings = settings) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppNavigation(
                        application = application,
                        pendingDeepLink = pendingDeepLink,
                        onDeepLinkConsumed = { pendingDeepLink = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingDeepLink = NoteShortcuts.resolveDeepLink(intent)
    }
}
