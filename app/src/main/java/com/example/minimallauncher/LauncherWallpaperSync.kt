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
            val prefs = runCatching {
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            }.getOrNull() ?: return@withContext false

            val currentKey = runCatching {
                prefs.getString(KEY_SYNCED_THEME, null)
            }.getOrNull()
            if (currentKey == targetKey) {
                return@withContext false
            }

            val updated = applySolidHomeWallpaper(appContext, wallpaperColor(isDarkTheme))
            if (updated) {
                runCatching {
                    prefs.edit { putString(KEY_SYNCED_THEME, targetKey) }
                }
            }
            updated
        }
    }

    private fun applySolidHomeWallpaper(context: Context, @ColorInt color: Int): Boolean {
        val wallpaperManager = runCatching {
            WallpaperManager.getInstance(context)
        }.getOrNull() ?: return false

        val allowed = runCatching {
            wallpaperManager.isWallpaperSupported && wallpaperManager.isSetWallpaperAllowed
        }.getOrDefault(false)
        if (!allowed) {
            return false
        }

        val bitmap = try {
            createBitmap(WALLPAPER_TILE_SIZE_PX, WALLPAPER_TILE_SIZE_PX)
        } catch (_: OutOfMemoryError) {
            return false
        } catch (_: RuntimeException) {
            return false
        }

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
        } catch (_: RuntimeException) {
            false
        } catch (_: OutOfMemoryError) {
            false
        } finally {
            bitmap.recycle()
        }
    }
}
