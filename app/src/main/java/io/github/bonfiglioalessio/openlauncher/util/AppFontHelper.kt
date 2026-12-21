package io.github.bonfiglioalessio.openlauncher.util

import android.content.Context
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.ui.text.font.FontFamily
import io.github.bonfiglioalessio.openlauncher.R
import io.github.bonfiglioalessio.openlauncher.ui.theme.JosefinSans
import io.github.bonfiglioalessio.openlauncher.ui.theme.RobotoMono
import io.github.bonfiglioalessio.openlauncher.ui.theme.WorkSans
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Font presets for app-wide typography (Home, drawer, search, sheets, and Settings).
 * The Home clock keeps its own independent font picker in [ClockFontPreset].
 */
enum class AppFontPreset(
    val id: String,
    @StringRes val labelRes: Int? = null,
    val fixedLabel: String? = null,
) {
    DEFAULT("default", labelRes = R.string.app_font_default),
    SYSTEM("system", labelRes = R.string.app_font_system),
    WORK_SANS("work_sans", fixedLabel = "Work Sans"),
    JOSEFIN_SANS("josefin_sans", fixedLabel = "Josefin Sans"),
    SERIF("serif", fixedLabel = "Serif"),
    MONO("mono", fixedLabel = "Monospace"),
    CUSTOM("custom", labelRes = R.string.clock_font_custom);

    companion object {
        fun fromId(id: String?): AppFontPreset =
            entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

private const val CUSTOM_APP_FONT_FILENAME = "custom_app_font.ttf"

private val appFontCache = CustomFontFileCache()

private val _customAppFontVersion = MutableStateFlow(0)

/** Increments whenever a custom app font is imported so observers reload even if the filename matches. */
val customAppFontVersion: StateFlow<Int> = _customAppFontVersion.asStateFlow()

fun customAppFontFile(context: Context): File = File(context.filesDir, CUSTOM_APP_FONT_FILENAME)

suspend fun importCustomAppFont(context: Context, uri: Uri): Result<String> =
    importCustomFontFile(context, uri, customAppFontFile(context), appFontCache).onSuccess {
        _customAppFontVersion.value += 1
    }

/**
 * Resolves the [FontFamily] to apply across [io.github.bonfiglioalessio.openlauncher.ui.theme.OpenLauncherTheme],
 * or `null` when using the default mixed Josefin Sans + Work Sans pairing (or when a custom font is missing).
 */
fun resolveAppFontFamily(context: Context, preset: AppFontPreset): FontFamily? = when (preset) {
    AppFontPreset.DEFAULT -> null
    AppFontPreset.SYSTEM -> FontFamily.Default
    AppFontPreset.WORK_SANS -> WorkSans
    AppFontPreset.JOSEFIN_SANS -> JosefinSans
    AppFontPreset.SERIF -> FontFamily.Serif
    AppFontPreset.MONO -> RobotoMono
    AppFontPreset.CUSTOM -> appFontCache.getOrLoad(customAppFontFile(context))
}

fun resolveAppFontFamily(context: Context, presetId: String?): FontFamily? =
    resolveAppFontFamily(context, AppFontPreset.fromId(presetId))
