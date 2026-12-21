package com.example.minimallauncher

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.minimallauncher.ui.theme.MinimalLauncherTheme

class MainActivity : ComponentActivity() {

    private var homePressSignal by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val initialSettings = LauncherSettingsRepository.load(this)
        val initialSystemDark =
            (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        val initialEffectiveDark = initialSettings.resolveDarkTheme(initialSystemDark)
        applySystemBars(initialEffectiveDark)

        setContent {
            var settings by remember { mutableStateOf(initialSettings) }
            val systemDark = isSystemInDarkTheme()
            val effectiveDark = settings.resolveDarkTheme(systemDark)
            val lastAppliedDark = remember { booleanArrayOf(initialEffectiveDark) }

            DisposableEffect(effectiveDark) {
                if (lastAppliedDark[0] != effectiveDark) {
                    lastAppliedDark[0] = effectiveDark
                    applySystemBars(effectiveDark)
                }
                onDispose {}
            }

            BackHandler(enabled = true) {
                // Consume back navigation so the home launcher remains active.
            }
            MinimalLauncherTheme(
                darkTheme = effectiveDark,
                fontPreference = settings.font,
                textSizePreference = settings.textSize
            ) {
                MinimalLauncherScreen(
                    settings = settings,
                    homePressSignal = homePressSignal,
                    onUpdateSettings = { updated ->
                        settings = updated
                        LauncherSettingsRepository.save(this, updated)
                    },
                    onLaunchApp = { app, launchOptions ->
                        AppLauncher.launch(this, app, launchOptions)
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val isHomeIntent = runCatching {
            intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)
        }.getOrDefault(false)
        if (isHomeIntent) {
            homePressSignal += 1
        }
    }

    private fun applySystemBars(isDarkTheme: Boolean) {
        runCatching {
            val barStyle = if (isDarkTheme) {
                SystemBarStyle.dark(Color.TRANSPARENT)
            } else {
                SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            }
            enableEdgeToEdge(
                statusBarStyle = barStyle,
                navigationBarStyle = barStyle
            )
        }
    }
}
