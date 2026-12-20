package com.example.minimallauncher

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Color
import androidx.annotation.ColorInt
import androidx.core.content.edit
import androidx.core.graphics.createBitmap
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Keeps the system Home screen wallpaper synced to a solid color matching Minimal Launcher's
 * active light/dark background so Android's swipe-up gesture navigation never flashes a
 * mismatched wallpaper behind the shrinking app. Leaves the Lock screen wallpaper untouched.
 */
object LauncherWallpaperSync {

    private const val PREFS_NAME = "launcher_wallpaper_sync"
    private const val KEY_SYNCED_THEME = "synced_theme"
    private const val WALLPAPER_TILE_SIZE_PX = 64

    private val syncMutex = Mutex()

    internal fun themeKey(isDarkTheme: Boolean): String = if (isDarkTheme) "dark" else "light"

    @ColorInt
    internal fun wallpaperColor(isDarkTheme: Boolean): Int =
        if (isDarkTheme) Color.BLACK else Color.WHITE

    suspend fun syncIfNeeded(context: Context, isDarkTheme: Boolean): Boolean = syncMutex.withLock {
        val appContext = context.applicationContext
        val targetKey = themeKey(isDarkTheme)

        withContext(Dispatchers.IO) {
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.getString(KEY_SYNCED_THEME, null) == targetKey) {
                return@withContext false
            }

            val updated = applySolidHomeWallpaper(appContext, wallpaperColor(isDarkTheme))
            if (updated) {
                prefs.edit { putString(KEY_SYNCED_THEME, targetKey) }
            }
            updated
        }
    }

    private fun applySolidHomeWallpaper(context: Context, @ColorInt color: Int): Boolean {
        val wallpaperManager = WallpaperManager.getInstance(context)
        if (!wallpaperManager.isWallpaperSupported || !wallpaperManager.isSetWallpaperAllowed) {
            return false
        }

        val bitmap = createBitmap(WALLPAPER_TILE_SIZE_PX, WALLPAPER_TILE_SIZE_PX)
        return try {
            bitmap.eraseColor(color)
            wallpaperManager.setBitmap(
                bitmap,
                null,
                false,
                WallpaperManager.FLAG_SYSTEM
            )
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        } finally {
            bitmap.recycle()
        }
    }
}
