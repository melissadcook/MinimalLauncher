package com.example.minimallauncher

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import kotlin.math.roundToInt

enum class ThemePreference {
    SYSTEM,
    LIGHT,
    DARK
}

enum class FontPreference {
    OPENDYSLEXIC,
    SYSTEM_SANS
}

enum class TextSizePreference(val scale: Float) {
    COMPACT(0.90f),
    NORMAL(1.0f),
    LARGE(1.12f)
}

enum class TempUnit {
    CELSIUS,
    FAHRENHEIT
}

enum class ClockFormatPreference {
    SYSTEM,
    HOUR_12,
    HOUR_24
}

enum class ClockSizePreference(val scale: Float) {
    COMPACT(0.84f),
    NORMAL(1.0f),
    LARGE(1.20f)
}

enum class DateStylePreference {
    SHORT,
    NUMERIC,
    HIDDEN
}

enum class IconStylePreference {
    BOXED,
    PLAIN,
    TEXT_ONLY
}

enum class RowSpacingPreference(val minHeightDp: Int, val verticalPaddingDp: Int) {
    COMPACT(48, 6),
    NORMAL(58, 9),
    AIRY(68, 13)
}

@Immutable
data class LauncherSettings(
    val theme: ThemePreference = ThemePreference.SYSTEM,
    val font: FontPreference = FontPreference.OPENDYSLEXIC,
    val textSize: TextSizePreference = TextSizePreference.NORMAL,
    val tempUnit: TempUnit = TempUnit.CELSIUS,
    val clockFormat: ClockFormatPreference = ClockFormatPreference.SYSTEM,
    val showClockSeconds: Boolean = false,
    val showAmPm: Boolean = false,
    val clockSize: ClockSizePreference = ClockSizePreference.NORMAL,
    val dateStyle: DateStylePreference = DateStylePreference.SHORT,
    val iconStyle: IconStylePreference = IconStylePreference.BOXED,
    val rowSpacing: RowSpacingPreference = RowSpacingPreference.NORMAL,
    val showDividers: Boolean = true,
    val showRowArrows: Boolean = true,
    val showWeatherWidget: Boolean = true,
    val showContactsWidget: Boolean = true,
    val maxWidgetContacts: Int = 3,
    val hapticFeedback: Boolean = true,
    val reducedMotion: Boolean = false,
    val appOrder: List<LauncherApp> = LauncherApp.entries,
    val hiddenApps: Set<LauncherApp> = emptySet()
) {
    val visibleApps: List<LauncherApp>
        get() = appOrder.filterNot { it in hiddenApps }.ifEmpty { listOf(LauncherApp.PHONE) }

    fun resolveDarkTheme(systemDarkTheme: Boolean): Boolean = when (theme) {
        ThemePreference.SYSTEM -> systemDarkTheme
        ThemePreference.LIGHT -> false
        ThemePreference.DARK -> true
    }

    fun resolve24HourFormat(systemIs24Hour: Boolean): Boolean = when (clockFormat) {
        ClockFormatPreference.SYSTEM -> systemIs24Hour
        ClockFormatPreference.HOUR_12 -> false
        ClockFormatPreference.HOUR_24 -> true
    }

    fun formatTemperature(celsius: Int): String = when (tempUnit) {
        TempUnit.CELSIUS -> "${celsius}°"
        TempUnit.FAHRENHEIT -> "${((celsius * 9.0 / 5.0) + 32.0).roundToInt()}°"
    }

    fun withAppMoved(app: LauncherApp, delta: Int): LauncherSettings {
        val currentIndex = appOrder.indexOf(app)
        if (currentIndex < 0) return this
        val targetIndex = (currentIndex + delta).coerceIn(0, appOrder.lastIndex)
        if (targetIndex == currentIndex) return this
        val updated = appOrder.toMutableList()
        updated.removeAt(currentIndex)
        updated.add(targetIndex, app)
        return copy(appOrder = updated)
    }

    fun withAppVisibilityToggled(app: LauncherApp): LauncherSettings {
        val isHidden = app in hiddenApps
        return if (isHidden) {
            copy(hiddenApps = hiddenApps - app)
        } else {
            // Keep at least one app visible on the home screen.
            if (visibleApps.size <= 1) this else copy(hiddenApps = hiddenApps + app)
        }
    }
}

object LauncherSettingsRepository {

    private const val PREFS_NAME = "minimal_launcher_settings"
    private const val KEY_THEME = "theme"
    private const val KEY_FONT = "font"
    private const val KEY_TEXT_SIZE = "text_size"
    private const val KEY_TEMP_UNIT = "temp_unit"
    private const val KEY_CLOCK_FORMAT = "clock_format"
    private const val KEY_SHOW_SECONDS = "show_seconds"
    private const val KEY_SHOW_AM_PM = "show_am_pm"
    private const val KEY_CLOCK_SIZE = "clock_size"
    private const val KEY_DATE_STYLE = "date_style"
    private const val KEY_ICON_STYLE = "icon_style"
    private const val KEY_ROW_SPACING = "row_spacing"
    private const val KEY_SHOW_DIVIDERS = "show_dividers"
    private const val KEY_SHOW_ROW_ARROWS = "show_row_arrows"
    private const val KEY_SHOW_WEATHER = "show_weather"
    private const val KEY_SHOW_CONTACTS = "show_contacts"
    private const val KEY_MAX_WIDGET_CONTACTS = "max_widget_contacts"
    private const val KEY_HAPTIC_FEEDBACK = "haptic_feedback"
    private const val KEY_REDUCED_MOTION = "reduced_motion"
    private const val KEY_APP_ORDER = "app_order"
    private const val KEY_HIDDEN_APPS = "hidden_apps"

