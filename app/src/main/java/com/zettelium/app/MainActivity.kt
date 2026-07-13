package com.zettelium.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.zettelium.app.data.storage.AppSettings
import com.zettelium.app.ui.theme.ZetteliumTheme

/**
 * `AppCompatActivity`, pas `ComponentActivity` : requis pour que
 * `AppCompatDelegate.setApplicationLocales()` (changement de langue, voir
 * `AppSettings.setAppLanguage`) recrée automatiquement l'activité — garantie
 * documentée par Google uniquement pour `AppCompatActivity`, pas pour une
 * `ComponentActivity` nue. Compose (`setContent`) fonctionne à l'identique
 * sur les deux, aucune perte fonctionnelle.
 */
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ZetteliumTheme(settings = AppSettings.getInstance(application)) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppNavigation(application = application)
                }
            }
        }
    }
}
