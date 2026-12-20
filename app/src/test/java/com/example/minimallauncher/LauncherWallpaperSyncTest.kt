package com.example.minimallauncher

import android.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class LauncherWallpaperSyncTest {

    @Test
    fun themeKeyMatchesDarkAndLightModes() {
        assertEquals("dark", LauncherWallpaperSync.themeKey(isDarkTheme = true))
        assertEquals("light", LauncherWallpaperSync.themeKey(isDarkTheme = false))
    }

    @Test
    fun wallpaperColorMatchesLauncherBackground() {
        assertEquals(Color.BLACK, LauncherWallpaperSync.wallpaperColor(isDarkTheme = true))
        assertEquals(Color.WHITE, LauncherWallpaperSync.wallpaperColor(isDarkTheme = false))
    }
}
