package com.zettelium.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** Palette fixe de couleurs d'identification par dépôt (PLAN.md phase 6, "réglages par dépôt") — volontairement limitée, pas de sélecteur RVB complet. */
val REPOSITORY_COLOR_SWATCHES = listOf(
    "#E57373", "#F0A868", "#DBC257", "#81C784",
    "#4FC3F7", "#7986CB", "#BA68C8", "#A1887F",
)

fun parseColorTag(hex: String): Color = Color(android.graphics.Color.parseColor(hex))

/** Noir ou blanc selon la luminance de [background] — pour rester lisible sur une couleur de dépôt arbitraire. */
fun readableTextColor(background: Color): Color = if (background.luminance() > 0.5f) Color.Black else Color.White
