package io.github.bonfiglioalessio.openlauncher.util

import androidx.compose.ui.text.font.FontFamily
import io.github.bonfiglioalessio.openlauncher.ui.theme.JosefinSans
import io.github.bonfiglioalessio.openlauncher.ui.theme.RobotoMono
import io.github.bonfiglioalessio.openlauncher.ui.theme.WorkSans
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class AppFontHelperTest {

    @Test
    fun `fromId resolves known presets and defaults unknown ids to default`() {
        assertEquals(AppFontPreset.DEFAULT, AppFontPreset.fromId("default"))
        assertEquals(AppFontPreset.SYSTEM, AppFontPreset.fromId("system"))
        assertEquals(AppFontPreset.WORK_SANS, AppFontPreset.fromId("work_sans"))
        assertEquals(AppFontPreset.JOSEFIN_SANS, AppFontPreset.fromId("josefin_sans"))
        assertEquals(AppFontPreset.SERIF, AppFontPreset.fromId("serif"))
        assertEquals(AppFontPreset.MONO, AppFontPreset.fromId("mono"))
        assertEquals(AppFontPreset.CUSTOM, AppFontPreset.fromId("custom"))
        assertEquals(AppFontPreset.DEFAULT, AppFontPreset.fromId("missing"))
        assertEquals(AppFontPreset.DEFAULT, AppFontPreset.fromId(null))
    }

    @Test
    fun `resolveAppFontFamily maps built-in presets and returns null when custom font is absent`() {
        val context = RuntimeEnvironment.getApplication()
        customAppFontFile(context).delete()

        assertNull(resolveAppFontFamily(context, AppFontPreset.DEFAULT.id))
        assertEquals(FontFamily.Default, resolveAppFontFamily(context, AppFontPreset.SYSTEM.id))
        assertEquals(WorkSans, resolveAppFontFamily(context, AppFontPreset.WORK_SANS.id))
        assertEquals(JosefinSans, resolveAppFontFamily(context, AppFontPreset.JOSEFIN_SANS.id))
        assertEquals(FontFamily.Serif, resolveAppFontFamily(context, AppFontPreset.SERIF.id))
        assertEquals(RobotoMono, resolveAppFontFamily(context, AppFontPreset.MONO.id))
        assertNull(resolveAppFontFamily(context, AppFontPreset.CUSTOM.id))
    }

    @Test
    fun `customAppFontFile is independent from customFontFile`() {
        val context = RuntimeEnvironment.getApplication()
        assertNotEquals(customFontFile(context).absolutePath, customAppFontFile(context).absolutePath)
    }
}
