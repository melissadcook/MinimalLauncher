package com.example.minimallauncher

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun MinimalCalendarScreen(
    use24Hour: Boolean,
    hapticFeedback: Boolean,
    reducedMotion: Boolean,
    startInNewEvent: Boolean,
    onOpenLocationInMaps: (String) -> Unit,
    onOpenSystemCalendar: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    val triggerHaptic: (Int) -> Unit = remember(view, hapticFeedback) {
        { constant ->
            if (hapticFeedback) {
                runCatching { view.performHapticFeedback(constant) }
            }
        }
    }

    var hasReadPermission by remember { mutableStateOf(CalendarRepository.hasReadPermission(context)) }
    var hasWritePermission by remember { mutableStateOf(CalendarRepository.hasWritePermission(context)) }
    var calendars by remember { mutableStateOf<List<DeviceCalendar>>(emptyList()) }
    var events by remember { mutableStateOf<List<CalendarEventItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(hasReadPermission) }
    var isMutating by remember { mutableStateOf(false) }
    var refreshNonce by remember { mutableIntStateOf(0) }
    var noticeText by remember { mutableStateOf<String?>(null) }
    var noticeNonce by remember { mutableIntStateOf(0) }
    var detailLoadJob by remember { mutableStateOf<Job?>(null) }

    var today by remember { mutableStateOf(LocalDate.now()) }
    var selectedDateEpoch by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    val selectedDate = remember(selectedDateEpoch) { LocalDate.ofEpochDay(selectedDateEpoch) }
    var visibleMonthYear by rememberSaveable { mutableIntStateOf(today.year) }
    var visibleMonthValue by rememberSaveable { mutableIntStateOf(today.monthValue) }
    val visibleMonth = remember(visibleMonthYear, visibleMonthValue) {
        YearMonth.of(visibleMonthYear, visibleMonthValue)
    }

    var filterCalendarId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedEvent by remember { mutableStateOf<CalendarEventItem?>(null) }
    var handledStartInNew by rememberSaveable { mutableStateOf(false) }
    var editorDraft by rememberSaveable(stateSaver = EventDraftSaver) {
        mutableStateOf<EventDraft?>(null)
    }
    var preferredCalendarId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(Unit) {
        preferredCalendarId = withContext(Dispatchers.IO) {
            CalendarRepository.loadPreferredCalendarId(context)
        }
    }

    LaunchedEffect(startInNewEvent, handledStartInNew) {
        if (startInNewEvent && !handledStartInNew && editorDraft == null) {
            handledStartInNew = true
            editorDraft = EventDraft(date = today)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        hasReadPermission = CalendarRepository.hasReadPermission(context)
        hasWritePermission = CalendarRepository.hasWritePermission(context)
        if (hasReadPermission) {
            refreshNonce += 1
        }
    }

    LaunchedEffect(noticeNonce) {
        if (noticeText != null) {
            delay(2200L)
            noticeText = null
        }
    }

    // Re-check permissions and current date when returning from App Settings or across midnight.
    DisposableEffect(context, lifecycleOwner) {
        var hasCompletedInitialResume = false
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val nowDate = LocalDate.now()
                if (nowDate != today) today = nowDate
                if (hasCompletedInitialResume) {
                    val nowRead = CalendarRepository.hasReadPermission(context)
                    val nowWrite = CalendarRepository.hasWritePermission(context)
                    val newlyGranted = nowRead && !hasReadPermission
                    hasReadPermission = nowRead
                    hasWritePermission = nowWrite
                    if (newlyGranted) {
                        refreshNonce += 1
                    }
                } else {
                    hasCompletedInitialResume = true
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        val dateReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val nowDate = LocalDate.now()
                if (nowDate != today) today = nowDate
            }
        }
        val dateFilter = IntentFilter().apply {
            addAction(Intent.ACTION_DATE_CHANGED)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        val dateRegistered = runCatching {
            ContextCompat.registerReceiver(
                context,
                dateReceiver,
                dateFilter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            true
        }.getOrDefault(false)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (dateRegistered) {
                runCatching { context.unregisterReceiver(dateReceiver) }
            }
        }
    }

    // Live ContentObserver so shared Google/Family calendar sync updates appear immediately.
    DisposableEffect(context, hasReadPermission) {
        if (!hasReadPermission) return@DisposableEffect onDispose {}
        val handler = Handler(Looper.getMainLooper())
        val trigger = Runnable { refreshNonce += 1 }
        val observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                handler.removeCallbacks(trigger)
                handler.postDelayed(trigger, 280L)
            }
        }
        val registered = runCatching {
            context.contentResolver.registerContentObserver(
                CalendarContract.Events.CONTENT_URI,
                true,
                observer
            )
            true
        }.getOrDefault(false)

        onDispose {
            handler.removeCallbacks(trigger)
            if (registered) {
                runCatching { context.contentResolver.unregisterContentObserver(observer) }
            }
        }
    }

    // Load calendars and visible month's events whenever month or sync state changes.
    LaunchedEffect(hasReadPermission, visibleMonth, refreshNonce) {
        if (!hasReadPermission) {
            calendars = emptyList()
            events = emptyList()
            isLoading = false
            return@LaunchedEffect
        }
        if (events.isEmpty()) isLoading = true
        val loadedCalendars = CalendarRepository.loadCalendars(context)
        val rangeStart = visibleMonth.atDay(1)
        val rangeEnd = visibleMonth.atEndOfMonth()
        val loadedEvents = CalendarRepository.loadEventsForRange(
            context = context,
            startDate = rangeStart,
            endDateInclusive = rangeEnd,
            calendars = loadedCalendars
        )
        calendars = loadedCalendars
        events = loadedEvents
        isLoading = false

        // Keep detail screen fresh for the exact occurrence if open
        val activeDetail = selectedEvent
        if (activeDetail != null) {
            val updatedMatch = loadedEvents.firstOrNull {
                it.eventId == activeDetail.eventId && it.startMillis == activeDetail.startMillis
            }
            if (updatedMatch != null) {
                selectedEvent = CalendarRepository.loadEventDetails(context, updatedMatch)
            } else if (loadedEvents.none { it.eventId == activeDetail.eventId }) {
                selectedEvent = null
            }
        }
    }

    val isScreenActive = LocalScreenActive.current
    BackHandler(enabled = isScreenActive) {
        if (isMutating) return@BackHandler
        triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
        when {
            editorDraft != null -> editorDraft = null
            selectedEvent != null -> selectedEvent = null
            else -> onClose()
        }
    }

    MinimalCalendarContent(
        today = today,
        visibleMonth = visibleMonth,
        selectedDate = selectedDate,
        calendars = calendars,
        events = events,
        filterCalendarId = filterCalendarId,
        selectedEvent = selectedEvent,
        editorDraft = editorDraft,
        preferredCalendarId = preferredCalendarId,
        hasReadPermission = hasReadPermission,
        isLoading = isLoading,
        isMutating = isMutating,
        noticeText = noticeText,
        use24Hour = use24Hour,
        reducedMotion = reducedMotion,
        onSelectDate = { date ->
            triggerHaptic(HapticFeedbackConstants.CLOCK_TICK)
            selectedDateEpoch = date.toEpochDay()
            if (date.year != visibleMonthYear || date.monthValue != visibleMonthValue) {
                visibleMonthYear = date.year
                visibleMonthValue = date.monthValue
            }
        },
        onChangeMonth = { month ->
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            visibleMonthYear = month.year
            visibleMonthValue = month.monthValue
            val clampedDay = minOf(selectedDate.dayOfMonth, month.lengthOfMonth())
            selectedDateEpoch = month.atDay(clampedDay).toEpochDay()
        },
        onJumpToToday = {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            val nowDate = LocalDate.now()
            today = nowDate
            selectedDateEpoch = nowDate.toEpochDay()
            visibleMonthYear = nowDate.year
            visibleMonthValue = nowDate.monthValue
        },
        onSelectFilterCalendar = { calId ->
            triggerHaptic(HapticFeedbackConstants.CLOCK_TICK)
            filterCalendarId = calId
        },
        onSelectEvent = { ev ->
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            selectedEvent = ev
            detailLoadJob?.cancel()
            detailLoadJob = coroutineScope.launch {
                val enriched = CalendarRepository.loadEventDetails(context, ev)
                if (selectedEvent?.eventId == ev.eventId && selectedEvent?.startMillis == ev.startMillis) {
                    selectedEvent = enriched
                }
            }
        },
        onClearSelectedEvent = {
            if (isMutating) return@MinimalCalendarContent
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            detailLoadJob?.cancel()
            selectedEvent = null
        },
        onStartNewEvent = { initialDate ->
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            val defaultCal = CalendarRepository.selectDefaultWritableCalendar(
                calendars = calendars,
                preferredCalendarId = filterCalendarId ?: preferredCalendarId
            )
            editorDraft = EventDraft(
                calendarId = defaultCal?.id,
                date = initialDate
            )
        },
        onStartEditEvent = { ev ->
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            editorDraft = CalendarRepository.draftFromEvent(ev)
        },
        onDraftChange = { updated ->
            editorDraft = updated
        },
        onDismissEditor = {
            if (isMutating) return@MinimalCalendarContent
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            editorDraft = null
        },
        onSaveEvent = { draft, targetCalendarId ->
            if (isMutating) return@MinimalCalendarContent
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            if (!hasWritePermission || targetCalendarId == null) {
                val opened = CalendarRepository.openSystemInsertEvent(context, draft)
                noticeText = resources.getString(
                    if (opened) R.string.calendar_write_fallback else R.string.calendar_event_save_failed
                )
                noticeNonce += 1
                if (opened) {
                    editorDraft = null
                }
            } else {
                isMutating = true
                coroutineScope.launch {
                    try {
                        val savedId = CalendarRepository.saveEvent(context, draft, targetCalendarId)
                        if (savedId != null) {
                            preferredCalendarId = targetCalendarId
                            selectedDateEpoch = draft.date.toEpochDay()
                            visibleMonthYear = draft.date.year
                            visibleMonthValue = draft.date.monthValue
                            editorDraft = null
                            selectedEvent = null
                            noticeText = resources.getString(R.string.calendar_event_saved)
                            noticeNonce += 1
                            refreshNonce += 1
                        } else {
                            noticeText = resources.getString(R.string.calendar_event_save_failed)
                            noticeNonce += 1
                        }
                    } finally {
                        isMutating = false
                    }
                }
            }
        },
        onDeleteEvent = { ev ->
            if (isMutating) return@MinimalCalendarContent
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            isMutating = true
            coroutineScope.launch {
                try {
                    val deleted = CalendarRepository.deleteEvent(context, ev.eventId)
                    if (deleted) {
                        selectedEvent = null
                        noticeText = resources.getString(R.string.calendar_event_deleted)
                        noticeNonce += 1
                        refreshNonce += 1
                    } else {
                        noticeText = resources.getString(R.string.calendar_event_delete_failed)
                        noticeNonce += 1
                    }
                } finally {
                    isMutating = false
                }
            }
        },
        onRequestPermission = {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            runCatching {
                permissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.READ_CALENDAR,
                        Manifest.permission.WRITE_CALENDAR
                    )
                )
            }
        },
        onOpenAppSettings = {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            CalendarRepository.openAppSettings(context)
        },
        onOpenLocationInMaps = { location ->
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            onOpenLocationInMaps(location)
        },
        onOpenSystemCalendar = {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            onOpenSystemCalendar()
        },
        onClose = {
            triggerHaptic(HapticFeedbackConstants.KEYBOARD_TAP)
            onClose()
        },
        modifier = modifier
    )
}

