package com.zettelium.app.ui

import android.content.Context
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView

internal fun View.hideKeyboard() {
    (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(windowToken, 0)
}

/** Ferme le clavier à l'arrivée sur un écran (retour depuis une note, une recherche...). */
@Composable
internal fun HideKeyboardOnEnter() {
    val view = LocalView.current
    LaunchedEffect(Unit) { view.hideKeyboard() }
}
