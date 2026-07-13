package com.zettelium.app.ui

/**
 * Palettes de thème pour l'éditeur (fond/texte/sélection/titre/commentaire/
 * balisage), variante sombre + claire ([xxxAlt]) par palette — portées telles
 * quelles depuis `writhdeck-android/ColorSchemes.kt` (mêmes valeurs
 * hexadécimales, mêmes noms). Les champs barre d'outils (`bgBar`/`fgBar`) de
 * l'original ne sont pas repris : zettelium n'a pas de barre d'outils
 * thématisée séparément (barre d'appli Material standard, voir
 * `SettingsScreen.kt`/`EditorScreen.kt`).
 *
 * `"material"` n'est volontairement **pas** une entrée de cette table : c'est
 * la sentinelle par défaut (`AppSettings.editorColorScheme`) qui signifie
 * "pas de palette fixe, suivre les couleurs Material3 de l'appli" —
 * comportement historique avant l'ajout de ces thèmes.
 */
data class EditorColorScheme(
    val background: String,
    val text: String,
    val selection: String,
    val heading: String,
    val comment: String,
    val markup: String,
    val backgroundAlt: String,
    val textAlt: String,
    val selectionAlt: String,
    val headingAlt: String,
    val commentAlt: String,
    val markupAlt: String,
)

val EDITOR_COLOR_SCHEMES: Map<String, EditorColorScheme> = mapOf(
    "default" to EditorColorScheme(
        background = "#1a1a1a", text = "#e8e8e8", selection = "#3a5a8a",
        heading = "#c8a060", comment = "#606060", markup = "#6aa9d4",
        backgroundAlt = "#fdf6e3", textAlt = "#657b83", selectionAlt = "#e6ddb9",
        headingAlt = "#b58900", commentAlt = "#aaaaaa", markupAlt = "#2a7090",
    ),
    "solarized" to EditorColorScheme(
        background = "#002b36", text = "#839496", selection = "#004555",
        heading = "#b58900", comment = "#586e75", markup = "#268bd2",
        backgroundAlt = "#fdf6e3", textAlt = "#657b83", selectionAlt = "#e6ddb9",
        headingAlt = "#b58900", commentAlt = "#93a1a1", markupAlt = "#268bd2",
    ),
    "gruvbox" to EditorColorScheme(
        background = "#282828", text = "#ebdbb2", selection = "#504945",
        heading = "#fabd2f", comment = "#928374", markup = "#83a598",
        backgroundAlt = "#fbf1c7", textAlt = "#3c3836", selectionAlt = "#d5c4a1",
        headingAlt = "#b57614", commentAlt = "#a89984", markupAlt = "#076678",
    ),
    "everforest" to EditorColorScheme(
        background = "#2b3339", text = "#d3c6aa", selection = "#3a464c",
        heading = "#a7c080", comment = "#7a8478", markup = "#7fbbb3",
        backgroundAlt = "#fdf6e3", textAlt = "#5c6a72", selectionAlt = "#e6e2cc",
        headingAlt = "#8da101", commentAlt = "#a6b0a0", markupAlt = "#3a94c5",
    ),
    "nord" to EditorColorScheme(
        background = "#2e3440", text = "#d8dee9", selection = "#434c5e",
        heading = "#88c0d0", comment = "#4c566a", markup = "#8fbec0",
        backgroundAlt = "#eceff4", textAlt = "#2e3440", selectionAlt = "#d8dee9",
        headingAlt = "#5e81ac", commentAlt = "#4c566a", markupAlt = "#5e81ac",
    ),
    "alt01" to EditorColorScheme(
        background = "#1a1214", text = "#e8dcc8", selection = "#521828",
        heading = "#e63060", comment = "#6e5858", markup = "#c24868",
        backgroundAlt = "#fffde9", textAlt = "#363c42", selectionAlt = "#f0e7c1",
        headingAlt = "#c8064a", commentAlt = "#aaaaaa", markupAlt = "#7e1c3e",
    ),
    "alt02" to EditorColorScheme(
        background = "#2a2520", text = "#d4c4b0", selection = "#4a4035",
        heading = "#e8a87c", comment = "#6a5a50", markup = "#c49070",
        backgroundAlt = "#f5f0eb", textAlt = "#3a2a20", selectionAlt = "#e0d4c8",
        headingAlt = "#a65d2b", commentAlt = "#a89080", markupAlt = "#8b5a3c",
    ),
    "retro" to EditorColorScheme(
        background = "#0a0a0a", text = "#33ff33", selection = "#004400",
        heading = "#aaffaa", comment = "#1a661a", markup = "#00ffcc",
        backgroundAlt = "#ffffff", textAlt = "#000000", selectionAlt = "#d0d0d0",
        headingAlt = "#000000", commentAlt = "#999999", markupAlt = "#333333",
    ),
)
