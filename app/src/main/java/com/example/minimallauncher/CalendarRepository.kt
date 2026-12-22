package com.example.minimallauncher

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.CalendarContract
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class DeviceCalendar(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String,
    val isPrimary: Boolean,
    val isWritable: Boolean,
    val isVisible: Boolean,
    val colorInt: Int = 0
) {
    val isGoogleAccount: Boolean
        get() = accountType.equals(CalendarRepository.GOOGLE_ACCOUNT_TYPE, ignoreCase = true)

    val isFamilyCalendar: Boolean
        get() = displayName.contains("family", ignoreCase = true)

    val badgeLabel: String
        get() = when {
            isFamilyCalendar -> "FAMILY"
            displayName.isNotBlank() -> displayName.take(14).uppercase(Locale.US)
            else -> "CALENDAR"
        }
}

@Immutable
data class EventAttendee(
    val name: String,
    val email: String,
    val status: Int
) {
    val displayName: String
        get() = name.ifBlank { email }

    val statusLabel: String
        get() = when (status) {
            CalendarContract.Attendees.ATTENDEE_STATUS_ACCEPTED -> "Going"
            CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED -> "No"
            CalendarContract.Attendees.ATTENDEE_STATUS_TENTATIVE -> "Maybe"
            else -> "Invited"
        }
}

enum class EventRecurrence(val rrule: String?, val label: String) {
    NONE(null, "None"),
    DAILY("FREQ=DAILY", "Daily"),
    WEEKLY("FREQ=WEEKLY", "Weekly"),
    MONTHLY("FREQ=MONTHLY", "Monthly"),
    YEARLY("FREQ=YEARLY", "Yearly");

    companion object {
        fun fromRrule(rrule: String?): EventRecurrence {
            val upper = rrule?.uppercase(Locale.US).orEmpty()
            return when {
                upper.contains("FREQ=DAILY") -> DAILY
                upper.contains("FREQ=WEEKLY") -> WEEKLY
                upper.contains("FREQ=MONTHLY") -> MONTHLY
                upper.contains("FREQ=YEARLY") -> YEARLY
                else -> NONE
            }
        }
    }
}

enum class ReminderOption(val minutes: Int?, val label: String) {
    NONE(null, "None"),
    AT_TIME(0, "At time"),
    TEN_MIN(10, "10m before"),
    THIRTY_MIN(30, "30m before"),
    ONE_HOUR(60, "1h before"),
    ONE_DAY(1440, "1d before");

    companion object {
        fun fromMinutes(minutes: Int?): ReminderOption {
            if (minutes == null) return NONE
            if (minutes == CalendarContract.Reminders.MINUTES_DEFAULT) return THIRTY_MIN
            return entries.firstOrNull { it.minutes == minutes }
                ?: when {
                    minutes <= 0 -> AT_TIME
                    minutes <= 15 -> TEN_MIN
                    minutes <= 45 -> THIRTY_MIN
                    minutes <= 180 -> ONE_HOUR
                    else -> ONE_DAY
                }
        }
    }
}

@Immutable
data class CalendarEventItem(
    val instanceId: Long,
    val eventId: Long,
    val calendarId: Long,
    val calendarName: String,
    val isFamilyCalendar: Boolean,
    val isCalendarWritable: Boolean,
    val title: String,
    val description: String,
    val location: String,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    val rrule: String? = null,
    val reminderMinutes: Int? = null,
    val attendees: List<EventAttendee> = emptyList()
) {
    val isRecurring: Boolean
        get() = !rrule.isNullOrBlank()

    fun startLocalDate(zoneId: ZoneId = ZoneId.systemDefault()): LocalDate {
        val zone = if (allDay) ZoneOffset.UTC else zoneId
        return Instant.ofEpochMilli(startMillis).atZone(zone).toLocalDate()
    }

    fun endLocalDateInclusive(zoneId: ZoneId = ZoneId.systemDefault()): LocalDate {
        return if (allDay) {
            val exclusive = Instant.ofEpochMilli(endMillis).atZone(ZoneOffset.UTC).toLocalDate()
            val start = startLocalDate(zoneId)
            val inclusive = exclusive.minusDays(1)
            if (inclusive.isBefore(start)) start else inclusive
        } else {
            val endAdjusted = if (endMillis > startMillis) endMillis - 1L else startMillis
            Instant.ofEpochMilli(endAdjusted).atZone(zoneId).toLocalDate()
        }
    }
}

