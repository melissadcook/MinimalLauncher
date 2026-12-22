package com.example.minimallauncher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
}