    fun load(context: Context): LauncherSettings {
        return runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val theme = enumByName(prefs.safeString(KEY_THEME), ThemePreference.SYSTEM)
            val font = enumByName(prefs.safeString(KEY_FONT), FontPreference.OPENDYSLEXIC)
            val textSize = enumByName(prefs.safeString(KEY_TEXT_SIZE), TextSizePreference.NORMAL)
            val tempUnit = enumByName(prefs.safeString(KEY_TEMP_UNIT), TempUnit.CELSIUS)
            val clockFormat = enumByName(prefs.safeString(KEY_CLOCK_FORMAT), ClockFormatPreference.SYSTEM)
            val clockSize = enumByName(prefs.safeString(KEY_CLOCK_SIZE), ClockSizePreference.NORMAL)
            val dateStyle = enumByName(prefs.safeString(KEY_DATE_STYLE), DateStylePreference.SHORT)
            val iconStyle = enumByName(prefs.safeString(KEY_ICON_STYLE), IconStylePreference.BOXED)
            val rowSpacing = enumByName(prefs.safeString(KEY_ROW_SPACING), RowSpacingPreference.NORMAL)
            val maxWidgetContacts = prefs.safeInt(KEY_MAX_WIDGET_CONTACTS, 3).coerceIn(1, 5)

            LauncherSettings(
                theme = theme,
                font = font,
                textSize = textSize,
                tempUnit = tempUnit,
                clockFormat = clockFormat,
                showClockSeconds = prefs.safeBoolean(KEY_SHOW_SECONDS, false),
                showAmPm = prefs.safeBoolean(KEY_SHOW_AM_PM, false),
                clockSize = clockSize,
                dateStyle = dateStyle,
                iconStyle = iconStyle,
                rowSpacing = rowSpacing,
                showDividers = prefs.safeBoolean(KEY_SHOW_DIVIDERS, true),
                showRowArrows = prefs.safeBoolean(KEY_SHOW_ROW_ARROWS, true),
                showWeatherWidget = prefs.safeBoolean(KEY_SHOW_WEATHER, true),
                showContactsWidget = prefs.safeBoolean(KEY_SHOW_CONTACTS, true),
                maxWidgetContacts = maxWidgetContacts,
                hapticFeedback = prefs.safeBoolean(KEY_HAPTIC_FEEDBACK, true),
                reducedMotion = prefs.safeBoolean(KEY_REDUCED_MOTION, false),
                appOrder = parseAppOrder(prefs.safeString(KEY_APP_ORDER)),
                hiddenApps = parseHiddenApps(prefs.safeString(KEY_HIDDEN_APPS))
            )
        }.getOrDefault(LauncherSettings())
    }

    fun save(context: Context, settings: LauncherSettings) {
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit {
                putString(KEY_THEME, settings.theme.name)
                putString(KEY_FONT, settings.font.name)
                putString(KEY_TEXT_SIZE, settings.textSize.name)
                putString(KEY_TEMP_UNIT, settings.tempUnit.name)
                putString(KEY_CLOCK_FORMAT, settings.clockFormat.name)
                putBoolean(KEY_SHOW_SECONDS, settings.showClockSeconds)
                putBoolean(KEY_SHOW_AM_PM, settings.showAmPm)
                putString(KEY_CLOCK_SIZE, settings.clockSize.name)
                putString(KEY_DATE_STYLE, settings.dateStyle.name)
                putString(KEY_ICON_STYLE, settings.iconStyle.name)
                putString(KEY_ROW_SPACING, settings.rowSpacing.name)
                putBoolean(KEY_SHOW_DIVIDERS, settings.showDividers)
                putBoolean(KEY_SHOW_ROW_ARROWS, settings.showRowArrows)
                putBoolean(KEY_SHOW_WEATHER, settings.showWeatherWidget)
                putBoolean(KEY_SHOW_CONTACTS, settings.showContactsWidget)
                putInt(KEY_MAX_WIDGET_CONTACTS, settings.maxWidgetContacts)
                putBoolean(KEY_HAPTIC_FEEDBACK, settings.hapticFeedback)
                putBoolean(KEY_REDUCED_MOTION, settings.reducedMotion)
                putString(KEY_APP_ORDER, settings.appOrder.joinToString(",") { it.name })
                putString(KEY_HIDDEN_APPS, settings.hiddenApps.joinToString(",") { it.name })
            }
        }
    }

    fun isSystemReducedMotion(context: Context): Boolean {
        return runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }

    private fun SharedPreferences.safeString(key: String): String? =
        runCatching { getString(key, null) }.getOrNull()

    private fun SharedPreferences.safeBoolean(key: String, default: Boolean): Boolean =
        runCatching { getBoolean(key, default) }.getOrDefault(default)

    private fun SharedPreferences.safeInt(key: String, default: Int): Int =
        runCatching { getInt(key, default) }.getOrDefault(default)

    private inline fun <reified E : Enum<E>> enumByName(raw: String?, default: E): E {
        if (raw.isNullOrBlank()) return default
        return enumValues<E>().firstOrNull { it.name == raw } ?: default
    }

    internal fun parseAppOrder(raw: String?): List<LauncherApp> {
        if (raw.isNullOrBlank()) return LauncherApp.entries
        val parsed = raw.split(",")
            .mapNotNull { token -> LauncherApp.entries.firstOrNull { it.name == token.trim() } }
            .distinct()
        val missing = LauncherApp.entries.filterNot { it in parsed }
        return parsed + missing
    }

    internal fun parseHiddenApps(raw: String?): Set<LauncherApp> {
        if (raw.isNullOrBlank()) return emptySet()
        return raw.split(",")
            .mapNotNull { token -> LauncherApp.entries.firstOrNull { it.name == token.trim() } }
            .toSet()
    }
}
