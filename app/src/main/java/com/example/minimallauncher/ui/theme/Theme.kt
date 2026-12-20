package com.example.minimallauncher.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.example.minimallauncher.FontPreference
import com.example.minimallauncher.TextSizePreference

private val MinimalDarkColorScheme = darkColorScheme(
    primary = PureWhite,
    onPrimary = PureBlack,
    secondary = DarkMutedText,
    onSecondary = PureBlack,
    background = PureBlack,
    onBackground = PureWhite,
    surface = DarkSurface,
    onSurface = PureWhite,
    surfaceVariant = DarkSurface,
    onSurfaceVariant = DarkMutedText,
    outline = DarkOutline,
    outlineVariant = DarkOutline,
    inverseSurface = PureWhite,
    inverseOnSurface = PureBlack
)

private val MinimalLightColorScheme = lightColorScheme(
    primary = PureBlack,
    onPrimary = PureWhite,
    secondary = LightMutedText,
    onSecondary = PureWhite,
    background = PureWhite,
    onBackground = PureBlack,
    surface = LightSurface,
    onSurface = PureBlack,
    surfaceVariant = LightSurface,
    onSurfaceVariant = LightMutedText,
    outline = LightOutline,
    outlineVariant = LightOutline,
    inverseSurface = PureBlack,
    inverseOnSurface = PureWhite
)

@Composable
fun MinimalLauncherTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    fontPreference: FontPreference = FontPreference.OPENDYSLEXIC,
    textSizePreference: TextSizePreference = TextSizePreference.NORMAL,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) MinimalDarkColorScheme else MinimalLightColorScheme
    val typography = remember(fontPreference, textSizePreference) {
        createLauncherTypography(fontPreference, textSizePreference)
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        content = content
    )
}
