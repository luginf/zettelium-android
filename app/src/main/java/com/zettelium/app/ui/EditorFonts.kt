package com.zettelium.app.ui

import com.zettelium.app.R

/**
 * Choix de police pour l'éditeur (PLAN.md phase 6bis, retour utilisateur) —
 * porté depuis `writhdeck-android/AppConfig.kt`. Chaque [familyName] est un
 * alias Android générique résolu par `Typeface.create(familyName, style)`
 * contre le `fonts.xml` du système : aucune police n'a besoin d'être
 * embarquée dans l'APK. Volontairement plus simple que le
 * `FontManager.resolveTypeface(fontDirs, ...)` de writhdeck-android (qui
 * scanne aussi des dossiers de polices custom) — pas demandé ici.
 *
 * [labelRes] plutôt qu'un `label: String` en dur : ce fichier n'est pas
 * `@Composable` (simple liste top-level), donc les libellés affichés sont
 * résolus via `stringResource(font.labelRes)` au point d'affichage (voir
 * `SettingsScreen.kt`) pour rester traduisibles (FR/EN, voir PLAN.md phase
 * 6ter).
 */
data class EditorFont(val labelRes: Int, val familyName: String)

val EDITOR_FONTS = listOf(
    EditorFont(R.string.font_monospace, "monospace"),
    EditorFont(R.string.font_monospace_serif, "serif-monospace"),
    EditorFont(R.string.font_sans_serif, "sans-serif"),
    EditorFont(R.string.font_sans_serif_condensed, "sans-serif-condensed"),
    EditorFont(R.string.font_sans_serif_light, "sans-serif-light"),
    EditorFont(R.string.font_sans_serif_medium, "sans-serif-medium"),
    EditorFont(R.string.font_serif, "serif"),
    EditorFont(R.string.font_casual, "casual"),
)