@Immutable
data class EventDraft(
    val editingEventId: Long? = null,
    val calendarId: Long? = null,
    val title: String = "",
    val date: LocalDate = LocalDate.now(),
    val startHour: Int = 9,
    val startMinute: Int = 0,
    val durationMinutes: Int = 60,
    val allDay: Boolean = false,
    val location: String = "",
    val description: String = "",
    val recurrence: EventRecurrence = EventRecurrence.NONE,
    val reminder: ReminderOption = ReminderOption.THIRTY_MIN,
    val originalRrule: String? = null,
    val allDaySpanDays: Int = 1,
    val originalDate: LocalDate? = null,
    val calendarDisplayName: String? = null
)

val EventDraftSaver: Saver<EventDraft?, Any> = listSaver(
    save = { draft ->
        if (draft == null) {
            emptyList()
        } else {
            listOf(
                draft.editingEventId ?: -1L,
                draft.calendarId ?: -1L,
                draft.title,
                draft.date.toEpochDay(),
                draft.startHour,
                draft.startMinute,
                draft.durationMinutes,
                draft.allDay,
                draft.location,
                draft.description,
                draft.recurrence.name,
                draft.reminder.name,
                draft.originalRrule.orEmpty(),
                draft.allDaySpanDays,
                draft.originalDate?.toEpochDay() ?: Long.MIN_VALUE,
                draft.calendarDisplayName.orEmpty()
            )
        }
    },
    restore = { raw ->
        if (raw.size < 12) {
            null
        } else {
            val editId = (raw[0] as? Long)?.takeIf { it >= 0L }
            val calId = (raw[1] as? Long)?.takeIf { it >= 0L }
            val epochDay = (raw[3] as? Long) ?: LocalDate.now().toEpochDay()
            val origRrule = (raw.getOrNull(12) as? String)?.takeIf { it.isNotBlank() }
            val spanDays = ((raw.getOrNull(13) as? Int) ?: 1).coerceAtLeast(1)
            val origDateEpoch = (raw.getOrNull(14) as? Long)?.takeIf { it != Long.MIN_VALUE }
            val origDate = origDateEpoch?.let { runCatching { LocalDate.ofEpochDay(it) }.getOrNull() }
            val calName = (raw.getOrNull(15) as? String)?.takeIf { it.isNotBlank() }
            EventDraft(
                editingEventId = editId,
                calendarId = calId,
                title = raw[2] as? String ?: "",
                date = runCatching { LocalDate.ofEpochDay(epochDay) }.getOrDefault(LocalDate.now()),
                startHour = (raw[4] as? Int ?: 9).coerceIn(0, 23),
                startMinute = (raw[5] as? Int ?: 0).coerceIn(0, 59),
                durationMinutes = (raw[6] as? Int ?: 60).coerceIn(15, 1440),
                allDay = raw[7] as? Boolean ?: false,
                location = raw[8] as? String ?: "",
                description = raw[9] as? String ?: "",
                recurrence = EventRecurrence.entries.firstOrNull { it.name == raw[10] as? String }
                    ?: EventRecurrence.NONE,
                reminder = ReminderOption.entries.firstOrNull { it.name == raw[11] as? String }
                    ?: ReminderOption.THIRTY_MIN,
                originalRrule = origRrule,
                allDaySpanDays = spanDays,
                originalDate = origDate,
                calendarDisplayName = calName
            )
        }
    }
)

/**
 * Pure date, grid, filtering, and two-way Android CalendarContract operations.
 * Writes directly into Android's Calendar Provider so Google's system Calendar Sync Adapter
 * syncs Personal and Family Calendar events automatically in the background.
 */
object CalendarRepository {

    const val GOOGLE_ACCOUNT_TYPE = "com.google"
    private const val PREFS_NAME = "minimal_launcher_calendar"
    private const val KEY_PREFERRED_CALENDAR_ID = "preferred_calendar_id"

