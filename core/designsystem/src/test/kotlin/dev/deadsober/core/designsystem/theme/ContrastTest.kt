package dev.deadsober.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import dev.deadsober.core.designsystem.components.pillFill
import dev.deadsober.core.designsystem.components.statusPillContent
import dev.deadsober.core.model.OpeningStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Text on status pills and the reveal bar must clear WCAG AA (4.5:1) in every fallback palette.
 * Dynamic palettes are covered by [ensureContrast], tested here on deliberately weak inputs.
 */
class ContrastTest {

    private data class Palette(val name: String, val scheme: ColorScheme, val isDark: Boolean)

    private val palettes = listOf(
        Palette("Warm Amber Dark", WarmAmberDarkScheme, isDark = true),
        Palette("Warm Amber Light", WarmAmberLightScheme, isDark = false),
        Palette("AMOLED Night", AmoledNightScheme, isDark = true),
    )

    @Test
    fun `closed and closing soon pill labels clear 4_5 on every palette`() {
        palettes.forEach { (name, scheme, isDark) ->
            val tokens = deadSoberColorsFor(scheme, isDark, usesBrandPalette = true)
            listOf(OpeningStatus.CLOSED, OpeningStatus.CLOSING_SOON).forEach { status ->
                val fill = status.pillFill(tokens)
                assertNotNull("$name $status should show a pill", fill)
                val ratio = contrastRatio(statusPillContent(fill!!, scheme), fill)
                assertTrue("$name $status label is $ratio:1", ratio >= 4.5f)
            }
        }
    }

    @Test
    fun `open and unknown statuses show no pill`() {
        palettes.forEach { (name, scheme, isDark) ->
            val tokens = deadSoberColorsFor(scheme, isDark, usesBrandPalette = true)
            assertNull("$name open", OpeningStatus.OPEN.pillFill(tokens))
            assertNull("$name unknown", OpeningStatus.UNKNOWN.pillFill(tokens))
        }
    }

    @Test
    fun `closed and closing soon pills are distinct accent colors`() {
        palettes.forEach { (name, scheme, isDark) ->
            val tokens = deadSoberColorsFor(scheme, isDark, usesBrandPalette = true)
            assertNotEquals(name, OpeningStatus.CLOSED.pillFill(tokens), OpeningStatus.CLOSING_SOON.pillFill(tokens))
        }
    }

    @Test
    fun `tap to reveal label clears 4_5 on every palette`() {
        palettes.forEach { (name, scheme, _) ->
            val background = scheme.surfaceContainerHigh
            val accent = scheme.primary.ensureContrast(background)
            val ratio = contrastRatio(accent, background)
            assertTrue("$name TAP TO REVEAL is $ratio:1", ratio >= 4.5f)
        }
    }

    @Test
    fun `ensureContrast leaves passing colors alone and fixes weak ones`() {
        val parchment = Color(0xFFF5EDE6)
        val pastelPrimary = Color(0xFFE8A06B) // a washed-out wallpaper primary
        val fixed = pastelPrimary.ensureContrast(parchment)
        assertTrue(contrastRatio(fixed, parchment) >= 4.5f)

        val night = Color(0xFF1A1714)
        val dimPrimary = Color(0xFF7A4A2A)
        assertTrue(contrastRatio(dimPrimary.ensureContrast(night), night) >= 4.5f)

        val ink = Color(0xFF221A15)
        assertEquals(ink, ink.ensureContrast(parchment))
    }

    @Test
    fun `contrast ratio matches WCAG reference values`() {
        assertEquals(21f, contrastRatio(Color.Black, Color.White), 0.01f)
        assertEquals(1f, contrastRatio(Color.White, Color.White), 0.01f)
    }
}
