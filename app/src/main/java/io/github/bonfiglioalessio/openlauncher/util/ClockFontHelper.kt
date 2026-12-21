package io.github.bonfiglioalessio.openlauncher.util

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.annotation.StringRes
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat
import io.github.bonfiglioalessio.openlauncher.R
import io.github.bonfiglioalessio.openlauncher.ui.theme.DigitalSevenSegment
import io.github.bonfiglioalessio.openlauncher.ui.theme.JosefinSans
import io.github.bonfiglioalessio.openlauncher.ui.theme.RobotoMono
import io.github.bonfiglioalessio.openlauncher.ui.theme.WorkSans
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class ClockFontWeight(
    val id: String,
    @StringRes val labelRes: Int,
    val fontWeight: FontWeight,
) {
    LIGHT("light", R.string.clock_font_weight_light, FontWeight.Light),
    REGULAR("regular", R.string.clock_font_weight_regular, FontWeight.Normal),
    BOLD("bold", R.string.clock_font_weight_bold, FontWeight.Bold);

    companion object {
        fun fromId(id: String?): ClockFontWeight =
            entries.firstOrNull { it.id == id } ?: BOLD
    }
}

enum class ClockFontPreset(
    val id: String,
    val label: String,
    @StringRes val labelRes: Int? = null,
) {
    FOLLOW_APP("follow_app", "Follow app font", R.string.clock_font_follow_app),
    JOSEFIN_SANS("josefin_sans", "Josefin Sans"),
    WORK_SANS("work_sans", "Work Sans"),
    SERIF("serif", "Serif"),
    MONO("mono", "Monospace"),
    DIGITAL("digital", "Digital", R.string.clock_font_digital),
    CUSTOM("custom", "Personalizzato");

    companion object {
        const val LEGACY_JOSEFIN_BOLD_ID = "josefin_bold"
        const val LEGACY_JOSEFIN_LIGHT_ID = "josefin_light"

        fun fromId(id: String?): ClockFontPreset = when (id) {
            LEGACY_JOSEFIN_BOLD_ID,
            LEGACY_JOSEFIN_LIGHT_ID,
            -> JOSEFIN_SANS
            else -> entries.firstOrNull { it.id == id } ?: JOSEFIN_SANS
        }
    }
}

fun supportsClockFontWeight(presetId: String?, appFontPresetId: String? = null): Boolean =
    when (ClockFontPreset.fromId(presetId)) {
        ClockFontPreset.CUSTOM -> false
        ClockFontPreset.FOLLOW_APP -> AppFontPreset.fromId(appFontPresetId) != AppFontPreset.CUSTOM
        else -> true
    }

