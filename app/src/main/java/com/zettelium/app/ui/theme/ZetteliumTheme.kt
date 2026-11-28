package com.zettelium.app.ui.theme

import com.zettelium.app.ui.EDITOR_COLOR_SCHEMES
import com.zettelium.app.ui.EditorColorScheme
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.lerp
import androidx.compose.material3.ColorScheme
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.runtime.SideEffect
import android.app.Activity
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

/** Palette "Zettelium" (ambre), proposée sous la clé `"material"`. */
val ZETTELIUM_PALETTE = EditorColorScheme(
    background = "#2b1b0e", text = "#ede0d4", selection = "#5a4128",
    heading = "#e0b888", comment = "#a8957d", markup = "#d5c4a8",
    backgroundAlt = "#fff8f0", textAlt = "#201a17", selectionAlt = "#f0dcc4",
    headingAlt = "#8b5e34", commentAlt = "#857462", markupAlt = "#6b5a45",
)

/** Palette choisie ; un thème personnalisé l'emporte sur un thème fourni de même nom. */
fun resolvePalette(name: String, custom: Map<String, EditorColorScheme>): EditorColorScheme =
    custom[name] ?: EDITOR_COLOR_SCHEMES[name] ?: ZETTELIUM_PALETTE

private fun parseColor(hex: String, fallback: String): Color {
    fun rgb(h: String) = h.removePrefix("#").takeIf { it.length == 6 }?.toLongOrNull(16)
    return Color(0xFF000000L or (rgb(hex) ?: rgb(fallback)!!))
}

/** Rapport de contraste WCAG (1 à 21). */
fun contrast(a: Color, b: Color): Float {
    val (low, high) = listOf(a.luminance(), b.luminance()).sorted()
    return (high + 0.05f) / (low + 0.05f)
}

/** [accent] assombri ou éclairci, teinte gardée, jusqu'à être lisible sur [bg]. */
private fun readable(accent: Color, bg: Color): Color {
    val target = if (bg.luminance() < 0.5f) Color.White else Color.Black
    var t = 0f
    var color = accent
    while (contrast(color, bg) < 4.5f && t < 1f) {
        t += 0.05f
        color = lerp(accent, target, t.coerceAtMost(1f))
    }
    return color
}

/** Couleurs de toute l'application déduites d'une palette (variante sombre ou claire). */
fun appColorScheme(palette: EditorColorScheme, dark: Boolean): ColorScheme {
    val base = ZETTELIUM_PALETTE
    fun pick(darkValue: String, lightValue: String, darkBase: String, lightBase: String) =
        if (dark) parseColor(darkValue, darkBase) else parseColor(lightValue, lightBase)
    val bg = pick(palette.background, palette.backgroundAlt, base.background, base.backgroundAlt)
    val text = pick(palette.text, palette.textAlt, base.text, base.textAlt)
    val selection = pick(palette.selection, palette.selectionAlt, base.selection, base.selectionAlt)
    val heading = readable(pick(palette.heading, palette.headingAlt, base.heading, base.headingAlt), bg)
    val comment = pick(palette.comment, palette.commentAlt, base.comment, base.commentAlt)
    val markup = readable(pick(palette.markup, palette.markupAlt, base.markup, base.markupAlt), bg)
    fun tint(amount: Float) = lerp(bg, text, amount)
    // Les commentaires de certaines palettes sont trop pâles pour du texte d'interface.
    val secondaryText = lerp(comment, text, 0.45f)
    // Tous les rôles de surface sont fixés : sinon Material garde ses mauves par défaut.
    return (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = heading, onPrimary = bg,
        primaryContainer = selection, onPrimaryContainer = text,
        inversePrimary = markup,
        secondary = markup, onSecondary = bg,
        secondaryContainer = selection, onSecondaryContainer = text,
        tertiary = markup, onTertiary = bg,
        tertiaryContainer = selection, onTertiaryContainer = text,
        background = bg, onBackground = text,
        surface = bg, onSurface = text,
        surfaceVariant = tint(0.10f), onSurfaceVariant = secondaryText,
        surfaceTint = heading,
        inverseSurface = text, inverseOnSurface = bg,
        outline = comment, outlineVariant = tint(0.20f),
        surfaceBright = tint(0.14f), surfaceDim = bg,
        surfaceContainerLowest = bg, surfaceContainerLow = tint(0.04f),
        surfaceContainer = tint(0.07f), surfaceContainerHigh = tint(0.10f),
        surfaceContainerHighest = tint(0.13f),
    )
}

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

/** Les couleurs du fond d'écran (Material You) l'emportent sur la palette quand elles sont activées. */
@Composable
fun dynamicColorsActive(settings: AppSettings): Boolean =
    settings.dynamicColorEnabled.value && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
fun ZetteliumTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val useDarkTheme = resolveDarkTheme(settings)
    val context = LocalContext.current
    val colorScheme = if (dynamicColorsActive(settings)) {
        if (useDarkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        appColorScheme(resolvePalette(settings.editorColorScheme.value, settings.customEditorSchemes.value), useDarkTheme)
    }
    // Icônes des barres système : suivre la variante de l'appli, pas celle du téléphone.
    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !useDarkTheme
            isAppearanceLightNavigationBars = !useDarkTheme
        }
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