private enum class CalendarScreenMode {
    MONTH,
    DETAIL,
    EDITOR
}

@Composable
fun MinimalCalendarContent(
    today: LocalDate,
    visibleMonth: YearMonth,
    selectedDate: LocalDate,
    calendars: List<DeviceCalendar>,
    events: List<CalendarEventItem>,
    filterCalendarId: Long?,
    selectedEvent: CalendarEventItem?,
    editorDraft: EventDraft?,
    preferredCalendarId: Long?,
    hasReadPermission: Boolean,
    isLoading: Boolean,
    noticeText: String?,
    use24Hour: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    isMutating: Boolean = false,
    onSelectDate: (LocalDate) -> Unit = {},
    onChangeMonth: (YearMonth) -> Unit = {},
    onJumpToToday: () -> Unit = {},
    onSelectFilterCalendar: (Long?) -> Unit = {},
    onSelectEvent: (CalendarEventItem) -> Unit = {},
    onClearSelectedEvent: () -> Unit = {},
    onStartNewEvent: (LocalDate) -> Unit = {},
    onStartEditEvent: (CalendarEventItem) -> Unit = {},
    onDraftChange: (EventDraft) -> Unit = {},
    onDismissEditor: () -> Unit = {},
    onSaveEvent: (EventDraft, Long?) -> Unit = { _, _ -> },
    onDeleteEvent: (CalendarEventItem) -> Unit = {},
    onRequestPermission: () -> Unit = {},
    onOpenAppSettings: () -> Unit = {},
    onOpenLocationInMaps: (String) -> Unit = {},
    onOpenSystemCalendar: () -> Unit = {},
    onClose: () -> Unit = {}
) {
    val bgColor = MaterialTheme.colorScheme.background
    val fgColor = MaterialTheme.colorScheme.onBackground
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineColor = MaterialTheme.colorScheme.outline

    val filteredEvents = remember(events, filterCalendarId) {
        CalendarRepository.filterEventsByCalendar(events, filterCalendarId)
    }
    val writableCalendars = remember(calendars) {
        calendars.filter { it.isWritable }
    }

    var lastDetailEvent by remember { mutableStateOf<CalendarEventItem?>(null) }
    if (selectedEvent != null) lastDetailEvent = selectedEvent
    var lastEditorDraft by remember { mutableStateOf<EventDraft?>(null) }
    if (editorDraft != null) lastEditorDraft = editorDraft

    val screenMode = when {
        editorDraft != null -> CalendarScreenMode.EDITOR
        selectedEvent != null -> CalendarScreenMode.DETAIL
        else -> CalendarScreenMode.MONTH
    }

    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        Column(
            modifier = modifier
                .fillMaxSize()
                .background(bgColor)
                // Block stray touches/swipes on margins from leaking to Home underneath.
                .pointerInput(Unit) {}
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            AnimatedContent(
                targetState = screenMode,
                transitionSpec = {
                    when {
                        targetState == CalendarScreenMode.EDITOR ||
                            initialState == CalendarScreenMode.EDITOR -> {
                            MotionTokens.sheetRise(
                                entering = targetState == CalendarScreenMode.EDITOR,
                                reducedMotion = reducedMotion
                            )
                        }

                        targetState == CalendarScreenMode.DETAIL -> {
                            MotionTokens.horizontalDrill(
                                forward = true,
                                reducedMotion = reducedMotion
                            )
                        }

                        else -> {
                            MotionTokens.horizontalDrill(
                                forward = false,
                                reducedMotion = reducedMotion
                            )
                        }
                    }
                },
                label = "CalendarScreenTransition",
                modifier = Modifier.fillMaxSize()
            ) { mode ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .blockInputWhenInactive(mode == screenMode)
                ) {
                    when (mode) {
                        CalendarScreenMode.EDITOR -> {
                            val draft = editorDraft ?: lastEditorDraft
                            if (draft != null) {
                                CalendarEventEditorView(
                                    draft = draft,
                                    today = today,
                                    writableCalendars = writableCalendars,
                                    preferredCalendarId = preferredCalendarId,
                                    use24Hour = use24Hour,
                                    isSaving = isMutating,
                                    onDraftChange = onDraftChange,
                                    onCancel = onDismissEditor,
                                    onSave = onSaveEvent,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        CalendarScreenMode.DETAIL -> {
                            val ev = selectedEvent ?: lastDetailEvent
                            if (ev != null) {
                                CalendarEventDetailView(
                                    event = ev,
                                    use24Hour = use24Hour,
                                    isDeleting = isMutating,
                                    onBack = onClearSelectedEvent,
                                    onEdit = { onStartEditEvent(ev) },
                                    onDelete = { onDeleteEvent(ev) },
                                    onOpenLocationInMaps = onOpenLocationInMaps,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        CalendarScreenMode.MONTH -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                val showTodayButton =
                                    selectedDate != today || visibleMonth != YearMonth.from(today)

                                CalendarTopBar(
                                    title = stringResource(id = R.string.app_calendar),
                                    showTodayButton = hasReadPermission && showTodayButton,
                                    showNewButton = hasReadPermission,
                                    onBack = onClose,
                                    onJumpToToday = onJumpToToday,
                                    onNewEvent = { onStartNewEvent(selectedDate) }
                                )

                                HorizontalDivider(thickness = 1.dp, color = outlineColor)

                                if (hasReadPermission && calendars.size > 1) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(horizontal = 20.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        CalendarFilterChip(
                                            label = stringResource(id = R.string.calendar_filter_all),
                                            selected = filterCalendarId == null,
                                            onClick = { onSelectFilterCalendar(null) }
                                        )
                                        calendars.forEach { cal ->
                                            CalendarFilterChip(
                                                label = cal.displayName,
                                                selected = filterCalendarId == cal.id,
                                                onClick = { onSelectFilterCalendar(cal.id) }
                                            )
                                        }
                                    }
                                    HorizontalDivider(thickness = 1.dp, color = outlineColor)
                                }

                                if (!noticeText.isNullOrBlank()) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(fgColor)
                                            .padding(horizontal = 20.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = noticeText,
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                            color = bgColor
                                        )
                                    }
                                }

                                if (!hasReadPermission) {
                                    CalendarPermissionView(
                                        onGrant = onRequestPermission,
                                        onOpenSettings = onOpenAppSettings,
                                        onOpenSystemCalendar = onOpenSystemCalendar,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                    )
                                } else {
                                    CalendarMainBody(
                                        today = today,
                                        visibleMonth = visibleMonth,
                                        selectedDate = selectedDate,
                                        hasCalendars = calendars.isNotEmpty(),
                                        filteredEvents = filteredEvents,
                                        isLoading = isLoading,
                                        use24Hour = use24Hour,
                                        reducedMotion = reducedMotion,
                                        onSelectDate = onSelectDate,
                                        onChangeMonth = onChangeMonth,
                                        onSelectEvent = onSelectEvent,
                                        onStartNewEvent = onStartNewEvent,
                                        onOpenSystemCalendar = onOpenSystemCalendar,
                                        fgColor = fgColor,
                                        bgColor = bgColor,
                                        mutedColor = mutedColor,
                                        outlineColor = outlineColor,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarTopBar(
    title: String,
    showTodayButton: Boolean,
    showNewButton: Boolean,
    onBack: () -> Unit,
    onJumpToToday: () -> Unit,
    onNewEvent: () -> Unit
) {
    val fgColor = MaterialTheme.colorScheme.onBackground
    val bgColor = MaterialTheme.colorScheme.background
    val backDesc = stringResource(id = R.string.calc_back)
    val reducedMotion = LocalReducedMotion.current
    val backInteraction = remember { MutableInteractionSource() }
    val todayInteraction = remember { MutableInteractionSource() }
    val newInteraction = remember { MutableInteractionSource() }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .tactilePressScale(backInteraction, reducedMotion)
                .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                .clickable(
                    interactionSource = backInteraction,
                    indication = LocalIndication.current,
                    role = Role.Button,
                    onClick = onBack
                )
                .semantics { contentDescription = backDesc },
            contentAlignment = Alignment.Center
        ) {
            CalendarBackArrowIcon(color = fgColor, modifier = Modifier.size(20.dp))
        }

        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (showTodayButton) {
            Box(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .tactilePressScale(todayInteraction, reducedMotion)
                    .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                    .clickable(
                        interactionSource = todayInteraction,
                        indication = LocalIndication.current,
                        role = Role.Button,
                        onClick = onJumpToToday
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(id = R.string.calendar_today),
                    style = MaterialTheme.typography.bodySmall,
                    color = fgColor,
                    maxLines = 1
                )
            }
        }

        if (showNewButton) {
            Box(
                modifier = Modifier
                    .heightIn(min = 40.dp)
                    .tactilePressScale(newInteraction, reducedMotion)
                    .background(fgColor)
                    .clickable(
                        interactionSource = newInteraction,
                        indication = LocalIndication.current,
                        role = Role.Button,
                        onClick = onNewEvent
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(id = R.string.contacts_new),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    color = bgColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun CalendarMainBody(
    today: LocalDate,
    visibleMonth: YearMonth,
    selectedDate: LocalDate,
    hasCalendars: Boolean,
    filteredEvents: List<CalendarEventItem>,
    isLoading: Boolean,
    use24Hour: Boolean,
    reducedMotion: Boolean,
    onSelectDate: (LocalDate) -> Unit,
    onChangeMonth: (YearMonth) -> Unit,
    onSelectEvent: (CalendarEventItem) -> Unit,
    onStartNewEvent: (LocalDate) -> Unit,
    onOpenSystemCalendar: () -> Unit,
    fgColor: Color,
    bgColor: Color,
    mutedColor: Color,
    outlineColor: Color,
    modifier: Modifier = Modifier
) {
    val activeEventsByDate = remember(filteredEvents, visibleMonth) {
        CalendarRepository.eventsByDateMap(
            events = filteredEvents,
            rangeStart = visibleMonth.atDay(1),
            rangeEndInclusive = visibleMonth.atEndOfMonth()
        )
    }
    val dayEvents = remember(activeEventsByDate, selectedDate) {
        activeEventsByDate[selectedDate].orEmpty()
    }
    val upcomingEvents = remember(filteredEvents, selectedDate) {
        filteredEvents.filter { it.startLocalDate().isAfter(selectedDate) }.take(8)
    }
    val selectedDayHeading = remember(selectedDate) {
        selectedDate.format(ClockFormatterCache.formatter("EEEE, MMM d", Locale.getDefault()))
            .uppercase(Locale.getDefault())
    }
    val prevInteraction = remember { MutableInteractionSource() }
    val nextInteraction = remember { MutableInteractionSource() }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Month Navigation + 7-Column Grid
        item(key = "month_grid") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val prevDesc = stringResource(id = R.string.calendar_prev_month)
                    val nextDesc = stringResource(id = R.string.calendar_next_month)
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .tactilePressScale(prevInteraction, reducedMotion)
                            .border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                            .clickable(
                                interactionSource = prevInteraction,
                                indication = LocalIndication.current,
                                role = Role.Button
                            ) {
                                onChangeMonth(visibleMonth.minusMonths(1))
                            }
                            .semantics { contentDescription = prevDesc },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "‹",
                            style = MaterialTheme.typography.titleMedium,
                            color = fgColor
                        )
                    }

                    AnimatedContent(
                        targetState = visibleMonth,
                        transitionSpec = {
                            MotionTokens.directionalMonthSlide(
                                forward = targetState > initialState,
                                reducedMotion = reducedMotion
                            )
                        },
                        label = "CalendarMonthLabelSlide",
                        modifier = Modifier.weight(1f)
                    ) { month ->
                        val monthLabel = remember(month) {
                            month.format(ClockFormatterCache.formatter("MMMM yyyy", Locale.getDefault()))
                        }
                        Text(
                            text = monthLabel,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = fgColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .tactilePressScale(nextInteraction, reducedMotion)
                            .border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                            .clickable(
                                interactionSource = nextInteraction,
                                indication = LocalIndication.current,
                                role = Role.Button
                            ) {
                                onChangeMonth(visibleMonth.plusMonths(1))
                            }
                            .semantics { contentDescription = nextDesc },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "›",
                            style = MaterialTheme.typography.titleMedium,
                            color = fgColor
                        )
                    }
                }

                // Weekday headers
                val weekdays = listOf("S", "M", "T", "W", "T", "F", "S")
                Row(modifier = Modifier.fillMaxWidth()) {
                    weekdays.forEach { day ->
                        Text(
                            text = day,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = mutedColor,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Directional month-slide grid
                AnimatedContent(
                    targetState = visibleMonth,
                    transitionSpec = {
                        MotionTokens.directionalMonthSlide(
                            forward = targetState > initialState,
                            reducedMotion = reducedMotion
                        )
                    },
                    label = "CalendarMonthGridSlide"
                ) { month ->
                    val cells = remember(month) { CalendarRepository.buildMonthGridCells(month) }
                    val monthEventsByDate = remember(filteredEvents, month, visibleMonth, activeEventsByDate) {
                        if (month == visibleMonth) {
                            activeEventsByDate
                        } else {
                            CalendarRepository.eventsByDateMap(
                                events = filteredEvents,
                                rangeStart = month.atDay(1),
                                rangeEndInclusive = month.atEndOfMonth()
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.blockInputWhenInactive(month == visibleMonth),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        cells.chunked(7).forEach { week ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                week.forEach { date ->
                                    if (date == null) {
                                        Spacer(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(44.dp)
                                        )
                                    } else {
                                        val isSelected = date == selectedDate
                                        val isToday = date == today
                                        val eventCount = monthEventsByDate[date]?.size ?: 0
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 44.dp)
                                                .background(if (isSelected) fgColor else Color.Transparent)
                                                .then(
                                                    if (isToday && !isSelected) {
                                                        Modifier.border(1.5.dp, fgColor, RoundedCornerShape(0.dp))
                                                    } else {
                                                        Modifier
                                                    }
                                                )
                                                .clickable(role = Role.Button) { onSelectDate(date) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally,
                                                verticalArrangement = Arrangement.Center
                                            ) {
                                                Text(
                                                    text = date.dayOfMonth.toString(),
                                                    style = MaterialTheme.typography.bodySmall.copy(
                                                        fontWeight = if (isSelected || isToday) {
                                                            FontWeight.Bold
                                                        } else {
                                                            FontWeight.Normal
                                                        },
                                                        fontFeatureSettings = "tnum"
                                                    ),
                                                    color = if (isSelected) bgColor else fgColor,
                                                    maxLines = 1
                                                )
                                                if (eventCount > 0) {
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                                        val dots = minOf(eventCount, 3)
                                                        repeat(dots) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .size(3.5.dp)
                                                                    .background(
                                                                        if (isSelected) bgColor else fgColor
                                                                    )
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Selected Day Agenda Header
        item(key = "selected_day_header") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = selectedDayHeading,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        ),
                        color = fgColor
                    )
                    Text(
                        text = if (dayEvents.size == 1) {
                            stringResource(id = R.string.calendar_event_count_one)
                        } else {
                            stringResource(id = R.string.calendar_event_count_many, dayEvents.size)
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = mutedColor
                    )
                }
                HorizontalDivider(thickness = 1.dp, color = outlineColor)
            }
        }

        if (isLoading) {
            item(key = "loading") {
                Text(
                    text = stringResource(id = R.string.calendar_loading),
                    style = MaterialTheme.typography.bodyMedium,
                    color = mutedColor,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            }
        } else if (dayEvents.isEmpty()) {
            item(key = "empty_day") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                        .padding(horizontal = 14.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(id = R.string.calendar_no_events_day),
                        style = MaterialTheme.typography.bodySmall,
                        color = mutedColor,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                            .clickable(role = Role.Button) { onStartNewEvent(selectedDate) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(id = R.string.calendar_add_event),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = fgColor
                        )
                    }
                }
            }
        } else {
            items(
                items = dayEvents,
                key = { "day_${it.instanceId}_${it.startMillis}" }
            ) { event ->
                CalendarEventRow(
                    event = event,
                    showDatePrefix = false,
                    use24Hour = use24Hour,
                    fgColor = fgColor,
                    bgColor = bgColor,
                    mutedColor = mutedColor,
                    outlineColor = outlineColor,
                    onClick = { onSelectEvent(event) }
                )
            }
        }

        // Upcoming events later in this month
        if (upcomingEvents.isNotEmpty()) {
            item(key = "upcoming_header") {
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(id = R.string.calendar_upcoming).uppercase(Locale.getDefault()),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        ),
                        color = fgColor
                    )
                    HorizontalDivider(thickness = 1.dp, color = outlineColor)
                }
            }
            items(
                items = upcomingEvents,
                key = { "up_${it.instanceId}_${it.startMillis}" }
            ) { event ->
                CalendarEventRow(
                    event = event,
                    showDatePrefix = true,
                    use24Hour = use24Hour,
                    fgColor = fgColor,
                    bgColor = bgColor,
                    mutedColor = mutedColor,
                    outlineColor = outlineColor,
                    onClick = { onSelectEvent(event) }
                )
            }
        }

        // Subtle footer with sync info & system calendar fallback
        item(key = "footer") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!hasCalendars && !isLoading) {
                    Text(
                        text = stringResource(id = R.string.calendar_no_synced_accounts),
                        style = MaterialTheme.typography.bodySmall,
                        color = mutedColor
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 42.dp)
                        .border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                        .clickable(role = Role.Button, onClick = onOpenSystemCalendar)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(id = R.string.calendar_open_system),
                        style = MaterialTheme.typography.bodySmall,
                        color = mutedColor
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarEventRow(
    event: CalendarEventItem,
    showDatePrefix: Boolean,
    use24Hour: Boolean,
    fgColor: Color,
    bgColor: Color,
    mutedColor: Color,
    outlineColor: Color,
    onClick: () -> Unit
) {
    val timeText = remember(event, use24Hour, showDatePrefix) {
        val range = CalendarRepository.formatEventTimeRange(event, use24Hour)
        if (showDatePrefix) {
            val d = event.startLocalDate().format(
                ClockFormatterCache.formatter("EEE, MMM d", Locale.getDefault())
            )
            "$d · $range"
        } else {
            range
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 58.dp)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Left vertical accent bar (thick for Family calendar, thin for others)
            Box(
                modifier = Modifier
                    .width(if (event.isFamilyCalendar) 4.dp else 2.dp)
                    .height(38.dp)
                    .background(if (event.isFamilyCalendar) fgColor else outlineColor)
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = event.title,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    color = fgColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = mutedColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (event.location.isNotBlank()) {
                    Text(
                        text = event.location,
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Calendar badge
            Box(
                modifier = Modifier
                    .then(
                        if (event.isFamilyCalendar) {
                            Modifier.background(fgColor)
                        } else {
                            Modifier.border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                        }
                    )
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (event.isFamilyCalendar) {
                        "FAMILY"
                    } else {
                        event.calendarName.take(10).uppercase(Locale.US)
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (event.isFamilyCalendar) bgColor else mutedColor,
                    maxLines = 1
                )
            }
        }
        HorizontalDivider(thickness = 1.dp, color = outlineColor)
    }
}

@Composable
private fun CalendarEventDetailView(
    event: CalendarEventItem,
    use24Hour: Boolean,
    isDeleting: Boolean,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenLocationInMaps: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val fgColor = MaterialTheme.colorScheme.onBackground
    val bgColor = MaterialTheme.colorScheme.background
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineColor = MaterialTheme.colorScheme.outline

    var confirmDelete by remember(event.eventId, event.startMillis) { mutableStateOf(false) }

    val dateLabel = remember(event) {
        event.startLocalDate().format(
            ClockFormatterCache.formatter("EEEE, MMMM d, yyyy", Locale.getDefault())
        )
    }
    val timeLabel = remember(event, use24Hour) {
        CalendarRepository.formatEventTimeRange(event, use24Hour)
    }
    val repeatLabel = remember(event.rrule) {
        CalendarRepository.formatRecurrenceSummary(event.rrule)
    }
    val reminderLabel = remember(event.reminderMinutes) {
        event.reminderMinutes?.let { ReminderOption.fromMinutes(it).label }
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Detail Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            val backDesc = stringResource(id = R.string.contacts_back)
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                    .clickable(role = Role.Button, onClick = onBack)
                    .semantics { contentDescription = backDesc },
                contentAlignment = Alignment.Center
            ) {
                CalendarBackArrowIcon(color = fgColor, modifier = Modifier.size(20.dp))
            }

            Text(
                text = stringResource(id = R.string.calendar_event_detail_title),
                style = MaterialTheme.typography.titleLarge,
                color = fgColor,
                modifier = Modifier.weight(1f)
            )

            if (event.isCalendarWritable) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 40.dp)
                        .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                        .clickable(role = Role.Button, onClick = onEdit)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = stringResource(id = R.string.action_edit),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                        color = fgColor
                    )
                }
            }
        }

        HorizontalDivider(thickness = 1.dp, color = outlineColor)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            // Calendar Badge + Title
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .then(
                                if (event.isFamilyCalendar) {
                                    Modifier.background(fgColor)
                                } else {
                                    Modifier.border(1.dp, fgColor, RoundedCornerShape(0.dp))
                                }
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = event.calendarName.uppercase(Locale.getDefault()),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = if (event.isFamilyCalendar) bgColor else fgColor
                        )
                    }
                    if (!event.isCalendarWritable) {
                        Text(
                            text = stringResource(id = R.string.calendar_read_only),
                            style = MaterialTheme.typography.labelSmall,
                            color = mutedColor
                        )
                    }
                }

                Text(
                    text = event.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = fgColor
                )

                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(2.dp)
                        .background(fgColor)
                )
            }

            // Date & Time Box
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(id = R.string.calendar_field_when).uppercase(Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                    color = mutedColor
                )
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    color = fgColor
                )
                Text(
                    text = timeLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    color = fgColor
                )
                if (repeatLabel != null) {
                    Text(
                        text = repeatLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = mutedColor
                    )
                }
                if (reminderLabel != null) {
                    Text(
                        text = stringResource(id = R.string.calendar_reminder_value, reminderLabel),
                        style = MaterialTheme.typography.bodySmall,
                        color = mutedColor
                    )
                }
            }

            // Location (tappable to open in Maps)
            if (event.location.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                        .clickable(role = Role.Button) { onOpenLocationInMaps(event.location) }
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(id = R.string.calendar_field_location).uppercase(Locale.getDefault()),
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                            color = mutedColor
                        )
                        Text(
                            text = stringResource(id = R.string.calendar_open_in_maps),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = fgColor
                        )
                    }
                    Text(
                        text = event.location,
                        style = MaterialTheme.typography.bodyMedium,
                        color = fgColor
                    )
                }
            }

            // Notes / Description
            if (event.description.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(id = R.string.contacts_section_notes).uppercase(Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                        color = mutedColor
                    )
                    Text(
                        text = event.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = fgColor
                    )
                }
            }

            // Attendees (shared Google events)
            if (event.attendees.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(id = R.string.calendar_attendees, event.attendees.size)
                            .uppercase(Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                        color = mutedColor
                    )
                    event.attendees.forEach { attendee ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = attendee.displayName,
                                style = MaterialTheme.typography.bodySmall,
                                color = fgColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = attendee.statusLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = mutedColor
                            )
                        }
                    }
                }
            }

            // Two-tap safe Delete button (clearly indicates recurring series)
            if (event.isCalendarWritable) {
                Spacer(modifier = Modifier.height(6.dp))
                val deleteLabel = when {
                    confirmDelete && event.isRecurring -> stringResource(id = R.string.calendar_confirm_delete_series)
                    confirmDelete -> stringResource(id = R.string.contacts_confirm_delete)
                    event.isRecurring -> stringResource(id = R.string.calendar_delete_series)
                    else -> stringResource(id = R.string.calendar_delete_event)
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                        .background(if (confirmDelete) fgColor else Color.Transparent)
                        .clickable(enabled = !isDeleting, role = Role.Button) {
                            if (confirmDelete) {
                                onDelete()
                            } else {
                                confirmDelete = true
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = deleteLabel,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (confirmDelete) bgColor else fgColor
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarEventEditorView(
    draft: EventDraft,
    today: LocalDate,
    writableCalendars: List<DeviceCalendar>,
    preferredCalendarId: Long?,
    use24Hour: Boolean,
    isSaving: Boolean,
    onDraftChange: (EventDraft) -> Unit,
    onCancel: () -> Unit,
    onSave: (EventDraft, Long?) -> Unit,
    modifier: Modifier = Modifier
) {
    val fgColor = MaterialTheme.colorScheme.onBackground
    val bgColor = MaterialTheme.colorScheme.background
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineColor = MaterialTheme.colorScheme.outline

    var validationError by remember(draft.editingEventId) { mutableStateOf(false) }
    var userPickedCalendar by remember(draft.editingEventId) { mutableStateOf(false) }

    val defaultCalendarId = remember(writableCalendars, preferredCalendarId) {
        CalendarRepository.selectDefaultWritableCalendar(
            writableCalendars,
            preferredCalendarId
        )?.id
    }
    val effectiveCalendarId = draft.calendarId ?: defaultCalendarId

    LaunchedEffect(defaultCalendarId) {
        if (!userPickedCalendar && draft.calendarId == null && defaultCalendarId != null) {
            onDraftChange(draft.copy(calendarId = defaultCalendarId))
        }
    }

    val isEditing = draft.editingEventId != null
    val titleRes = if (isEditing) R.string.calendar_edit_title else R.string.calendar_new_title
    val cancelDesc = stringResource(id = R.string.action_cancel)
    val dateFormatted = remember(draft.date) {
        draft.date.format(ClockFormatterCache.formatter("EEE, MMM d, yyyy", Locale.getDefault()))
    }

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                    .clickable(enabled = !isSaving, role = Role.Button, onClick = onCancel)
                    .semantics { contentDescription = cancelDesc },
                contentAlignment = Alignment.Center
            ) {
                CalendarBackArrowIcon(color = fgColor, modifier = Modifier.size(20.dp))
            }

            Text(
                text = stringResource(id = titleRes),
                style = MaterialTheme.typography.titleLarge,
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        HorizontalDivider(thickness = 1.dp, color = outlineColor)

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Save To Calendar (locked when editing an existing event so Google Sync stays intact)
            if (isEditing && !draft.calendarDisplayName.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = draft.calendarDisplayName,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = fgColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = stringResource(id = R.string.calendar_google_sync_tag),
                        style = MaterialTheme.typography.labelSmall,
                        color = mutedColor
                    )
                }
            } else if (!isEditing && writableCalendars.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(id = R.string.calendar_save_to_label).uppercase(Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                        color = mutedColor
                    )
                    writableCalendars.forEach { cal ->
                        val isSelected = effectiveCalendarId == cal.id
                        val syncHint = if (cal.isGoogleAccount) {
                            stringResource(id = R.string.calendar_google_sync_tag)
                        } else {
                            stringResource(id = R.string.calendar_local_tag)
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .border(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) fgColor else outlineColor,
                                    shape = RoundedCornerShape(0.dp)
                                )
                                .background(if (isSelected) fgColor else Color.Transparent)
                                .clickable(enabled = !isSaving, role = Role.Button) {
                                    userPickedCalendar = true
                                    onDraftChange(draft.copy(calendarId = cal.id))
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isSelected) "✓ ${cal.displayName}" else cal.displayName,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                ),
                                color = if (isSelected) bgColor else fgColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = syncHint,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isSelected) bgColor.copy(alpha = 0.8f) else mutedColor
                            )
                        }
                    }
                }
            }

            // Title input
            CalendarLabeledInput(
                label = stringResource(id = R.string.calendar_field_title),
                value = draft.title,
                placeholder = stringResource(id = R.string.calendar_field_title_hint),
                onValueChange = {
                    onDraftChange(draft.copy(title = it))
                    if (validationError && it.isNotBlank()) validationError = false
                },
                singleLine = true,
                imeAction = ImeAction.Next
            )
            if (validationError) {
                Text(
                    text = stringResource(id = R.string.calendar_title_required),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    color = fgColor
                )
            }

            // Date Stepper + Quick Day Chips
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(id = R.string.calendar_field_date).uppercase(Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                    color = mutedColor
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CalendarStepperButton(
                        label = "−",
                        onClick = { onDraftChange(draft.copy(date = draft.date.minusDays(1))) }
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = dateFormatted,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum"
                            ),
                            color = fgColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    CalendarStepperButton(
                        label = "+",
                        onClick = { onDraftChange(draft.copy(date = draft.date.plusDays(1))) }
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CalendarFilterChip(
                        label = stringResource(id = R.string.calendar_today),
                        selected = draft.date == today,
                        onClick = { onDraftChange(draft.copy(date = today)) }
                    )
                    CalendarFilterChip(
                        label = stringResource(id = R.string.calendar_tomorrow),
                        selected = draft.date == today.plusDays(1),
                        onClick = { onDraftChange(draft.copy(date = today.plusDays(1))) }
                    )
                }
            }

            // All-Day Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                    .clickable(role = Role.Button) { onDraftChange(draft.copy(allDay = !draft.allDay)) }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(id = R.string.calendar_all_day),
                    style = MaterialTheme.typography.bodyMedium,
                    color = fgColor
                )
                Box(
                    modifier = Modifier
                        .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                        .background(if (draft.allDay) fgColor else Color.Transparent)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(id = if (draft.allDay) R.string.option_on else R.string.option_off),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (draft.allDay) bgColor else fgColor
                    )
                }
            }

            // Start Time & Duration (when not All Day)
            if (!draft.allDay) {
                val timeDisplay = remember(draft.startHour, draft.startMinute, use24Hour) {
                    val lt = LocalTime.of(draft.startHour, draft.startMinute)
                    lt.format(
                        ClockFormatterCache.formatter(
                            if (use24Hour) "HH:mm" else "h:mm a",
                            Locale.getDefault()
                        )
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(id = R.string.calendar_field_time).uppercase(Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                        color = mutedColor
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CalendarStepperButton(
                            label = "−30m",
                            onClick = {
                                val total = ((draft.startHour * 60 + draft.startMinute) - 30 + 1440) % 1440
                                onDraftChange(draft.copy(startHour = total / 60, startMinute = total % 60))
                            }
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 44.dp)
                                .border(1.dp, outlineColor, RoundedCornerShape(0.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = timeDisplay,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontFeatureSettings = "tnum"
                                ),
                                color = fgColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        CalendarStepperButton(
                            label = "+30m",
                            onClick = {
                                val total = ((draft.startHour * 60 + draft.startMinute) + 30) % 1440
                                onDraftChange(draft.copy(startHour = total / 60, startMinute = total % 60))
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(30 to "30m", 60 to "1h", 120 to "2h", 180 to "3h").forEach { (mins, lbl) ->
                            CalendarFilterChip(
                                label = lbl,
                                selected = draft.durationMinutes == mins,
                                onClick = { onDraftChange(draft.copy(durationMinutes = mins)) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Repeat selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(id = R.string.calendar_field_repeat).uppercase(Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                    color = mutedColor
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    EventRecurrence.entries.forEach { option ->
                        CalendarFilterChip(
                            label = option.label,
                            selected = draft.recurrence == option,
                            onClick = { onDraftChange(draft.copy(recurrence = option)) }
                        )
                    }
                }
            }

            // Reminder selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(id = R.string.calendar_field_reminder).uppercase(Locale.getDefault()),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
                    color = mutedColor
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReminderOption.entries.forEach { option ->
                        CalendarFilterChip(
                            label = option.label,
                            selected = draft.reminder == option,
                            onClick = { onDraftChange(draft.copy(reminder = option)) }
                        )
                    }
                }
            }

            // Location
            CalendarLabeledInput(
                label = stringResource(id = R.string.calendar_field_location),
                value = draft.location,
                placeholder = stringResource(id = R.string.calendar_field_location_hint),
                onValueChange = { onDraftChange(draft.copy(location = it)) },
                singleLine = true,
                imeAction = ImeAction.Next
            )

            // Notes
            CalendarLabeledInput(
                label = stringResource(id = R.string.contacts_field_notes),
                value = draft.description,
                placeholder = stringResource(id = R.string.calendar_field_notes_hint),
                onValueChange = { onDraftChange(draft.copy(description = it)) },
                singleLine = false,
                imeAction = ImeAction.Default
            )

            Spacer(modifier = Modifier.height(4.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 52.dp)
                    .background(if (isSaving) fgColor.copy(alpha = 0.5f) else fgColor)
                    .clickable(enabled = !isSaving, role = Role.Button) {
                        if (draft.title.trim().isEmpty()) {
                            validationError = true
                        } else {
                            onSave(
                                draft.copy(
                                    calendarId = effectiveCalendarId,
                                    title = draft.title.trim(),
                                    location = draft.location.trim(),
                                    description = draft.description.trim()
                                ),
                                effectiveCalendarId
                            )
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(id = R.string.calendar_save_event),
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Bold),
                    color = bgColor
                )
            }
        }
    }
}

@Composable
private fun CalendarLabeledInput(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit,
    singleLine: Boolean,
    imeAction: ImeAction
) {
    val fgColor = MaterialTheme.colorScheme.onBackground
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineColor = MaterialTheme.colorScheme.outline

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label.uppercase(Locale.getDefault()),
            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.8.sp),
            color = mutedColor
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            minLines = if (singleLine) 1 else 3,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = fgColor),
            cursorBrush = SolidColor(fgColor),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                imeAction = imeAction
            ),
            decorationBox = { innerTextField ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = if (singleLine) 46.dp else 88.dp)
                        .border(1.dp, outlineColor, RoundedCornerShape(0.dp))
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = MaterialTheme.typography.bodyMedium,
                            color = mutedColor
                        )
                    }
                    innerTextField()
                }
            }
        )
    }
}

