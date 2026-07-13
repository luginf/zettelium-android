package com.zettelium.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.zettelium.app.data.storage.AppSettings
import com.zettelium.app.data.storage.ThemeMode

// Palette de repli (pas de couleur dynamique disponible ou désactivée) — inspirée du
// schéma "default" de writhdeck-android/ColorSchemes.kt (teinte ambre/carte à fiches),
// adaptée aux rôles Material3 plutôt qu'au modèle bg/fg/heading custom de writhdeck
// (ici l'UI est Compose Material3 de bout en bout, pas un rendu texte custom-coloré).
private val ZetteliumLightColorScheme = lightColorScheme(
    primary = Color(0xFF8B5E34),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF6B5A45),
    tertiary = Color(0xFF4C6B5A),
    background = Color(0xFFFFF8F0),
    surface = Color(0xFFFFF8F0),
)

// Fond sombre aligné sur `ic_launcher_background` (colors.xml) pour une identité
// visuelle cohérente entre l'icône de lancement et le thème sombre de l'appli.
private val ZetteliumDarkColorScheme = darkColorScheme(
    primary = Color(0xFFE0B888),
    onPrimary = Color(0xFF3F2A12),
    secondary = Color(0xFFD5C4A8),
    tertiary = Color(0xFFA8C4B0),
    background = Color(0xFF2B1B0E),
    surface = Color(0xFF2B1B0E),
)

/**
 * Résout [AppSettings.themeMode] (système/clair/sombre) en un booléen sombre/clair
 * effectif — partagé entre [ZetteliumTheme] (couleurs Material3) et `EditorScreen`
 * (choix de la variante sombre/claire d'un [com.zettelium.app.ui.EditorColorScheme]),
 * pour ne pas dupliquer le `when` à deux endroits.
 */
@Composable
fun resolveDarkTheme(settings: AppSettings): Boolean = when (settings.themeMode.value) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/**
 * Thème Material3 de l'appli : respecte [AppSettings.themeMode] (système/clair/
 * sombre) et la couleur dynamique Material You sur Android 12+ quand activée,
 * sinon retombe sur la palette [ZetteliumLightColorScheme]/[ZetteliumDarkColorScheme]
 * ci-dessus (PLAN.md phase 6, "Thèmes/couleurs").
 */
@Composable
fun ZetteliumTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val useDarkTheme = resolveDarkTheme(settings)
    val dynamicColorEnabled by settings.dynamicColorEnabled
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColorEnabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (useDarkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        useDarkTheme -> ZetteliumDarkColorScheme
        else -> ZetteliumLightColorScheme
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
