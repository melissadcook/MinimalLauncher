package com.example.minimallauncher

import java.util.Calendar
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeedDialAndSettingsTest {

    @Test
    fun speedDialAddsDeduplicatesAndRemovesContacts() {
        val first = SpeedDialRepository.addContact(emptyList(), "Mom", "(306) 555-0101")
        assertEquals(1, first.size)
        assertEquals("Mom", first[0].name)

        // Adding same digits updates/deduplicates cleanly.
        val deduped = SpeedDialRepository.addContact(first, "Mom Cell", "306-555-0101")
        assertEquals(1, deduped.size)
        assertEquals("Mom Cell", deduped[0].name)

        val second = SpeedDialRepository.addContact(deduped, "Dad", "+1 306 555 0199")
        assertEquals(2, second.size)

        val removed = SpeedDialRepository.removeContact(second, second[0].id)
        assertEquals(1, removed.size)
        assertEquals("Dad", removed[0].name)
    }

    @Test
    fun speedDialPreservesOrderOnUpdateRejectsInvalidPhonesAndRespectsMaxLimit() {
        var list = SpeedDialRepository.addContact(emptyList(), "Mom", "306-555-0101")
        val momId = list[0].id
        list = SpeedDialRepository.addContact(list, "Dad", "306-555-0102")
        list = SpeedDialRepository.addContact(list, "Sister", "306-555-0103")

        // Updating an existing number keeps its original slot and id instead of moving to the end.
        val updated = SpeedDialRepository.addContact(list, "Mom Mobile", "(306) 555-0101")
        assertEquals(3, updated.size)
        assertEquals(momId, updated[0].id)
        assertEquals("Mom Mobile", updated[0].name)
        assertEquals("Dad", updated[1].name)

        // Numbers without dialable digits are rejected.
        assertEquals(updated, SpeedDialRepository.addContact(updated, "Bad", "---"))
        assertEquals(updated, SpeedDialRepository.addContact(updated, "Bad2", "+"))
        assertEquals(updated, SpeedDialRepository.addContact(updated, "Bad3", "abc"))

        // Filling up to MAX_CONTACTS caps new additions while still allowing in-place updates.
        var full = emptyList<SpeedDialContact>()
        for (i in 1..SpeedDialRepository.MAX_CONTACTS + 3) {
            full = SpeedDialRepository.addContact(full, "Person $i", "306555${1000 + i}")
        }
        assertEquals(SpeedDialRepository.MAX_CONTACTS, full.size)
        assertEquals("Person 1", full.first().name)
        assertEquals("Person ${SpeedDialRepository.MAX_CONTACTS}", full.last().name)

        val updatedAtCap = SpeedDialRepository.addContact(full, "Updated 1", "306-555-1001")
        assertEquals(SpeedDialRepository.MAX_CONTACTS, updatedAtCap.size)
        assertEquals("Updated 1", updatedAtCap.first().name)
    }

    @Test
    fun speedDialReordersAndSanitizesContacts() {
        var list = SpeedDialRepository.addContact(emptyList(), "  Mom \n Mobile  ", "306-555-0101")
        list = SpeedDialRepository.addContact(list, "Dad", "306-555-0102")
        list = SpeedDialRepository.addContact(list, "Sister", "306-555-0103")

        assertEquals("Mom Mobile", list[0].name)

        // Move Sister up into the top slot and verify boundary clamping.
        val sisterId = list[2].id
        val movedUp = SpeedDialRepository.moveContact(list, sisterId, -1)
        assertEquals(listOf("Mom Mobile", "Sister", "Dad"), movedUp.map { it.name })

        val movedTop = SpeedDialRepository.moveContact(movedUp, sisterId, -5)
        assertEquals(listOf("Sister", "Mom Mobile", "Dad"), movedTop.map { it.name })

        // Moving an unknown ID or past boundaries is a no-op.
        assertEquals(movedTop, SpeedDialRepository.moveContact(movedTop, "missing-id", 1))
        assertEquals(movedTop, SpeedDialRepository.moveContact(movedTop, sisterId, -1))

        // Long names and phone strings are bounded cleanly.
        val longName = "A".repeat(120)
        val longAdded = SpeedDialRepository.addContact(emptyList(), longName, "1".repeat(50))
        assertEquals(SpeedDialRepository.MAX_NAME_LENGTH, longAdded[0].name.length)
        assertEquals(SpeedDialRepository.MAX_PHONE_LENGTH, longAdded[0].phoneNumber.length)
    }

    @Test
    fun speedDialNormalizesPhoneNumbersPreservingLeadingPlus() {
        assertEquals("3065550101", SpeedDialRepository.normalizePhoneNumber("(306) 555-0101"))
        assertEquals("+13065550101", SpeedDialRepository.normalizePhoneNumber("+1 (306) 555-0101"))
    }

    @Test
    fun launcherSettingsResolvesThemeAndFormatsTemperature() {
        val light = LauncherSettings(theme = ThemePreference.LIGHT, tempUnit = TempUnit.CELSIUS)
        assertFalse(light.resolveDarkTheme(systemDarkTheme = true))
        assertEquals("-4°", light.formatTemperature(-4))

        val darkF = LauncherSettings(theme = ThemePreference.DARK, tempUnit = TempUnit.FAHRENHEIT)
        assertTrue(darkF.resolveDarkTheme(systemDarkTheme = false))
        assertEquals("32°", darkF.formatTemperature(0))
        assertEquals("25°", darkF.formatTemperature(-4))
    }

    @Test
    fun launcherSettingsReordersAndProtectsLastVisibleApp() {
        val initial = LauncherSettings()
        val moved = initial.withAppMoved(LauncherApp.MAPS, -1)
        assertEquals(LauncherApp.MAPS, moved.appOrder[0])
        assertEquals(LauncherApp.TEXT_MESSAGES, moved.appOrder[1])

        val movedToTop = initial.withAppMovedToTop(LauncherApp.WEATHER)
        assertEquals(LauncherApp.WEATHER, movedToTop.appOrder[0])
        assertEquals(LauncherApp.TEXT_MESSAGES, movedToTop.appOrder[1])
        assertEquals(movedToTop, movedToTop.withAppMovedToTop(LauncherApp.WEATHER))

        // Hiding all apps except one still leaves that last app protected.
        var current = initial
        for (app in LauncherApp.entries.dropLast(1)) {
            current = current.withAppVisibilityToggled(app)
        }
        assertEquals(listOf(LauncherApp.entries.last()), current.visibleApps)
        val attemptedHideLast = current.withAppVisibilityToggled(LauncherApp.entries.last())
        assertEquals(listOf(LauncherApp.entries.last()), attemptedHideLast.visibleApps)
    }

    @Test
    fun parseAppOrderAppendsMissingApps() {
        val parsed = LauncherSettingsRepository.parseAppOrder("WEATHER,PHONE")
        assertEquals(LauncherApp.WEATHER, parsed[0])
        assertEquals(LauncherApp.PHONE, parsed[1])
        assertEquals(LauncherApp.entries.size, parsed.size)
        assertTrue(LauncherSettings().showContactsWidget)
    }

    @Test
    fun clockFormatAndDisplaySupportSecondsAmPmAndDateStyles() {
        val cal = Calendar.getInstance(Locale.US).apply {
            set(2026, Calendar.DECEMBER, 19, 14, 5, 9)
        }
        val millis = cal.timeInMillis

        val twelveHourWithSec = formatClockDisplay(
            timeMillis = millis,
            use24Hour = false,
            showSeconds = true,
            showAmPm = true,
            dateStyle = DateStylePreference.NUMERIC,
            locale = Locale.US
        )
        assertEquals("2:05:09", twelveHourWithSec.timeText)
        assertEquals("PM", twelveHourWithSec.amPmText)
        assertEquals("2026-12-19", twelveHourWithSec.dateText)

        val twentyFourHourHiddenDate = formatClockDisplay(
            timeMillis = millis,
            use24Hour = true,
            showSeconds = false,
            showAmPm = true,
            dateStyle = DateStylePreference.HIDDEN,
            locale = Locale.US
        )
        assertEquals("14:05", twentyFourHourHiddenDate.timeText)
        assertNull(twentyFourHourHiddenDate.amPmText)
        assertEquals("", twentyFourHourHiddenDate.dateText)

        assertTrue(LauncherSettings(clockFormat = ClockFormatPreference.HOUR_24).resolve24HourFormat(false))
        assertFalse(LauncherSettings(clockFormat = ClockFormatPreference.HOUR_12).resolve24HourFormat(true))
    }

    @Test
    fun customAppLabelsTextCaseBatteryAndNextAlarmFormatCleanly() {
        val renamed = LauncherSettings()
            .withCustomAppLabel(LauncherApp.TEXT_MESSAGES, "  Texts \n Now  ")
            .withCustomAppLabel(LauncherApp.CALCULATOR, "A".repeat(50))

        assertEquals("Texts Now", renamed.formatAppLabel(LauncherApp.TEXT_MESSAGES, "Text Messages", Locale.US))
        assertEquals(
            LauncherSettings.MAX_CUSTOM_LABEL_LENGTH,
            renamed.customAppLabels[LauncherApp.CALCULATOR]?.length
        )

        val upper = renamed.copy(textCase = TextCasePreference.UPPERCASE)
        assertEquals("TEXTS NOW", upper.formatAppLabel(LauncherApp.TEXT_MESSAGES, "Text Messages", Locale.US))
        assertEquals("PHONE", upper.formatAppLabel(LauncherApp.PHONE, "Phone", Locale.US))

        val lower = renamed.copy(textCase = TextCasePreference.LOWERCASE)
        assertEquals("texts now", lower.formatAppLabel(LauncherApp.TEXT_MESSAGES, "Text Messages", Locale.US))

        val cleared = renamed.withCustomAppLabel(LauncherApp.TEXT_MESSAGES, "   ")
        assertEquals("Text Messages", cleared.formatAppLabel(LauncherApp.TEXT_MESSAGES, "Text Messages", Locale.US))

        assertEquals("84%", BatteryStatus(84, isCharging = false).formatLabel())
        assertEquals("84%+", BatteryStatus(84, isCharging = true).formatLabel())

        val cal = Calendar.getInstance(Locale.US).apply {
            set(2026, Calendar.DECEMBER, 21, 7, 30, 0)
        }
        assertEquals(
            "Mon 07:30",
            formatNextAlarmText(cal.timeInMillis, use24Hour = true, locale = Locale.US)
        )
        assertEquals(
            "Mon 7:30 AM",
            formatNextAlarmText(cal.timeInMillis, use24Hour = false, locale = Locale.US)
        )
    }

    @Test
    fun upgradeFromV1PrefsAndCorruptedTokensNeverLosesApps() {
        // Simulates a v1.0.0 saved app_order (which pre-dated CONTACTS) plus corrupted/duplicate tokens.
        val legacyOrder = "TEXT_MESSAGES,MAPS,PHONE,CALCULATOR,CAMERA,PHOTOS,CALENDAR,WEATHER"
        val migrated = LauncherSettingsRepository.parseAppOrder(legacyOrder)
        assertEquals(LauncherApp.entries.size, migrated.size)
        assertTrue(LauncherApp.CONTACTS in migrated)
        assertEquals(LauncherApp.TEXT_MESSAGES, migrated.first())
        assertEquals(LauncherApp.CONTACTS, migrated.last())

        val noisy = LauncherSettingsRepository.parseAppOrder("WEATHER, REMOVED_APP, PHONE, , PHONE")
        assertEquals(LauncherApp.entries.size, noisy.size)
        assertEquals(LauncherApp.WEATHER, noisy[0])
        assertEquals(LauncherApp.PHONE, noisy[1])

        // Even if corrupted storage hides every single app, visibleApps still guarantees Phone is shown.
        val allHidden = LauncherSettings(hiddenApps = LauncherApp.entries.toSet())
        assertEquals(listOf(LauncherApp.PHONE), allHidden.visibleApps)

        val parsedHidden = LauncherSettingsRepository.parseHiddenApps("UNKNOWN, WEATHER, , CALENDAR")
        assertEquals(setOf(LauncherApp.WEATHER, LauncherApp.CALENDAR), parsedHidden)
    }

    @Test
    fun everyCustomizationEnumValueResolvesCleanly() {
        val sampleMillis = Calendar.getInstance(Locale.US).apply {
            set(2026, Calendar.DECEMBER, 20, 21, 45, 30)
        }.timeInMillis

        for (theme in ThemePreference.entries) {
            val s = LauncherSettings(theme = theme)
            s.resolveDarkTheme(true)
            s.resolveDarkTheme(false)
        }
        for (tempUnit in TempUnit.entries) {
            val s = LauncherSettings(tempUnit = tempUnit)
            assertTrue(s.formatTemperature(-15).endsWith("°"))
            assertTrue(s.formatTemperature(0).endsWith("°"))
            assertTrue(s.formatTemperature(32).endsWith("°"))
        }
        for (clockFormat in ClockFormatPreference.entries) {
            for (dateStyle in DateStylePreference.entries) {
                for (showSeconds in listOf(false, true)) {
                    for (showAmPm in listOf(false, true)) {
                        val s = LauncherSettings(
                            clockFormat = clockFormat,
                            dateStyle = dateStyle,
                            showClockSeconds = showSeconds,
                            showAmPm = showAmPm
                        )
                        val display = formatClockDisplay(
                            timeMillis = sampleMillis,
                            use24Hour = s.resolve24HourFormat(false),
                            showSeconds = s.showClockSeconds,
                            showAmPm = s.showAmPm,
                            dateStyle = s.dateStyle,
                            locale = Locale.US
                        )
                        assertTrue(display.timeText.isNotBlank())
                    }
                }
            }
        }
        for (textCase in TextCasePreference.entries) {
            val s = LauncherSettings(textCase = textCase)
                .withCustomAppLabel(LauncherApp.MAPS, "Nav")
            for (app in LauncherApp.entries) {
                assertTrue(s.formatAppLabel(app, app.name, Locale.US).isNotBlank())
            }
        }
        assertTrue(AppLayoutPreference.entries.isNotEmpty())
        assertTrue(AppAlignmentPreference.entries.isNotEmpty())
        assertTrue(IconStylePreference.entries.isNotEmpty())
        assertTrue(RowSpacingPreference.entries.isNotEmpty())
        assertTrue(SwipeAction.entries.isNotEmpty())
        assertTrue(FontPreference.entries.isNotEmpty())
        assertTrue(TextSizePreference.entries.isNotEmpty())
        assertTrue(ClockSizePreference.entries.isNotEmpty())
    }
}
