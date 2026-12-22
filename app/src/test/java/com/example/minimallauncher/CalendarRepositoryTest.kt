package com.example.minimallauncher

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarRepositoryTest {

    @Test
    fun prioritizesWritableFamilyGoogleCalendarAndSkipsReadOnlyCalendars() {
        val holidays = DeviceCalendar(
            id = 1L,
            displayName = "Holidays in Canada",
            accountName = "user@gmail.com",
            accountType = CalendarRepository.GOOGLE_ACCOUNT_TYPE,
            isPrimary = false,
            isWritable = false,
            isVisible = true
        )
        val personal = DeviceCalendar(
            id = 2L,
            displayName = "Personal",
            accountName = "user@gmail.com",
            accountType = CalendarRepository.GOOGLE_ACCOUNT_TYPE,
            isPrimary = true,
            isWritable = true,
            isVisible = true
        )
        val family = DeviceCalendar(
            id = 3L,
            displayName = "Family",
            accountName = "user@gmail.com",
            accountType = CalendarRepository.GOOGLE_ACCOUNT_TYPE,
            isPrimary = false,
            isWritable = true,
            isVisible = true
        )

        val sorted = CalendarRepository.sortCalendars(listOf(holidays, personal, family))
        assertEquals(listOf(3L, 2L, 1L), sorted.map { it.id })

        val defaultSelected = CalendarRepository.selectDefaultWritableCalendar(sorted)
        assertEquals(3L, defaultSelected?.id)

        // Respects explicit user preference if writable
        val preferred = CalendarRepository.selectDefaultWritableCalendar(sorted, preferredCalendarId = 2L)
        assertEquals(2L, preferred?.id)

        // Ignores read-only preference and falls back to writable calendar
        val readOnlyPref = CalendarRepository.selectDefaultWritableCalendar(sorted, preferredCalendarId = 1L)
        assertEquals(3L, readOnlyPref?.id)
    }

    @Test
    fun handlesAllDayEventsInUtcWithoutTimezoneOffByOneDayShift() {
        val regina = ZoneId.of("America/Regina")
        val christmas = LocalDate.of(2026, 12, 25)
        val draft = EventDraft(
            title = "Christmas Day",
            date = christmas,
            allDay = true
        )

        val timing = CalendarRepository.computeEventTiming(draft, regina)
        assertEquals("UTC", timing.timeZoneId)
        assertEquals("P1D", timing.durationIso)
        assertEquals(christmas.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), timing.startMillis)
        assertEquals(christmas.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), timing.endMillis)

        val item = CalendarEventItem(
            instanceId = 1L,
            eventId = 10L,
            calendarId = 3L,
            calendarName = "Family",
            isFamilyCalendar = true,
            isCalendarWritable = true,
            title = "Christmas Day",
            description = "",
            location = "",
            startMillis = timing.startMillis,
            endMillis = timing.endMillis,
            allDay = true
        )
        // Must stay Dec 25 in America/Regina (UTC-6), never shifting backward to Dec 24.
        assertEquals(christmas, item.startLocalDate(regina))
        assertEquals(christmas, item.endLocalDateInclusive(regina))
        assertEquals("All day", CalendarRepository.formatEventTimeRange(item, use24Hour = false, zoneId = regina))
    }

    @Test
    fun buildsSundayFirstMonthGridAndMapsMultiDayEvents() {
        val dec2026 = YearMonth.of(2026, 12)
        val cells = CalendarRepository.buildMonthGridCells(dec2026)
        assertEquals(0, cells.size % 7)
        // Dec 1, 2026 is a Tuesday -> Sunday(0), Monday(1) are null, index 2 is Dec 1
        assertNull(cells[0])
        assertNull(cells[1])
        assertEquals(LocalDate.of(2026, 12, 1), cells[2])
        assertEquals(31, cells.count { it != null })

        val regina = ZoneId.of("America/Regina")
        val tripStart = LocalDate.of(2026, 12, 24).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val tripEnd = LocalDate.of(2026, 12, 27).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val trip = CalendarEventItem(
            instanceId = 9L,
            eventId = 99L,
            calendarId = 3L,
            calendarName = "Family",
            isFamilyCalendar = true,
            isCalendarWritable = true,
            title = "Family Cabin Trip",
            description = "",
            location = "",
            startMillis = tripStart,
            endMillis = tripEnd,
            allDay = true
        )
        val map = CalendarRepository.eventsByDateMap(listOf(trip), regina)
        assertTrue(map[LocalDate.of(2026, 12, 24)]?.size == 1)
        assertTrue(map[LocalDate.of(2026, 12, 25)]?.size == 1)
        assertTrue(map[LocalDate.of(2026, 12, 26)]?.size == 1)
        assertFalse(map.containsKey(LocalDate.of(2026, 12, 27)))
    }

    @Test
    fun computesTimedEventDurationAndParsesRecurrenceAndReminders() {
        val regina = ZoneId.of("America/Regina")
        val draft = EventDraft(
            title = "Soccer Practice",
            date = LocalDate.of(2026, 12, 22),
            startHour = 18,
            startMinute = 30,
            durationMinutes = 90,
            allDay = false,
            recurrence = EventRecurrence.WEEKLY,
            reminder = ReminderOption.THIRTY_MIN
        )
        val timing = CalendarRepository.computeEventTiming(draft, regina)
        assertEquals("America/Regina", timing.timeZoneId)
        assertEquals("PT5400S", timing.durationIso)
        assertEquals(90L * 60_000L, timing.endMillis - timing.startMillis)

        assertEquals(EventRecurrence.WEEKLY, EventRecurrence.fromRrule("FREQ=WEEKLY;BYDAY=TU"))
        assertEquals("Repeats weekly", CalendarRepository.formatRecurrenceSummary("FREQ=WEEKLY;BYDAY=TU"))
        assertEquals(ReminderOption.ONE_HOUR, ReminderOption.fromMinutes(60))
        assertEquals(ReminderOption.NONE, ReminderOption.fromMinutes(null))
        assertEquals(ReminderOption.THIRTY_MIN, ReminderOption.fromMinutes(-1))
    }

    @Test
    fun preservesComplexRruleMultiDayAllDaySpanAndLongRunningEvents() {
        val regina = ZoneId.of("America/Regina")
        val complexRrule = "FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,WE"
        val multiDayStart = LocalDate.of(2026, 12, 24).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val multiDayEnd = LocalDate.of(2026, 12, 27).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val event = CalendarEventItem(
            instanceId = 1L,
            eventId = 42L,
            calendarId = 1L,
            calendarName = "Family",
            isFamilyCalendar = true,
            isCalendarWritable = true,
            title = "Holiday Trip",
            description = "",
            location = "",
            startMillis = multiDayStart,
            endMillis = multiDayEnd,
            allDay = true,
            rrule = complexRrule
        )
        val draft = CalendarRepository.draftFromEvent(event, regina)
        assertEquals(3, draft.allDaySpanDays)
        assertEquals(complexRrule, CalendarRepository.resolveEffectiveRrule(draft))
        assertEquals("FREQ=DAILY", CalendarRepository.resolveEffectiveRrule(draft.copy(recurrence = EventRecurrence.DAILY)))
        val timing = CalendarRepository.computeEventTiming(draft, regina)
        assertEquals("P3D", timing.durationIso)
        assertEquals(multiDayEnd, timing.endMillis)

        // Ongoing event that started 90 days before December 2026 must still appear inside Dec 2026
        val longStart = LocalDate.of(2026, 9, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val longEnd = LocalDate.of(2026, 12, 10).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val longEvent = event.copy(startMillis = longStart, endMillis = longEnd)
        val decMap = CalendarRepository.eventsByDateMap(
            events = listOf(longEvent),
            zoneId = regina,
            rangeStart = LocalDate.of(2026, 12, 1),
            rangeEndInclusive = LocalDate.of(2026, 12, 31)
        )
        assertTrue(decMap[LocalDate.of(2026, 12, 5)]?.size == 1)
    }
}
