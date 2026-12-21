package io.github.bonfiglioalessio.openlauncher.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ThemeTypographyTest {

    private fun Typography.allSlots(): List<TextStyle> = listOf(
        displayLarge,
        displayMedium,
        displaySmall,
        headlineLarge,
        headlineMedium,
        headlineSmall,
        titleLarge,
        titleMedium,
        titleSmall,
        bodyLarge,
        bodyMedium,
        bodySmall,
        labelLarge,
        labelMedium,
        labelSmall,
    )

    @Test
    fun `typographyForFont returns default typography when fontFamily is null`() {
        assertSame(OpenLauncherTypography, typographyForFont(null))
    }

    @Test
    fun `typographyForFont overrides all 15 slots while preserving weights and sizes`() {
        val updated = typographyForFont(FontFamily.Monospace)
        val expected = OpenLauncherTypography.allSlots()
        val actual = updated.allSlots()

        assertEquals(15, actual.size)
        expected.zip(actual).forEach { (base, slot) ->
            assertEquals(FontFamily.Monospace, slot.fontFamily)
            assertEquals(base.fontWeight, slot.fontWeight)
            assertEquals(base.fontSize, slot.fontSize)
            assertEquals(base.lineHeight, slot.lineHeight)
        }
    }

    @Test
    fun `scaledTypography preserves chosen fontFamily on all 15 slots`() {
        val base = typographyForFont(FontFamily.Serif)
        val scaled = scaledTypography(scale = 1.2f, base = base)

        scaled.allSlots().zip(base.allSlots()).forEach { (slot, baseSlot) ->
            assertEquals(FontFamily.Serif, slot.fontFamily)
            assertEquals(baseSlot.fontSize * 1.2f, slot.fontSize)
            assertEquals(baseSlot.lineHeight * 1.2f, slot.lineHeight)
        }
    }
}