@Composable
private fun CalendarStepperButton(
    label: String,
    onClick: () -> Unit
) {
    val fgColor = MaterialTheme.colorScheme.onBackground
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .border(1.dp, fgColor, RoundedCornerShape(0.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum"
            ),
            color = fgColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun CalendarFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fgColor = MaterialTheme.colorScheme.onBackground
    val bgColor = MaterialTheme.colorScheme.background
    val outlineColor = MaterialTheme.colorScheme.outline

    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .border(1.dp, if (selected) fgColor else outlineColor, RoundedCornerShape(0.dp))
            .background(if (selected) fgColor else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
            ),
            color = if (selected) bgColor else fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun CalendarPermissionView(
    onGrant: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSystemCalendar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fgColor = MaterialTheme.colorScheme.onBackground
    val bgColor = MaterialTheme.colorScheme.background
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(id = R.string.calendar_permission_title),
                style = MaterialTheme.typography.titleMedium,
                color = fgColor
            )
            Text(
                text = stringResource(id = R.string.calendar_permission_body),
                style = MaterialTheme.typography.bodySmall,
                color = mutedColor
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 46.dp)
                    .background(fgColor)
                    .clickable(role = Role.Button, onClick = onGrant)
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(id = R.string.contacts_permission_grant),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = bgColor
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .border(1.dp, fgColor, RoundedCornerShape(0.dp))
                    .clickable(role = Role.Button, onClick = onOpenSettings)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(id = R.string.contacts_permission_settings),
                    style = MaterialTheme.typography.bodySmall,
                    color = fgColor
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(0.dp))
                    .clickable(role = Role.Button, onClick = onOpenSystemCalendar)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(id = R.string.calendar_open_system),
                    style = MaterialTheme.typography.bodySmall,
                    color = mutedColor
                )
            }
        }
    }
}

@Composable
private fun CalendarBackArrowIcon(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.drawWithCache {
            val strokeWidth = 1.75.dp.toPx()
            val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Square, join = StrokeJoin.Miter)
            val midY = size.height * 0.5f
            val leftX = size.width * 0.2f
            val rightX = size.width * 0.82f
            val head = Path().apply {
                moveTo(size.width * 0.45f, size.height * 0.24f)
                lineTo(leftX, midY)
                lineTo(size.width * 0.45f, size.height * 0.76f)
            }
            onDrawBehind {
                drawLine(color, Offset(leftX, midY), Offset(rightX, midY), strokeWidth = strokeWidth, cap = StrokeCap.Square)
                drawPath(head, color, style = stroke)
            }
        }
    )
}
