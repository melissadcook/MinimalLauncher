package com.example.minimallauncher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.example.minimallauncher.ui.theme.MinimalLauncherTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MinimalLauncherUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun displaysAllAppsAndInvokesClickCallbacks() {
        val clickedApps = mutableListOf<LauncherApp>()

        composeRule.setContent {
            MinimalLauncherTheme(darkTheme = true) {
                MinimalLauncherContent(
                    timeText = "10:00",
                    dateText = "Sat, Dec 19",
                    apps = LauncherApp.entries,
                    isDefaultHome = true,
                    weatherState = WeatherUiState.Ready(
                        WeatherSnapshot(
                            temperatureC = -4,
                            condition = "Mainly Clear",
                            locationName = "Regina",
                            conditionType = WeatherConditionType.CLEAR,
                            fetchedAtMillis = 1L
                        )
                    ),
                    onAppClick = { clickedApps.add(it) }
                )
            }
        }

        composeRule.onNodeWithText("10:00").assertIsDisplayed()
        composeRule.onNodeWithText("Sat, Dec 19").assertIsDisplayed()
        composeRule.onNodeWithText("-4°").assertIsDisplayed()
        composeRule.onNodeWithText("Mainly Clear").assertIsDisplayed()
        composeRule.onNodeWithText("Regina").assertIsDisplayed()

        composeRule.onNodeWithText("Text Messages").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Maps").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Phone").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Contacts").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Calculator").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Camera").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Photos").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Calendar").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Weather").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Set as default home").assertDoesNotExist()

        assertEquals(
            listOf(
                LauncherApp.TEXT_MESSAGES,
                LauncherApp.MAPS,
                LauncherApp.PHONE,
                LauncherApp.CONTACTS,
                LauncherApp.CALCULATOR,
                LauncherApp.CAMERA,
                LauncherApp.PHOTOS,
                LauncherApp.CALENDAR,
                LauncherApp.WEATHER
            ),
            clickedApps
        )
    }

    @Test
    fun showsDefaultHomeActionWhenNotDefaultLauncher() {
        var requestedDefaultHome = false

        composeRule.setContent {
            MinimalLauncherTheme(darkTheme = true) {
                MinimalLauncherContent(
                    timeText = "10:00",
                    dateText = "Sat, Dec 19",
                    apps = LauncherApp.entries,
                    isDefaultHome = false,
                    onRequestDefaultHome = { requestedDefaultHome = true },
                    onAppClick = {}
                )
            }
        }

        composeRule.onNodeWithText("Set as default home").assertIsDisplayed().performClick()
        assertTrue(requestedDefaultHome)
    }

    @Test
    fun rendersGridLayoutWithTopUtilitiesRenamedAppsAndExtremeSettings() {
        var flashlightToggled = false
        var customizeOpened = false
        val clickedApps = mutableListOf<LauncherApp>()
        val settings = LauncherSettings(
            theme = ThemePreference.DARK,
            font = FontPreference.OPENDYSLEXIC,
            textSize = TextSizePreference.LARGE,
            clockSize = ClockSizePreference.LARGE,
            showClockSeconds = true,
            showAmPm = true,
            appLayout = AppLayoutPreference.GRID_TWO_COLUMN,
            textCase = TextCasePreference.UPPERCASE,
            iconStyle = IconStylePreference.BOXED,
            rowSpacing = RowSpacingPreference.AIRY,
            maxWidgetContacts = 5
        ).withCustomAppLabel(LauncherApp.TEXT_MESSAGES, "Texts")

        val contacts = (1..5).map { idx ->
            SpeedDialContact("id_$idx", "Contact $idx", "306555010$idx")
        }

        composeRule.setContent {
            MinimalLauncherTheme(
                darkTheme = true,
                fontPreference = settings.font,
                textSizePreference = settings.textSize
            ) {
                MinimalLauncherContent(
                    timeText = "12:34:56",
                    dateText = "Sun, Dec 20",
                    amPmText = "PM",
                    alarmText = "Alarm · Mon 7:30 AM",
                    clockSize = settings.clockSize,
                    apps = settings.visibleApps,
                    formatAppLabel = { app, defaultLabel -> settings.formatAppLabel(app, defaultLabel) },
                    iconStyle = settings.iconStyle,
                    appLayout = settings.appLayout,
                    rowSpacing = settings.rowSpacing,
                    showFlashlight = true,
                    flashlightOn = false,
                    onToggleFlashlight = { flashlightToggled = true },
                    batteryLabel = "84%+",
                    showContactsWidget = true,
                    maxWidgetContacts = settings.maxWidgetContacts,
                    contacts = contacts,
                    onOpenCustomize = { customizeOpened = true },
                    onAppClick = { clickedApps.add(it) }
                )
            }
        }

        composeRule.onNodeWithText("84%+").assertIsDisplayed()
        composeRule.onNodeWithText("Alarm · Mon 7:30 AM").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Turn flashlight on").performClick()
        composeRule.onNodeWithContentDescription("Customize").performClick()
        composeRule.onNodeWithText("TEXTS").performScrollTo().performClick()

        assertTrue(flashlightToggled)
        assertTrue(customizeOpened)
        assertEquals(listOf(LauncherApp.TEXT_MESSAGES), clickedApps)
    }

    @Test
    fun customizationSheetUpdatesSettingsAndProtectsResetWithTwoTaps() {
        var currentSettings by mutableStateOf(LauncherSettings())
        var resetCalled = false

        composeRule.setContent {
            MinimalLauncherTheme(darkTheme = true) {
                CustomizationSheet(
                    settings = currentSettings,
                    speedDialCount = 2,
                    onUpdateSettings = { currentSettings = it },
                    onOpenSpeedDial = {},
                    onResetDefaults = {
                        resetCalled = true
                        currentSettings = LauncherSettings()
                    },
                    onDismiss = {}
                )
            }
        }

        composeRule.onNodeWithText("2-Col Grid").performScrollTo().performClick()
        assertEquals(AppLayoutPreference.GRID_TWO_COLUMN, currentSettings.appLayout)

        composeRule.onNodeWithText("UPPER").performScrollTo().performClick()
        assertEquals(TextCasePreference.UPPERCASE, currentSettings.textCase)

        // First tap on Reset asks for confirmation instead of immediately wiping settings.
        composeRule.onNodeWithText("Reset to defaults").performScrollTo().performClick()
        assertFalse(resetCalled)
        assertEquals(AppLayoutPreference.GRID_TWO_COLUMN, currentSettings.appLayout)

        // Second tap confirms and restores defaults.
        composeRule.onNodeWithText("Tap again to reset").performScrollTo().performClick()
        assertTrue(resetCalled)
        assertEquals(AppLayoutPreference.LIST, currentSettings.appLayout)
        assertEquals(TextCasePreference.NORMAL, currentSettings.textCase)
    }

    @Test
    fun appShortcutsSheetDisplaysAppActionsAndRunsCallbacks() {
        var recordVideoClicked = false
        var flashlightClicked = false
        var moveToTopClicked = false

        composeRule.setContent {
            MinimalLauncherTheme(darkTheme = true) {
                AppShortcutsSheet(
                    app = LauncherApp.CAMERA,
                    settings = LauncherSettings(),
                    contacts = emptyList(),
                    flashlightAvailable = true,
                    flashlightOn = false,
                    onDismiss = {},
                    onOpenApp = {},
                    onNewMessage = {},
                    onOpenKeypad = {},
                    onNewContact = {},
                    onMapsSearch = {},
                    onTakePhoto = {},
                    onRecordVideo = { recordVideoClicked = true },
                    onToggleFlashlight = { flashlightClicked = true },
                    onNewCalendarEvent = {},
                    onOpenCalendarToday = {},
                    onRefreshWeather = {},
                    onToggleTempUnit = {},
                    onCallContact = {},
                    onMessageContact = {},
                    onOpenSpeedDial = {},
                    onMoveToTop = { moveToTopClicked = true },
                    onRenameApp = {},
                    onHideApp = {}
                )
            }
        }

        composeRule.onNodeWithText("Take Photo").assertIsDisplayed()
        composeRule.onNodeWithText("Record Video").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Turn flashlight on").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("↑ Top").assertIsDisplayed().performClick()

        assertTrue(recordVideoClicked)
        assertTrue(flashlightClicked)
        assertTrue(moveToTopClicked)
    }

    @Test
    fun minimalCalculatorCalculatesHistoryAndHandlesDivideByZero() {
        var closed = false
        var state by mutableStateOf(CalculatorState())

        composeRule.setContent {
            MinimalLauncherTheme(darkTheme = true) {
                MinimalCalculatorScreen(
                    state = state,
                    onStateChange = { state = it },
                    hapticFeedback = false,
                    reducedMotion = true,
                    onClose = { closed = true }
                )
            }
        }

        // Compute 12 + 8 = 20 and verify live preview
        composeRule.onNodeWithContentDescription("1").performClick()
        composeRule.onNodeWithContentDescription("2").performClick()
        composeRule.onNodeWithContentDescription("Add").performClick()
        composeRule.onNodeWithContentDescription("8").performClick()
        composeRule.onNodeWithText("= 20").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Equals").performClick()
        composeRule.onNodeWithText("12 + 8 =").assertIsDisplayed()
        composeRule.onNodeWithText("20").assertIsDisplayed()

        // Open History and verify saved entry
        composeRule.onNodeWithText("History (1)").performClick()
        composeRule.onNodeWithText("12 + 8").assertIsDisplayed()
        composeRule.onNodeWithText("= 20").assertIsDisplayed()

        // Recall from history closes panel and populates display
        composeRule.onNodeWithText("= 20").performClick()

        // Divide by zero shows clear error without crashing
        composeRule.onNodeWithContentDescription("Divide").performClick()
        composeRule.onNodeWithContentDescription("0").performClick()
        composeRule.onNodeWithContentDescription("Equals").performClick()
        composeRule.onNodeWithText("Can't divide by 0").assertIsDisplayed()

        // Back button closes calculator
        composeRule.onNodeWithContentDescription("Back to Home").performClick()
        assertTrue(closed)
    }

    @Test
    fun minimalContactsSearchesOpensDetailPinsAndProtectsDelete() {
        val sampleContacts = listOf(
            DeviceContact(
                contactId = 1L,
                lookupKey = "k1",
                displayName = "Alex Mercer",
                phones = listOf(ContactPhone("(306) 555-0142", "3065550142", "Mobile")),
                emails = listOf(ContactEmail("alex@example.com", "Work")),
                note = "Neighbor next door",
                starred = true
            ),
            DeviceContact(
                contactId = 2L,
                lookupKey = "k2",
                displayName = "Mom",
                phones = listOf(ContactPhone("(306) 555-0199", "3065550199", "Mobile"))
            )
        )

        var selectedId by mutableStateOf<Long?>(null)
        var editorDraft by mutableStateOf<ContactDraft?>(null)
        var pinnedContacts by mutableStateOf(emptyList<SpeedDialContact>())
        var calledPhone: String? = null
        var deletedId: Long? = null
        var closed = false

        composeRule.setContent {
            MinimalLauncherTheme(darkTheme = true) {
                MinimalContactsContent(
                    contacts = sampleContacts,
                    speedDialContacts = pinnedContacts,
                    hasReadPermission = true,
                    writableAccounts = listOf(
                        ContactAccount("user@gmail.com", ContactsRepository.GOOGLE_ACCOUNT_TYPE),
                        ContactAccount.DEVICE
                    ),
                    selectedContactId = selectedId,
                    editorDraft = editorDraft,
                    hapticFeedback = false,
                    reducedMotion = true,
                    onSelectContact = { selectedId = it.contactId },
                    onClearSelectedContact = { selectedId = null },
                    onStartCreateContact = { editorDraft = ContactDraft() },
                    onDismissEditor = { editorDraft = null },
                    onCallNumber = { _, number -> calledPhone = number },
                    onTogglePinToHome = { name, phone ->
                        pinnedContacts = SpeedDialRepository.addContact(pinnedContacts, name, phone)
                    },
                    onDeleteContact = { deletedId = it.contactId },
                    onClose = { closed = true }
                )
            }
        }

        // Verify list & Favorites filter
        composeRule.onNodeWithText("Alex Mercer").assertIsDisplayed()
        composeRule.onNodeWithText("Mom").assertIsDisplayed()
        composeRule.onNodeWithText("Favorites (1)").performClick()
        composeRule.onNodeWithText("Alex Mercer").assertIsDisplayed()
        composeRule.onNodeWithText("Mom").assertDoesNotExist()
        composeRule.onNodeWithText("All (2)").performClick()

        // Search by digits matches Alex Mercer
        composeRule.onNodeWithText("Search name or number…").performTextInput("0142")
        composeRule.onNodeWithText("Alex Mercer").assertIsDisplayed()
        composeRule.onNodeWithText("Mom").assertDoesNotExist()

        // Open detail screen
        composeRule.onNodeWithText("Alex Mercer").performClick()
        composeRule.onNodeWithText("Neighbor next door").assertIsDisplayed()

        // Call & Pin to Home
        composeRule.onNodeWithText("Call").performClick()
        assertEquals("(306) 555-0142", calledPhone)

        composeRule.onNodeWithText("Pin to Home").performClick()
        composeRule.onNodeWithText("Pinned on Home").assertIsDisplayed()

        // Two-tap delete protection
        composeRule.onNodeWithText("Delete Contact").performScrollTo().performClick()
        assertEquals(null, deletedId)
        composeRule.onNodeWithText("Tap again to delete").performScrollTo().performClick()
        assertEquals(1L, deletedId)

        // Back to list, clear search, back to home
        composeRule.onNodeWithContentDescription("Back").performClick()
        composeRule.onNodeWithContentDescription("Clear search").performClick()
        composeRule.onNodeWithText("+ New").performClick()
        composeRule.onNodeWithText("New Contact").assertIsDisplayed()
        composeRule.onNodeWithText("✓ Google · user@gmail.com").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Device Only").performScrollTo().performClick()
        composeRule.onNodeWithText("✓ Device Only").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Cancel").performClick()
        composeRule.onNodeWithContentDescription("Back to Home").performClick()
        assertTrue(closed)
    }

    @Test
    fun minimalWeatherDisplaysForecastExpandsAlertAndSwitchesCity() {
        val sampleReport = WeatherDetailReport(
            snapshot = WeatherSnapshot(
                temperatureC = -5,
                condition = "Drifting Snow",
                locationName = "Regina",
                conditionType = WeatherConditionType.SNOW,
                fetchedAtMillis = System.currentTimeMillis(),
                activeAlertCount = 1,
                stationId = "sk-32"
            ),
            stationId = "sk-32",
            stationName = "Regina Int'l Airport",
            provinceCode = "SK",
            feelsLikeC = -14,
            feelsLikeLabel = "Wind Chill",
            windSpeedKmh = 42,
            windGustKmh = 55,
            windDirection = "ESE",
            humidityPercent = 85,
            dewpointC = -7.0,
            pressureKpa = 99.8,
            pressureTendency = "Falling",
            alerts = listOf(
                WeatherAlert(
                    title = "ORANGE WARNING - WINTER STORM",
                    type = "warning",
                    detailText = "Heavy snow and blowing snow today.",
                    impact = "High"
                )
            ),
            hourly = listOf(
                HourlyForecastItem(
                    timestampIso = "2026-12-22T04:00:00Z",
                    temperatureC = -5,
                    condition = "Snow",
                    conditionType = WeatherConditionType.SNOW,
                    precipChancePercent = 100
                )
            ),
            periods = listOf(
                ForecastPeriod(
                    name = "Tonight",
                    shortSummary = "Periods of snow",
                    fullSummary = "Periods of snow. Amount 2 to 4 cm. Low minus 10.",
                    conditionType = WeatherConditionType.SNOW,
                    temperatureC = -10,
                    isHigh = false
                )
            ),
            aqhi = AqhiReading(value = 2.1, locationName = "Regina")
        )

        var tempUnit by mutableStateOf(TempUnit.CELSIUS)
        var showPicker by mutableStateOf(false)
        var query by mutableStateOf("")
        var selectedLocation by mutableStateOf<WeatherLocation>(WeatherLocation.CURRENT_LOCATION)
        var closed = false

        composeRule.setContent {
            MinimalLauncherTheme(darkTheme = true) {
                MinimalWeatherContent(
                    detailState = WeatherDetailUiState.Ready(sampleReport),
                    activeLocation = selectedLocation,
                    savedCities = emptyList(),
                    searchResults = CanadianCitiesCatalog.searchOffline(query),
                    searchQuery = query,
                    isSearchingOnline = false,
                    showLocationPicker = showPicker,
                    hasLocationPermission = false,
                    tempUnit = tempUnit,
                    use24Hour = false,
                    hapticFeedback = false,
                    reducedMotion = true,
                    onToggleTempUnit = {
                        tempUnit = if (tempUnit == TempUnit.CELSIUS) TempUnit.FAHRENHEIT else TempUnit.CELSIUS
                    },
                    onOpenLocationPicker = { showPicker = true },
                    onCloseLocationPicker = { showPicker = false },
                    onSearchQueryChange = { query = it },
                    onSelectLocation = {
                        selectedLocation = it
                        showPicker = false
                    },
                    onClose = { closed = true }
                )
            }
        }

        // Verify current weather hero, AQHI badge, and alert banner
        composeRule.onNodeWithText("Regina").assertIsDisplayed()
        composeRule.onNodeWithText("Drifting Snow").assertIsDisplayed()
        composeRule.onNodeWithText("AQHI 2 · Low").assertIsDisplayed()
        composeRule.onNodeWithText("ORANGE WARNING - WINTER STORM").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Heavy snow and blowing snow today.").assertIsDisplayed()

        // Expand forecast period to reveal full ECCC meteorologist summary
        composeRule.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(hasText("Tonight"))
        composeRule.onNodeWithText("Tonight").performClick()
        composeRule.onNodeWithText("Periods of snow. Amount 2 to 4 cm. Low minus 10.").assertIsDisplayed()

        // Toggle °C -> °F
        composeRule.onNodeWithText("°C").performClick()
        composeRule.onNodeWithText("°F").assertIsDisplayed()

        // Open location picker, search Saskatoon, and select it
        composeRule.onNodeWithText("Regina").performClick()
        composeRule.onNodeWithText("Search any Canadian city…").performTextInput("saskat")
        composeRule.onNodeWithText("Saskatoon").assertIsDisplayed().performClick()
        assertEquals("sk-40", selectedLocation.id)

        // Back closes weather screen
        composeRule.onNodeWithContentDescription("Back to Home").performClick()
        assertTrue(closed)
    }

    @Test
    fun minimalCalendarFiltersFamilyEventsOpensDetailProtectsDeleteAndCreatesEvent() {
        val today = java.time.LocalDate.of(2026, 12, 21)
        val month = java.time.YearMonth.of(2026, 12)
        val zone = java.time.ZoneId.systemDefault()
        val familyCal = DeviceCalendar(
            id = 1L,
            displayName = "Family",
            accountName = "family@gmail.com",
            accountType = CalendarRepository.GOOGLE_ACCOUNT_TYPE,
            isPrimary = false,
            isWritable = true,
            isVisible = true
        )
        val personalCal = DeviceCalendar(
            id = 2L,
            displayName = "Personal",
            accountName = "user@gmail.com",
            accountType = CalendarRepository.GOOGLE_ACCOUNT_TYPE,
            isPrimary = true,
            isWritable = true,
            isVisible = true
        )

        val startDinner = java.time.ZonedDateTime.of(today, java.time.LocalTime.of(18, 0), zone).toInstant().toEpochMilli()
        val endDinner = java.time.ZonedDateTime.of(today, java.time.LocalTime.of(19, 30), zone).toInstant().toEpochMilli()
        val familyEvent = CalendarEventItem(
            instanceId = 101L,
            eventId = 11L,
            calendarId = 1L,
            calendarName = "Family",
            isFamilyCalendar = true,
            isCalendarWritable = true,
            title = "Family Dinner",
            description = "Tacos at Grandma's",
            location = "123 Maple St",
            startMillis = startDinner,
            endMillis = endDinner,
            allDay = false,
            reminderMinutes = 30
        )
        val personalEvent = CalendarEventItem(
            instanceId = 102L,
            eventId = 12L,
            calendarId = 2L,
            calendarName = "Personal",
            isFamilyCalendar = false,
            isCalendarWritable = true,
            title = "Dentist Checkup",
            description = "",
            location = "",
            startMillis = startDinner - 3_600_000L,
            endMillis = startDinner - 1_800_000L,
            allDay = false
        )

        var filterCalId by mutableStateOf<Long?>(null)
        var selectedEvent by mutableStateOf<CalendarEventItem?>(null)
        var editorDraft by mutableStateOf<EventDraft?>(null)
        var deletedId: Long? = null
        var savedTitle: String? = null
        var savedCalId: Long? = null
        var closed = false

        composeRule.setContent {
            MinimalLauncherTheme(darkTheme = true) {
                MinimalCalendarContent(
                    today = today,
                    visibleMonth = month,
                    selectedDate = today,
                    calendars = listOf(familyCal, personalCal),
                    events = listOf(familyEvent, personalEvent),
                    filterCalendarId = filterCalId,
                    selectedEvent = selectedEvent,
                    editorDraft = editorDraft,
                    preferredCalendarId = null,
                    hasReadPermission = true,
                    isLoading = false,
                    noticeText = null,
                    use24Hour = false,
                    reducedMotion = true,
                    onSelectFilterCalendar = { filterCalId = it },
                    onSelectEvent = { selectedEvent = it },
                    onClearSelectedEvent = { selectedEvent = null },
                    onStartNewEvent = { editorDraft = EventDraft(date = it) },
                    onDraftChange = { editorDraft = it },
                    onDismissEditor = { editorDraft = null },
                    onSaveEvent = { draft, calId ->
                        savedTitle = draft.title
                        savedCalId = calId
                        editorDraft = null
                    },
                    onDeleteEvent = { deletedId = it.eventId },
                    onClose = { closed = true }
                )
            }
        }

        // Verify both events display, then filter by Family calendar
        composeRule.onNodeWithText("Family Dinner").assertIsDisplayed()
        composeRule.onNodeWithText("Dentist Checkup").assertIsDisplayed()
        composeRule.onNodeWithText("Family").performClick()
        composeRule.onNodeWithText("Family Dinner").assertIsDisplayed()
        composeRule.onNodeWithText("Dentist Checkup").assertDoesNotExist()

        // Open event detail & test two-tap delete protection
        composeRule.onNodeWithText("Family Dinner").performClick()
        composeRule.onNodeWithText("Tacos at Grandma's").assertIsDisplayed()
        composeRule.onNodeWithText("Delete Event").performScrollTo().performClick()
        assertEquals(null, deletedId)
        composeRule.onNodeWithText("Tap again to delete").performScrollTo().performClick()
        assertEquals(11L, deletedId)
        composeRule.onNodeWithContentDescription("Back").performClick()

        // Open New Event editor: defaults to Family Google calendar
        composeRule.onNodeWithText("+ New").performClick()
        composeRule.onNodeWithText("✓ Family").assertIsDisplayed()
        composeRule.onNodeWithText("Dinner, Dentist, Practice…").performTextInput("Hockey Game")
        composeRule.onNodeWithText("Save Event").performScrollTo().performClick()
        assertEquals("Hockey Game", savedTitle)
        assertEquals(1L, savedCalId)

        // Close calendar
        composeRule.onNodeWithContentDescription("Back to Home").performClick()
        assertTrue(closed)
    }

    @Test
    fun animatedTransitionsWithFullMotionRemainStableAndClearExitingSemantics() {
        var showCalc by mutableStateOf(true)
        var calcState by mutableStateOf(CalculatorState())
        var visibleMonth by mutableStateOf(java.time.YearMonth.of(2026, 12))
        var selectedDate by mutableStateOf(java.time.LocalDate.of(2026, 12, 21))
        var showCalendar by mutableStateOf(false)

        composeRule.setContent {
            MinimalLauncherTheme(darkTheme = true) {
                OverlayTransitionHost(
                    visible = showCalc,
                    reducedMotion = false
                ) {
                    MinimalCalculatorScreen(
                        state = calcState,
                        onStateChange = { calcState = it },
                        onTransformState = { transform -> calcState = transform(calcState) },
                        hapticFeedback = false,
                        reducedMotion = false,
                        onClose = { showCalc = false }
                    )
                }

                OverlayTransitionHost(
                    visible = showCalendar,
                    reducedMotion = false
                ) {
                    MinimalCalendarContent(
                        today = java.time.LocalDate.of(2026, 12, 21),
                        visibleMonth = visibleMonth,
                        selectedDate = selectedDate,
                        calendars = emptyList(),
                        events = emptyList(),
                        filterCalendarId = null,
                        selectedEvent = null,
                        editorDraft = null,
                        preferredCalendarId = null,
                        hasReadPermission = true,
                        isLoading = false,
                        noticeText = null,
                        use24Hour = false,
                        reducedMotion = false,
                        onSelectDate = { selectedDate = it },
                        onChangeMonth = { visibleMonth = it },
                        onClose = { showCalendar = false }
                    )
                }
            }
        }

        // Trigger error recoil shake (5 ÷ 0 =) and equals settle (7 + 3 =), then history sheetRise
        composeRule.onNodeWithContentDescription("5").performClick()
        composeRule.onNodeWithContentDescription("Divide").performClick()
        composeRule.onNodeWithContentDescription("0").performClick()
        composeRule.onNodeWithContentDescription("Equals").performClick()
        composeRule.onNodeWithText("Can't divide by 0").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Clear").performClick()
        composeRule.onNodeWithContentDescription("7").performClick()
        composeRule.onNodeWithContentDescription("Add").performClick()
        composeRule.onNodeWithContentDescription("3").performClick()
        composeRule.onNodeWithContentDescription("Equals").performClick()
        composeRule.onNodeWithText("10").assertIsDisplayed()

        composeRule.onNodeWithText("History (1)").performClick()
        composeRule.onNodeWithText("Keypad").assertIsDisplayed().performClick()

        // Close Calculator and open Calendar with full motion
        composeRule.onNodeWithContentDescription("Back to Home").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Calculator").assertDoesNotExist()

        composeRule.runOnIdle { showCalendar = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("December 2026").assertIsDisplayed()

        // Step forward and back across months with directionalMonthSlide
        composeRule.onNodeWithContentDescription("Next month").performClick()
        composeRule.onNodeWithText("January 2027").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Previous month").performClick()
        composeRule.onNodeWithText("December 2026").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Back to Home").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("December 2026").assertDoesNotExist()
    }
}
