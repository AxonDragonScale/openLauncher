package io.github.bonfiglioalessio.openlauncher.util

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import io.github.bonfiglioalessio.openlauncher.ui.theme.DigitalSevenSegment
import io.github.bonfiglioalessio.openlauncher.ui.theme.JosefinSans
import io.github.bonfiglioalessio.openlauncher.ui.theme.RobotoMono
import io.github.bonfiglioalessio.openlauncher.ui.theme.WorkSans
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ClockFontHelperTest {

    @Test
    fun `fromId resolves known presets, maps legacy josefin ids, and defaults unknown ids`() {
        assertEquals(ClockFontPreset.FOLLOW_APP, ClockFontPreset.fromId("follow_app"))
        assertEquals(ClockFontPreset.JOSEFIN_SANS, ClockFontPreset.fromId("josefin_sans"))
        assertEquals(ClockFontPreset.JOSEFIN_SANS, ClockFontPreset.fromId("josefin_bold"))
        assertEquals(ClockFontPreset.JOSEFIN_SANS, ClockFontPreset.fromId("josefin_light"))
        assertEquals(ClockFontPreset.WORK_SANS, ClockFontPreset.fromId("work_sans"))
        assertEquals(ClockFontPreset.SERIF, ClockFontPreset.fromId("serif"))
        assertEquals(ClockFontPreset.MONO, ClockFontPreset.fromId("mono"))
        assertEquals(ClockFontPreset.DIGITAL, ClockFontPreset.fromId("digital"))
        assertEquals(ClockFontPreset.CUSTOM, ClockFontPreset.fromId("custom"))
        assertEquals(ClockFontPreset.JOSEFIN_SANS, ClockFontPreset.fromId("missing"))
        assertEquals(ClockFontPreset.JOSEFIN_SANS, ClockFontPreset.fromId(null))
    }

    @Test
    fun `ClockFontWeight fromId and supportsClockFontWeight resolve cleanly`() {
        assertEquals(ClockFontWeight.LIGHT, ClockFontWeight.fromId("light"))
        assertEquals(ClockFontWeight.REGULAR, ClockFontWeight.fromId("regular"))
        assertEquals(ClockFontWeight.BOLD, ClockFontWeight.fromId("bold"))
        assertEquals(ClockFontWeight.BOLD, ClockFontWeight.fromId("unknown"))
        assertEquals(ClockFontWeight.BOLD, ClockFontWeight.fromId(null))

        assertTrue(supportsClockFontWeight(ClockFontPreset.JOSEFIN_SANS.id))
        assertTrue(supportsClockFontWeight(ClockFontPreset.DIGITAL.id))
        assertTrue(supportsClockFontWeight(ClockFontPreset.FOLLOW_APP.id, AppFontPreset.MONO.id))
        assertFalse(supportsClockFontWeight(ClockFontPreset.CUSTOM.id))
        assertFalse(supportsClockFontWeight(ClockFontPreset.FOLLOW_APP.id, AppFontPreset.CUSTOM.id))
    }

    @Test
    fun `resolveClockFontSpec maps built-in presets, respects weights, and falls back when custom is absent`() {
        val context = RuntimeEnvironment.getApplication()
        customFontFile(context).delete()

        assertEquals(
            ClockFontSpec(JosefinSans, FontWeight.Bold),
            resolveClockFontSpec(context, ClockFontPreset.JOSEFIN_SANS.id),
        )
        assertEquals(
            ClockFontSpec(JosefinSans, FontWeight.Light),
            resolveClockFontSpec(
                context,
                ClockFontPreset.JOSEFIN_SANS.id,
                weightId = ClockFontWeight.LIGHT.id,
            ),
        )
        assertEquals(
            ClockFontSpec(JosefinSans, FontWeight.Normal),
            resolveClockFontSpec(
                context,
                ClockFontPreset.LEGACY_JOSEFIN_BOLD_ID,
                weightId = ClockFontWeight.REGULAR.id,
            ),
        )
        assertEquals(
            ClockFontSpec(WorkSans, FontWeight.Medium),
            resolveClockFontSpec(context, ClockFontPreset.WORK_SANS.id),
        )
        assertEquals(
            ClockFontSpec(WorkSans, FontWeight.Normal),
            resolveClockFontSpec(
                context,
                ClockFontPreset.WORK_SANS.id,
                weightId = ClockFontWeight.REGULAR.id,
            ),
        )
        assertEquals(
            ClockFontSpec(FontFamily.Serif, FontWeight.Bold),
            resolveClockFontSpec(context, ClockFontPreset.SERIF.id),
        )
        assertEquals(
            ClockFontSpec(RobotoMono, FontWeight.Bold),
            resolveClockFontSpec(context, ClockFontPreset.MONO.id),
        )
        assertEquals(
            ClockFontSpec(RobotoMono, FontWeight.Light),
            resolveClockFontSpec(
                context,
                ClockFontPreset.MONO.id,
                weightId = ClockFontWeight.LIGHT.id,
            ),
        )
        assertEquals(
            ClockFontSpec(DigitalSevenSegment, FontWeight.Bold),
            resolveClockFontSpec(context, ClockFontPreset.DIGITAL.id),
        )
        assertEquals(
            ClockFontSpec(DigitalSevenSegment, FontWeight.Normal),
            resolveClockFontSpec(
                context,
                ClockFontPreset.DIGITAL.id,
                weightId = ClockFontWeight.REGULAR.id,
            ),
        )
        assertEquals(
            ClockFontSpec(JosefinSans, FontWeight.Bold),
            resolveClockFontSpec(context, ClockFontPreset.CUSTOM.id),
        )
    }

    @Test
    fun `FOLLOW_APP resolves each AppFontPreset with selected weight and falls back when custom app font is absent`() {
        val context = RuntimeEnvironment.getApplication()
        customAppFontFile(context).delete()

        assertEquals(
            ClockFontSpec(JosefinSans, FontWeight.Bold),
            resolveClockFontSpec(context, ClockFontPreset.FOLLOW_APP.id, AppFontPreset.DEFAULT.id),
        )
        assertEquals(
            ClockFontSpec(FontFamily.Default, FontWeight.Light),
            resolveClockFontSpec(
                context,
                ClockFontPreset.FOLLOW_APP.id,
                AppFontPreset.SYSTEM.id,
                ClockFontWeight.LIGHT.id,
            ),
        )
        assertEquals(
            ClockFontSpec(WorkSans, FontWeight.Medium),
            resolveClockFontSpec(context, ClockFontPreset.FOLLOW_APP.id, AppFontPreset.WORK_SANS.id),
        )
        assertEquals(
            ClockFontSpec(JosefinSans, FontWeight.Bold),
            resolveClockFontSpec(context, ClockFontPreset.FOLLOW_APP.id, AppFontPreset.JOSEFIN_SANS.id),
        )
        assertEquals(
            ClockFontSpec(FontFamily.Serif, FontWeight.Normal),
            resolveClockFontSpec(
                context,
                ClockFontPreset.FOLLOW_APP.id,
                AppFontPreset.SERIF.id,
                ClockFontWeight.REGULAR.id,
            ),
        )
        assertEquals(
            ClockFontSpec(RobotoMono, FontWeight.Bold),
            resolveClockFontSpec(context, ClockFontPreset.FOLLOW_APP.id, AppFontPreset.MONO.id),
        )
        assertEquals(
            ClockFontSpec(JosefinSans, FontWeight.Bold),
            resolveClockFontSpec(context, ClockFontPreset.FOLLOW_APP.id, AppFontPreset.CUSTOM.id),
        )
    }

    @Test
    fun `ClockStyle fromId resolves all styles and falls back to OUTLINE`() {
        assertEquals(ClockStyle.CLASSIC, ClockStyle.fromId("classic"))
        assertEquals(ClockStyle.MINIMAL, ClockStyle.fromId("minimal"))
        assertEquals(ClockStyle.OUTLINE, ClockStyle.fromId("outline"))
        assertEquals(ClockStyle.STACKED, ClockStyle.fromId("stacked"))
        assertEquals(ClockStyle.OUTLINE, ClockStyle.fromId("unknown"))
        assertEquals(ClockStyle.OUTLINE, ClockStyle.fromId(null))
    }
}
