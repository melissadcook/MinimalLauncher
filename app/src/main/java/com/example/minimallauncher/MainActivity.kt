package com.example.minimallauncher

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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.example.minimallauncher.ui.theme.MinimalLauncherTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            var settings by remember {
                mutableStateOf(LauncherSettingsRepository.load(this))
            }
            val systemDark = isSystemInDarkTheme()
            val effectiveDark = settings.resolveDarkTheme(systemDark)

            DisposableEffect(effectiveDark) {
                enableEdgeToEdge(
                    statusBarStyle = if (effectiveDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (effectiveDark) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                )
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
}