    fun hasReadPermission(context: Context): Boolean = runCatching {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun hasWritePermission(context: Context): Boolean = runCatching {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun loadPreferredCalendarId(context: Context): Long? = runCatching {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_PREFERRED_CALENDAR_ID)) null
        else prefs.getLong(KEY_PREFERRED_CALENDAR_ID, -1L).takeIf { it >= 0L }
    }.getOrNull()

    fun savePreferredCalendarId(context: Context, calendarId: Long) {
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit { putLong(KEY_PREFERRED_CALENDAR_ID, calendarId) }
        }
    }

    fun selectDefaultWritableCalendar(
        calendars: List<DeviceCalendar>,
        preferredCalendarId: Long? = null
    ): DeviceCalendar? {
        val writable = calendars.filter { it.isWritable }
        if (writable.isEmpty()) return null
        if (preferredCalendarId != null) {
            writable.firstOrNull { it.id == preferredCalendarId }?.let { return it }
        }
        return writable.firstOrNull { it.isGoogleAccount && it.isFamilyCalendar }
            ?: writable.firstOrNull { it.isGoogleAccount && it.isPrimary }
            ?: writable.firstOrNull { it.isGoogleAccount }
            ?: writable.firstOrNull { it.isPrimary }
            ?: writable.first()
    }

    suspend fun loadCalendars(context: Context): List<DeviceCalendar> = withContext(Dispatchers.IO) {
        if (!hasReadPermission(context)) return@withContext emptyList()
        runCatching {
            val projection = arrayOf(
                CalendarContract.Calendars._ID,
                CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                CalendarContract.Calendars.ACCOUNT_NAME,
                CalendarContract.Calendars.ACCOUNT_TYPE,
                CalendarContract.Calendars.IS_PRIMARY,
                CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
                CalendarContract.Calendars.VISIBLE,
                CalendarContract.Calendars.CALENDAR_COLOR
            )
            val result = mutableListOf<DeviceCalendar>()
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                projection,
                "${CalendarContract.Calendars.VISIBLE} = 1",
                null,
                null
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndex(CalendarContract.Calendars._ID)
                val nameIdx = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME)
                val accNameIdx = cursor.getColumnIndex(CalendarContract.Calendars.ACCOUNT_NAME)
                val accTypeIdx = cursor.getColumnIndex(CalendarContract.Calendars.ACCOUNT_TYPE)
                val primaryIdx = cursor.getColumnIndex(CalendarContract.Calendars.IS_PRIMARY)
                val accessIdx = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL)
                val visibleIdx = cursor.getColumnIndex(CalendarContract.Calendars.VISIBLE)
                val colorIdx = cursor.getColumnIndex(CalendarContract.Calendars.CALENDAR_COLOR)

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                    val displayName = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                        .orEmpty().trim()
                    val accountName = (if (accNameIdx >= 0) cursor.getString(accNameIdx) else null)
                        .orEmpty().trim()
                    val accountType = (if (accTypeIdx >= 0) cursor.getString(accTypeIdx) else null)
                        .orEmpty().trim()
                    val isPrimary = primaryIdx >= 0 && cursor.getInt(primaryIdx) == 1
                    val accessLevel = if (accessIdx >= 0) cursor.getInt(accessIdx) else 0
                    val isVisible = visibleIdx < 0 || cursor.getInt(visibleIdx) == 1
                    val colorInt = if (colorIdx >= 0) cursor.getInt(colorIdx) else 0
                    val resolvedName = displayName.ifBlank { accountName.ifBlank { "Calendar" } }

                    result.add(
                        DeviceCalendar(
                            id = id,
                            displayName = resolvedName,
                            accountName = accountName,
                            accountType = accountType,
                            isPrimary = isPrimary,
                            isWritable = accessLevel >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR,
                            isVisible = isVisible,
                            colorInt = colorInt
                        )
                    )
                }
            }
            sortCalendars(result)
        }.getOrDefault(emptyList())
    }

    internal fun sortCalendars(calendars: List<DeviceCalendar>): List<DeviceCalendar> {
        return calendars.sortedWith(
            compareByDescending<DeviceCalendar> { it.isFamilyCalendar }
                .thenByDescending { it.isGoogleAccount && it.isPrimary }
                .thenByDescending { it.isWritable }
                .thenBy { it.displayName.lowercase(Locale.US) }
        )
    }

    suspend fun loadEventsForRange(
        context: Context,
        startDate: LocalDate,
        endDateInclusive: LocalDate,
        calendars: List<DeviceCalendar>,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<CalendarEventItem> = withContext(Dispatchers.IO) {
        if (!hasReadPermission(context)) return@withContext emptyList()
        runCatching {
            val calendarMap = calendars.associateBy { it.id }
            // Pad by 1 day on both sides so UTC all-day boundaries never clip in negative/positive timezones.
            val rangeStartMillis = startDate.minusDays(1).atStartOfDay(zoneId).toInstant().toEpochMilli()
            val rangeEndMillis = endDateInclusive.plusDays(2).atStartOfDay(zoneId).toInstant().toEpochMilli()

            val uriBuilder = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(uriBuilder, rangeStartMillis)
            ContentUris.appendId(uriBuilder, rangeEndMillis)

            val projection = arrayOf(
                CalendarContract.Instances._ID,
                CalendarContract.Instances.EVENT_ID,
                CalendarContract.Instances.CALENDAR_ID,
                CalendarContract.Instances.TITLE,
                CalendarContract.Instances.DESCRIPTION,
                CalendarContract.Instances.EVENT_LOCATION,
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY,
                CalendarContract.Instances.RRULE
            )

            val items = mutableListOf<CalendarEventItem>()
            context.contentResolver.query(
                uriBuilder.build(),
                projection,
                "${CalendarContract.Instances.VISIBLE} = 1",
                null,
                "${CalendarContract.Instances.BEGIN} ASC, ${CalendarContract.Instances.TITLE} ASC"
            )?.use { cursor ->
                val instIdx = cursor.getColumnIndex(CalendarContract.Instances._ID)
                val eventIdx = cursor.getColumnIndex(CalendarContract.Instances.EVENT_ID)
                val calIdx = cursor.getColumnIndex(CalendarContract.Instances.CALENDAR_ID)
                val titleIdx = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                val descIdx = cursor.getColumnIndex(CalendarContract.Instances.DESCRIPTION)
                val locIdx = cursor.getColumnIndex(CalendarContract.Instances.EVENT_LOCATION)
                val beginIdx = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                val endIdx = cursor.getColumnIndex(CalendarContract.Instances.END)
                val allDayIdx = cursor.getColumnIndex(CalendarContract.Instances.ALL_DAY)
                val rruleIdx = cursor.getColumnIndex(CalendarContract.Instances.RRULE)

                while (cursor.moveToNext()) {
                    val instanceId = if (instIdx >= 0) cursor.getLong(instIdx) else continue
                    val eventId = if (eventIdx >= 0) cursor.getLong(eventIdx) else continue
                    val calId = if (calIdx >= 0) cursor.getLong(calIdx) else -1L
                    val title = (if (titleIdx >= 0) cursor.getString(titleIdx) else null)
                        .orEmpty().trim().ifBlank { "(No title)" }
                    val description = (if (descIdx >= 0) cursor.getString(descIdx) else null)
                        .orEmpty().trim()
                    val location = (if (locIdx >= 0) cursor.getString(locIdx) else null)
                        .orEmpty().trim()
                    val begin = if (beginIdx >= 0) cursor.getLong(beginIdx) else continue
                    val end = if (endIdx >= 0) cursor.getLong(endIdx) else begin
                    val allDay = allDayIdx >= 0 && cursor.getInt(allDayIdx) == 1
                    val rrule = (if (rruleIdx >= 0) cursor.getString(rruleIdx) else null)
                        ?.trim()?.takeIf { it.isNotEmpty() }

                    val cal = calendarMap[calId]
                    val item = CalendarEventItem(
                        instanceId = instanceId,
                        eventId = eventId,
                        calendarId = calId,
                        calendarName = cal?.displayName ?: "Calendar",
                        isFamilyCalendar = cal?.isFamilyCalendar == true,
                        isCalendarWritable = cal?.isWritable == true,
                        title = title,
                        description = description,
                        location = location,
                        startMillis = begin,
                        endMillis = maxOf(end, begin),
                        allDay = allDay,
                        rrule = rrule
                    )
                    val evStart = item.startLocalDate(zoneId)
                    val evEnd = item.endLocalDateInclusive(zoneId)
                    if (!evEnd.isBefore(startDate) && !evStart.isAfter(endDateInclusive)) {
                        items.add(item)
                    }
                }
            }

            items.sortedWith(
                compareBy<CalendarEventItem> { it.startLocalDate(zoneId) }
                    .thenByDescending { it.allDay }
                    .thenBy { it.startMillis }
                    .thenBy { it.title.lowercase(Locale.US) }
            )
        }.getOrDefault(emptyList())
    }

    suspend fun loadEventDetails(
        context: Context,
        event: CalendarEventItem
    ): CalendarEventItem = withContext(Dispatchers.IO) {
        if (!hasReadPermission(context)) return@withContext event
        val attendees = runCatching {
            val list = mutableListOf<EventAttendee>()
            val projection = arrayOf(
                CalendarContract.Attendees.ATTENDEE_NAME,
                CalendarContract.Attendees.ATTENDEE_EMAIL,
                CalendarContract.Attendees.ATTENDEE_STATUS
            )
            context.contentResolver.query(
                CalendarContract.Attendees.CONTENT_URI,
                projection,
                "${CalendarContract.Attendees.EVENT_ID} = ?",
                arrayOf(event.eventId.toString()),
                null
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(CalendarContract.Attendees.ATTENDEE_NAME)
                val emailIdx = cursor.getColumnIndex(CalendarContract.Attendees.ATTENDEE_EMAIL)
                val statusIdx = cursor.getColumnIndex(CalendarContract.Attendees.ATTENDEE_STATUS)
                while (cursor.moveToNext()) {
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null).orEmpty().trim()
                    val email = (if (emailIdx >= 0) cursor.getString(emailIdx) else null).orEmpty().trim()
                    val status = if (statusIdx >= 0) cursor.getInt(statusIdx) else 0
                    if (name.isNotEmpty() || email.isNotEmpty()) {
                        list.add(EventAttendee(name, email, status))
                    }
                }
            }
            list.distinctBy { it.email.ifBlank { it.name }.lowercase(Locale.US) }
        }.getOrDefault(emptyList())

        val reminderMinutes = runCatching {
            var firstMinutes: Int? = null
            context.contentResolver.query(
                CalendarContract.Reminders.CONTENT_URI,
                arrayOf(CalendarContract.Reminders.MINUTES),
                "${CalendarContract.Reminders.EVENT_ID} = ?",
                arrayOf(event.eventId.toString()),
                "${CalendarContract.Reminders.MINUTES} ASC"
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(CalendarContract.Reminders.MINUTES)
                    if (idx >= 0) {
                        firstMinutes = cursor.getInt(idx)
                    }
                }
            }
            firstMinutes
        }.getOrNull()

        event.copy(
            attendees = attendees,
            reminderMinutes = reminderMinutes
        )
    }

    suspend fun saveEvent(
        context: Context,
        draft: EventDraft,
        calendarId: Long,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long? = withContext(Dispatchers.IO) {
        if (!hasWritePermission(context)) return@withContext null
        val cleanedTitle = draft.title.trim()
        if (cleanedTitle.isEmpty()) return@withContext null

        val editingId = draft.editingEventId
        val effectiveRrule = resolveEffectiveRrule(draft)
        val timing = computeEventTiming(draft, zoneId)
        val preservedMasterStartMillis = if (
            editingId != null &&
            !draft.originalRrule.isNullOrBlank() &&
            draft.originalDate != null &&
            draft.date == draft.originalDate
        ) {
            queryMasterEventStartMillis(context, editingId)
        } else {
            null
        }
        val finalStartMillis = preservedMasterStartMillis ?: timing.startMillis
        val finalEndMillis = if (preservedMasterStartMillis != null) {
            preservedMasterStartMillis + (timing.endMillis - timing.startMillis)
        } else {
            timing.endMillis
        }

        val values = ContentValues().apply {
            if (editingId == null) {
                put(CalendarContract.Events.CALENDAR_ID, calendarId)
            }
            put(CalendarContract.Events.TITLE, cleanedTitle)
            put(CalendarContract.Events.DESCRIPTION, draft.description.trim())
            put(CalendarContract.Events.EVENT_LOCATION, draft.location.trim())
            put(CalendarContract.Events.DTSTART, finalStartMillis)
            put(CalendarContract.Events.ALL_DAY, if (draft.allDay) 1 else 0)
            put(CalendarContract.Events.EVENT_TIMEZONE, timing.timeZoneId)
            if (effectiveRrule != null) {
                put(CalendarContract.Events.RRULE, effectiveRrule)
                put(CalendarContract.Events.DURATION, timing.durationIso)
                putNull(CalendarContract.Events.DTEND)
            } else {
                putNull(CalendarContract.Events.RRULE)
                putNull(CalendarContract.Events.DURATION)
                put(CalendarContract.Events.DTEND, finalEndMillis)
            }
        }

        val eventId = runCatching {
            if (editingId != null) {
                val updateUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, editingId)
                val updated = context.contentResolver.update(updateUri, values, null, null)
                if (updated > 0) editingId else null
            } else {
                val inserted = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                inserted?.lastPathSegment?.toLongOrNull()
            }
        }.getOrNull() ?: return@withContext null

        // Sync reminder cleanly
        runCatching {
            context.contentResolver.delete(
                CalendarContract.Reminders.CONTENT_URI,
                "${CalendarContract.Reminders.EVENT_ID} = ?",
                arrayOf(eventId.toString())
            )
            val mins = draft.reminder.minutes
            if (mins != null) {
                val remValues = ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, eventId)
                    put(CalendarContract.Reminders.MINUTES, mins)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                }
                context.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, remValues)
            }
        }

        savePreferredCalendarId(context, calendarId)
        eventId
    }

    suspend fun deleteEvent(context: Context, eventId: Long): Boolean = withContext(Dispatchers.IO) {
        if (!hasWritePermission(context)) return@withContext false
        runCatching {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            context.contentResolver.delete(uri, null, null) > 0
        }.getOrDefault(false)
    }

    fun openSystemInsertEvent(context: Context, draft: EventDraft): Boolean {
        val (startMillis, endMillis, _, _) = computeEventTiming(draft)
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, draft.title.trim())
            putExtra(CalendarContract.Events.EVENT_LOCATION, draft.location.trim())
            putExtra(CalendarContract.Events.DESCRIPTION, draft.description.trim())
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
            putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, draft.allDay)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun openAppSettings(context: Context): Boolean {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    internal data class ComputedEventTiming(
        val startMillis: Long,
        val endMillis: Long,
        val timeZoneId: String,
        val durationIso: String
    )

    private fun queryMasterEventStartMillis(context: Context, eventId: Long): Long? {
        return runCatching {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            context.contentResolver.query(
                uri,
                arrayOf(CalendarContract.Events.DTSTART),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(CalendarContract.Events.DTSTART)
                    if (idx >= 0) cursor.getLong(idx) else null
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    internal fun resolveEffectiveRrule(draft: EventDraft): String? {
        val original = draft.originalRrule?.takeIf { it.isNotBlank() }
        if (original != null && EventRecurrence.fromRrule(original) == draft.recurrence) {
            return original
        }
        return draft.recurrence.rrule
    }

    internal fun computeEventTiming(
        draft: EventDraft,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): ComputedEventTiming {
        return if (draft.allDay) {
            val spanDays = draft.allDaySpanDays.coerceAtLeast(1)
            val startUtc = draft.date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val endUtc = draft.date.plusDays(spanDays.toLong()).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            ComputedEventTiming(startUtc, endUtc, "UTC", "P${spanDays}D")
        } else {
            val startTime = LocalTime.of(draft.startHour.coerceIn(0, 23), draft.startMinute.coerceIn(0, 59))
            val startZoned = ZonedDateTime.of(draft.date, startTime, zoneId)
            val durationMins = draft.durationMinutes.coerceIn(15, 1440)
            val endZoned = startZoned.plusMinutes(durationMins.toLong())
            ComputedEventTiming(
                startMillis = startZoned.toInstant().toEpochMilli(),
                endMillis = endZoned.toInstant().toEpochMilli(),
                timeZoneId = zoneId.id,
                durationIso = "PT${durationMins * 60}S"
            )
        }
    }

    fun buildMonthGridCells(yearMonth: YearMonth): List<LocalDate?> {
        val firstDay = yearMonth.atDay(1)
        // Sunday-first week (0 = Sunday, 1 = Monday, ..., 6 = Saturday)
        val leadingBlanks = firstDay.dayOfWeek.value % 7
        val daysInMonth = yearMonth.lengthOfMonth()
        val totalRaw = leadingBlanks + daysInMonth
        val paddedTotal = ((totalRaw + 6) / 7) * 7
        return List(paddedTotal) { index ->
            val dayNum = index - leadingBlanks + 1
            if (dayNum in 1..daysInMonth) yearMonth.atDay(dayNum) else null
        }
    }

    fun eventsByDateMap(
        events: List<CalendarEventItem>,
        zoneId: ZoneId = ZoneId.systemDefault(),
        rangeStart: LocalDate? = null,
        rangeEndInclusive: LocalDate? = null
    ): Map<LocalDate, List<CalendarEventItem>> {
        val map = LinkedHashMap<LocalDate, MutableList<CalendarEventItem>>()
        for (event in events) {
            var cursor = event.startLocalDate(zoneId)
            if (rangeStart != null && cursor.isBefore(rangeStart)) {
                cursor = rangeStart
            }
            var end = event.endLocalDateInclusive(zoneId)
            if (rangeEndInclusive != null && end.isAfter(rangeEndInclusive)) {
                end = rangeEndInclusive
            }
            var guard = 0
            while (!cursor.isAfter(end) && guard < 62) {
                map.getOrPut(cursor) { mutableListOf() }.add(event)
                cursor = cursor.plusDays(1)
                guard += 1
            }
        }
        return map
    }

    fun filterEventsByCalendar(
        events: List<CalendarEventItem>,
        selectedCalendarId: Long?
    ): List<CalendarEventItem> {
        if (selectedCalendarId == null) return events
        return events.filter { it.calendarId == selectedCalendarId }
    }

    fun formatEventTimeRange(
        event: CalendarEventItem,
        use24Hour: Boolean,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        if (event.allDay) return "All day"
        val pattern = if (use24Hour) "HH:mm" else "h:mm a"
        val fmt = ClockFormatterCache.formatter(pattern, Locale.getDefault())
        val start = Instant.ofEpochMilli(event.startMillis).atZone(zoneId)
        val end = Instant.ofEpochMilli(event.endMillis).atZone(zoneId)
        return if (event.endMillis <= event.startMillis) {
            start.format(fmt)
        } else {
            "${start.format(fmt)} – ${end.format(fmt)}"
        }
    }

    fun formatRecurrenceSummary(rrule: String?): String? {
        if (rrule.isNullOrBlank()) return null
        val upper = rrule.uppercase(Locale.US)
        return when {
            upper.contains("FREQ=DAILY") -> "Repeats daily"
            upper.contains("FREQ=WEEKLY") -> "Repeats weekly"
            upper.contains("FREQ=MONTHLY") -> "Repeats monthly"
            upper.contains("FREQ=YEARLY") -> "Repeats yearly"
            else -> "Repeats"
        }
    }

    fun draftFromEvent(
        event: CalendarEventItem,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): EventDraft {
        val startZoned = Instant.ofEpochMilli(event.startMillis)
            .atZone(if (event.allDay) ZoneOffset.UTC else zoneId)
        val startDate = startZoned.toLocalDate()
        val endDateInclusive = event.endLocalDateInclusive(zoneId)
        val spanDays = if (event.allDay) {
            (ChronoUnit.DAYS.between(startDate, endDateInclusive).toInt() + 1).coerceIn(1, 365)
        } else {
            1
        }
        val duration = if (event.allDay) {
            60
        } else {
            (((event.endMillis - event.startMillis) / 60_000L).toInt()).coerceIn(15, 1440)
        }
        return EventDraft(
            editingEventId = event.eventId,
            calendarId = event.calendarId,
            title = event.title,
            date = startDate,
            startHour = if (event.allDay) 9 else startZoned.hour,
            startMinute = if (event.allDay) 0 else startZoned.minute,
            durationMinutes = duration,
            allDay = event.allDay,
            location = event.location,
            description = event.description,
            recurrence = EventRecurrence.fromRrule(event.rrule),
            reminder = ReminderOption.fromMinutes(event.reminderMinutes),
            originalRrule = event.rrule,
            allDaySpanDays = spanDays,
            originalDate = startDate,
            calendarDisplayName = event.calendarName
        )
    }
}
