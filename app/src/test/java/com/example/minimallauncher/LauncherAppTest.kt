package com.example.minimallauncher

import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherAppTest {

    @Test
    fun launcherContainsExpectedApps() {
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
            LauncherApp.entries
        )
    }

    @Test
    fun eachAppMapsToExpectedLabelAndBoringIcon() {
        assertEquals(R.string.app_text_messages, LauncherApp.TEXT_MESSAGES.labelRes)
        assertEquals(R.drawable.ic_boring_messages, LauncherApp.TEXT_MESSAGES.iconRes)

        assertEquals(R.string.app_maps, LauncherApp.MAPS.labelRes)
        assertEquals(R.drawable.ic_boring_maps, LauncherApp.MAPS.iconRes)

        assertEquals(R.string.app_phone, LauncherApp.PHONE.labelRes)
        assertEquals(R.drawable.ic_boring_phone, LauncherApp.PHONE.iconRes)

        assertEquals(R.string.app_contacts, LauncherApp.CONTACTS.labelRes)
        assertEquals(R.drawable.ic_boring_contacts, LauncherApp.CONTACTS.iconRes)

        assertEquals(R.string.app_calculator, LauncherApp.CALCULATOR.labelRes)
        assertEquals(R.drawable.ic_boring_calculator, LauncherApp.CALCULATOR.iconRes)

        assertEquals(R.string.app_camera, LauncherApp.CAMERA.labelRes)
        assertEquals(R.drawable.ic_boring_camera, LauncherApp.CAMERA.iconRes)

        assertEquals(R.string.app_photos, LauncherApp.PHOTOS.labelRes)
        assertEquals(R.drawable.ic_boring_photos, LauncherApp.PHOTOS.iconRes)

        assertEquals(R.string.app_calendar, LauncherApp.CALENDAR.labelRes)
        assertEquals(R.drawable.ic_boring_calendar, LauncherApp.CALENDAR.iconRes)

        assertEquals(R.string.app_weather, LauncherApp.WEATHER.labelRes)
        assertEquals(R.drawable.ic_boring_weather, LauncherApp.WEATHER.iconRes)
    }
}
