package com.example.minimallauncher

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.minimallauncher.ui.theme.MinimalLauncherTheme
import org.junit.Assert.assertEquals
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
        composeRule.onNodeWithText("Regina · Mainly Clear").assertIsDisplayed()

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
}