/** How the Home clock and schedule times show hours. [SYSTEM] follows the phone's 24-hour setting. */
enum class ClockFormat(
    val id: String,
    @StringRes val labelRes: Int,
) {
    SYSTEM("system", R.string.clock_format_system),
    H24("24h", R.string.clock_format_24h),
    H12("12h", R.string.clock_format_12h);

    fun is24Hour(context: Context): Boolean = when (this) {
        SYSTEM -> android.text.format.DateFormat.is24HourFormat(context)
        H24 -> true
        H12 -> false
    }

    companion object {
        fun fromId(id: String?): ClockFormat =
            entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

data class ClockFontSpec(
    val fontFamily: FontFamily,
    val fontWeight: FontWeight,
)

enum class ClockStyle(
    val id: String,
    @StringRes val labelRes: Int,
    @StringRes val subtitleRes: Int,
) {
    CLASSIC("classic", R.string.clock_style_classic, R.string.clock_style_classic_desc),
    MINIMAL("minimal", R.string.clock_style_minimal, R.string.clock_style_minimal_desc),
    OUTLINE("outline", R.string.clock_style_outline, R.string.clock_style_outline_desc),
    STACKED("stacked", R.string.clock_style_stacked, R.string.clock_style_stacked_desc);

    companion object {
        fun fromId(id: String?): ClockStyle =
            entries.firstOrNull { it.id == id } ?: OUTLINE
    }
}

const val MIN_CLOCK_POSITION_PERCENT = 0
const val MAX_CLOCK_POSITION_PERCENT = 100
const val DEFAULT_CLOCK_POSITION_PERCENT = 50

const val MAX_CUSTOM_FONT_BYTES = 10L * 1024L * 1024L
private const val CUSTOM_FONT_FILENAME = "custom_clock_font.ttf"

private data class CachedCustomFont(
    val path: String,
    val lastModified: Long,
    val length: Long,
    val fontFamily: FontFamily,
)

internal class CustomFontFileCache {
    private val lock = Any()
    private var cached: CachedCustomFont? = null

    fun getOrLoad(file: File): FontFamily? {
        val length = if (file.isFile) file.length() else 0L
        if (length !in 1L..MAX_CUSTOM_FONT_BYTES) {
            synchronized(lock) { cached = null }
            return null
        }
        val lastModified = file.lastModified()
        val path = file.absolutePath
        synchronized(lock) {
            cached?.takeIf {
                it.path == path && it.lastModified == lastModified && it.length == length
            }?.let { return it.fontFamily }
        }
        val customTypeface = runCatching { Typeface.createFromFile(file) }.getOrNull() ?: return null
        val family = FontFamily(customTypeface)
        synchronized(lock) {
            cached = CachedCustomFont(path, lastModified, length, family)
        }
        return family
    }

    fun put(file: File, fontFamily: FontFamily) {
        synchronized(lock) {
            cached = CachedCustomFont(
                path = file.absolutePath,
                lastModified = file.lastModified(),
                length = file.length(),
                fontFamily = fontFamily,
            )
        }
    }
}

private val clockFontCache = CustomFontFileCache()

fun customFontFile(context: Context): File = File(context.filesDir, CUSTOM_FONT_FILENAME)

internal suspend fun importCustomFontFile(
    context: Context,
    uri: Uri,
    targetFile: File,
    cache: CustomFontFileCache,
): Result<String> = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    val displayName = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else {
                null
            }
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "font_personalizzato.ttf"

    val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
    runCatching {
        val input = resolver.openInputStream(uri)
            ?: throw IllegalStateException(context.getString(R.string.font_error_open_failed))
        input.use { stream ->
            FileOutputStream(tempFile).use { out ->
                val buffer = ByteArray(8192)
                var totalBytes = 0L
                while (true) {
                    val read = stream.read(buffer)
                    if (read < 0) break
                    totalBytes += read
                    if (totalBytes > MAX_CUSTOM_FONT_BYTES) {
                        throw IllegalArgumentException(context.getString(R.string.font_error_too_large))
                    }
                    out.write(buffer, 0, read)
                }
                if (totalBytes == 0L) {
                    throw IllegalArgumentException(context.getString(R.string.font_error_empty))
                }
            }
        }
        // Validate actual font data before promoting
        val typeface = Typeface.createFromFile(tempFile)
            ?: throw IllegalArgumentException(context.getString(R.string.font_error_invalid))
        // Touch style to confirm native font table loaded
        typeface.style

        if (!tempFile.renameTo(targetFile)) {
            tempFile.copyTo(targetFile, overwrite = true)
            tempFile.delete()
        }
        cache.put(targetFile, FontFamily(typeface))
        displayName
    }.onFailure {
        tempFile.delete()
    }
}

suspend fun importCustomFont(context: Context, uri: Uri): Result<String> =
    importCustomFontFile(context, uri, customFontFile(context), clockFontCache)

private fun workSansWeight(weight: ClockFontWeight): FontWeight =
    if (weight == ClockFontWeight.BOLD) FontWeight.Medium else FontWeight.Normal

fun resolveClockFontSpec(
    context: Context,
    presetId: String?,
    appFontPresetId: String? = null,
    weightId: String? = null,
): ClockFontSpec {
    val resolvedWeight = ClockFontWeight.fromId(weightId)
    return when (ClockFontPreset.fromId(presetId)) {
        ClockFontPreset.FOLLOW_APP -> resolveFollowAppClockFontSpec(context, appFontPresetId, resolvedWeight)
        ClockFontPreset.JOSEFIN_SANS -> ClockFontSpec(JosefinSans, resolvedWeight.fontWeight)
        ClockFontPreset.WORK_SANS -> ClockFontSpec(WorkSans, workSansWeight(resolvedWeight))
        ClockFontPreset.SERIF -> ClockFontSpec(FontFamily.Serif, resolvedWeight.fontWeight)
        ClockFontPreset.MONO -> ClockFontSpec(RobotoMono, resolvedWeight.fontWeight)
        ClockFontPreset.DIGITAL -> ClockFontSpec(DigitalSevenSegment, resolvedWeight.fontWeight)
        ClockFontPreset.CUSTOM -> {
            clockFontCache.getOrLoad(customFontFile(context))?.let { family ->
                ClockFontSpec(family, FontWeight.Normal)
            } ?: ClockFontSpec(JosefinSans, resolvedWeight.fontWeight)
        }
    }
}

private fun resolveFollowAppClockFontSpec(
    context: Context,
    appFontPresetId: String?,
    weight: ClockFontWeight,
): ClockFontSpec = when (AppFontPreset.fromId(appFontPresetId)) {
    AppFontPreset.DEFAULT,
    AppFontPreset.JOSEFIN_SANS,
    -> ClockFontSpec(JosefinSans, weight.fontWeight)
    AppFontPreset.SYSTEM -> ClockFontSpec(FontFamily.Default, weight.fontWeight)
    AppFontPreset.WORK_SANS -> ClockFontSpec(WorkSans, workSansWeight(weight))
    AppFontPreset.SERIF -> ClockFontSpec(FontFamily.Serif, weight.fontWeight)
    AppFontPreset.MONO -> ClockFontSpec(RobotoMono, weight.fontWeight)
    AppFontPreset.CUSTOM -> {
        resolveAppFontFamily(context, AppFontPreset.CUSTOM)?.let { family ->
            ClockFontSpec(family, FontWeight.Normal)
        } ?: ClockFontSpec(JosefinSans, weight.fontWeight)
    }
}

private fun weightedSystemTypeface(base: Typeface, weight: ClockFontWeight): Typeface =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val numericWeight = when (weight) {
            ClockFontWeight.LIGHT -> 300
            ClockFontWeight.REGULAR -> 400
            ClockFontWeight.BOLD -> 700
        }
        Typeface.create(base, numericWeight, false)
    } else if (weight == ClockFontWeight.BOLD) {
        Typeface.create(base, Typeface.BOLD)
    } else {
        base
    }

