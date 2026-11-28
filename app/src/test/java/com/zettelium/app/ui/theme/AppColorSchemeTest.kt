package com.zettelium.app.ui.theme

import androidx.compose.ui.graphics.luminance
import com.zettelium.app.ui.EDITOR_COLOR_SCHEMES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppColorSchemeTest {
    @Test
    fun `every palette gives readable app colors`() {
        (EDITOR_COLOR_SCHEMES.values + ZETTELIUM_PALETTE).forEach { palette ->
            listOf(true, false).forEach { dark ->
                val colors = appColorScheme(palette, dark)
                assertEquals(dark, colors.background.luminance() < 0.5f)
                listOf(colors.primary, colors.secondary).forEach {
                    assertTrue("$palette $dark", contrast(it, colors.background) >= 4.49f)
                }
            }
        }
    }
}
