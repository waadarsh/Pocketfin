package dev.waadarsh.pocketfin.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OledTest {
    @Test
    fun lightThemeIsLeftAlone() {
        assertEquals(pocketfinColors(dark = false, oled = false), pocketfinColors(dark = false, oled = true))
        assertNotEquals(Color.Black, pocketfinColors(dark = true, oled = false).surface)
    }

    @Test
    fun blackBehindAndCardsStillSeen() {
        val colors = pocketfinColors(dark = true, oled = true)
        assertEquals(Color.Black, colors.background)
        assertEquals(Color.Black, colors.surface)
        // Each container a step lighter than the one below it
        val steps = listOf(
            colors.surface, colors.surfaceContainerLow, colors.surfaceContainer,
            colors.surfaceContainerHigh, colors.surfaceContainerHighest,
        ).map { it.luminance() }
        steps.zipWithNext { lower, higher -> assertTrue(higher > lower) }
    }
}