fun resolveClockOutlineTypeface(
    context: Context,
    presetId: String?,
    appFontPresetId: String? = null,
    weightId: String? = null,
): Typeface {
    val resolvedWeight = ClockFontWeight.fromId(weightId)

    val josefinTypeface = {
        val resId = when (resolvedWeight) {
            ClockFontWeight.LIGHT -> R.font.josefin_sans_light
            ClockFontWeight.REGULAR -> R.font.josefin_sans_regular
            ClockFontWeight.BOLD -> R.font.josefin_sans_bold
        }
        runCatching { ResourcesCompat.getFont(context, resId) }.getOrNull()
            ?: weightedSystemTypeface(Typeface.DEFAULT, resolvedWeight)
    }

    val monoTypeface = {
        val resId = when (resolvedWeight) {
            ClockFontWeight.LIGHT -> R.font.roboto_mono_light
            ClockFontWeight.REGULAR -> R.font.roboto_mono_regular
            ClockFontWeight.BOLD -> R.font.roboto_mono_bold
        }
        runCatching { ResourcesCompat.getFont(context, resId) }.getOrNull()
            ?: weightedSystemTypeface(Typeface.MONOSPACE, resolvedWeight)
    }

    val workSansTypeface = {
        val resId = if (resolvedWeight == ClockFontWeight.BOLD) {
            R.font.work_sans_medium
        } else {
            R.font.work_sans_regular
        }
        runCatching { ResourcesCompat.getFont(context, resId) }.getOrNull() ?: josefinTypeface()
    }

    val digitalTypeface = {
        val resId = when (resolvedWeight) {
            ClockFontWeight.LIGHT -> R.font.dseg7_classic_light
            ClockFontWeight.REGULAR -> R.font.dseg7_classic_regular
            ClockFontWeight.BOLD -> R.font.dseg7_classic_bold
        }
        runCatching { ResourcesCompat.getFont(context, resId) }.getOrNull() ?: josefinTypeface()
    }

    return when (ClockFontPreset.fromId(presetId)) {
        ClockFontPreset.FOLLOW_APP -> when (AppFontPreset.fromId(appFontPresetId)) {
            AppFontPreset.DEFAULT,
            AppFontPreset.JOSEFIN_SANS,
            -> josefinTypeface()
            AppFontPreset.SYSTEM -> weightedSystemTypeface(Typeface.DEFAULT, resolvedWeight)
            AppFontPreset.WORK_SANS -> workSansTypeface()
            AppFontPreset.SERIF -> weightedSystemTypeface(Typeface.SERIF, resolvedWeight)
            AppFontPreset.MONO -> monoTypeface()
            AppFontPreset.CUSTOM -> {
                val file = customAppFontFile(context)
                if (file.isFile && file.length() in 1L..MAX_CUSTOM_FONT_BYTES) {
                    runCatching { Typeface.createFromFile(file) }.getOrNull() ?: josefinTypeface()
                } else {
                    josefinTypeface()
                }
            }
        }
        ClockFontPreset.JOSEFIN_SANS -> josefinTypeface()
        ClockFontPreset.WORK_SANS -> workSansTypeface()
        ClockFontPreset.SERIF -> weightedSystemTypeface(Typeface.SERIF, resolvedWeight)
        ClockFontPreset.MONO -> monoTypeface()
        ClockFontPreset.DIGITAL -> digitalTypeface()
        ClockFontPreset.CUSTOM -> {
            val file = customFontFile(context)
            if (file.isFile && file.length() in 1L..MAX_CUSTOM_FONT_BYTES) {
                runCatching { Typeface.createFromFile(file) }.getOrNull() ?: josefinTypeface()
            } else {
                josefinTypeface()
            }
        }
    }
}
