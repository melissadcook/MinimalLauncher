package com.example.minimallauncher.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.minimallauncher.FontPreference
import com.example.minimallauncher.R
import com.example.minimallauncher.TextSizePreference

val OpenDyslexicFontFamily = FontFamily(
    Font(R.font.opendyslexic_regular, FontWeight.Light),
    Font(R.font.opendyslexic_regular, FontWeight.Normal),
    Font(R.font.opendyslexic_bold, FontWeight.Medium),
    Font(R.font.opendyslexic_bold, FontWeight.SemiBold),
    Font(R.font.opendyslexic_bold, FontWeight.Bold)
)

fun createLauncherTypography(
    fontPreference: FontPreference = FontPreference.OPENDYSLEXIC,
    textSizePreference: TextSizePreference = TextSizePreference.NORMAL
): Typography {
    val isDyslexic = fontPreference == FontPreference.OPENDYSLEXIC
    val family = if (isDyslexic) OpenDyslexicFontFamily else FontFamily.SansSerif
    val scale = textSizePreference.scale

    val displayLargeSize = (if (isDyslexic) 48f else 56f) * scale
    val displayLargeLine = (if (isDyslexic) 56f else 64f) * scale
    val displaySize = (if (isDyslexic) 36f else 44f) * scale
    val displayLine = (if (isDyslexic) 46f else 52f) * scale
    val headlineSmallSize = (if (isDyslexic) 21f else 24f) * scale
    val headlineSmallLine = (if (isDyslexic) 29f else 31f) * scale
    val titleSize = (if (isDyslexic) 19f else 22f) * scale
    val titleLine = (if (isDyslexic) 26f else 28f) * scale
    val titleMedSize = (if (isDyslexic) 16f else 18f) * scale
    val titleMedLine = (if (isDyslexic) 23f else 25f) * scale
    val bodyLargeSize = (if (isDyslexic) 15f else 16f) * scale
    val bodyLargeLine = (if (isDyslexic) 23f else 24f) * scale
    val bodyMedSize = (if (isDyslexic) 13f else 14f) * scale
    val bodyMedLine = (if (isDyslexic) 19f else 20f) * scale
    val bodySmallSize = (if (isDyslexic) 12f else 12.5f) * scale
    val bodySmallLine = (if (isDyslexic) 17f else 18f) * scale
    val labelMedSize = (if (isDyslexic) 11.5f else 12f) * scale
    val labelMedLine = (if (isDyslexic) 16f else 16.5f) * scale
    val labelSmallSize = (if (isDyslexic) 10.5f else 11f) * scale
    val labelSmallLine = (if (isDyslexic) 14.5f else 15f) * scale

    return Typography(
        displayLarge = TextStyle(
            fontFamily = family,
            fontWeight = if (isDyslexic) FontWeight.Normal else FontWeight.Light,
            fontSize = displayLargeSize.sp,
            lineHeight = displayLargeLine.sp,
            letterSpacing = if (isDyslexic) 0.sp else (-0.5).sp
        ),
        displayMedium = TextStyle(
            fontFamily = family,
            fontWeight = if (isDyslexic) FontWeight.Normal else FontWeight.Light,
            fontSize = displaySize.sp,
            lineHeight = displayLine.sp,
            letterSpacing = if (isDyslexic) 0.sp else (-0.5).sp
        ),
        headlineSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = headlineSmallSize.sp,
            lineHeight = headlineSmallLine.sp,
            letterSpacing = 0.2.sp
        ),
        titleLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = titleSize.sp,
            lineHeight = titleLine.sp,
            letterSpacing = 0.25.sp
        ),
        titleMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = titleMedSize.sp,
            lineHeight = titleMedLine.sp,
            letterSpacing = 0.2.sp
        ),
        bodyLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = bodyLargeSize.sp,
            lineHeight = bodyLargeLine.sp,
            letterSpacing = 0.25.sp
        ),
        bodyMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = bodyMedSize.sp,
            lineHeight = bodyMedLine.sp,
            letterSpacing = 0.25.sp
        ),
        bodySmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = bodySmallSize.sp,
            lineHeight = bodySmallLine.sp,
            letterSpacing = 0.25.sp
        ),
        labelLarge = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = bodyMedSize.sp,
            lineHeight = bodyMedLine.sp,
            letterSpacing = 0.25.sp
        ),
        labelMedium = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = labelMedSize.sp,
            lineHeight = labelMedLine.sp,
            letterSpacing = 0.4.sp
        ),
        labelSmall = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = labelSmallSize.sp,
            lineHeight = labelSmallLine.sp,
            letterSpacing = 0.3.sp
        )
    )
}
