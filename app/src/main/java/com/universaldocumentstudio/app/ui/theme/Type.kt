package com.universaldocumentstudio.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

private fun studioTextStyle(
    fontSize: TextUnit,
    lineHeight: TextUnit,
    letterSpacing: TextUnit,
    fontWeight: FontWeight,
): TextStyle = TextStyle(
    fontWeight = fontWeight,
    fontSize = fontSize,
    lineHeight = lineHeight,
    letterSpacing = letterSpacing,
)

internal val StudioTypography = Typography(
    displayLarge = studioTextStyle(57.sp, 64.sp, (-0.25).sp, FontWeight.SemiBold),
    displayMedium = studioTextStyle(45.sp, 52.sp, 0.sp, FontWeight.SemiBold),
    displaySmall = studioTextStyle(36.sp, 44.sp, 0.sp, FontWeight.SemiBold),
    headlineLarge = studioTextStyle(32.sp, 40.sp, 0.sp, FontWeight.SemiBold),
    headlineMedium = studioTextStyle(28.sp, 36.sp, 0.sp, FontWeight.SemiBold),
    headlineSmall = studioTextStyle(24.sp, 32.sp, 0.sp, FontWeight.SemiBold),
    titleLarge = studioTextStyle(22.sp, 28.sp, 0.sp, FontWeight.Medium),
    titleMedium = studioTextStyle(16.sp, 24.sp, 0.15.sp, FontWeight.Medium),
    titleSmall = studioTextStyle(14.sp, 20.sp, 0.1.sp, FontWeight.Medium),
    bodyLarge = studioTextStyle(16.sp, 24.sp, 0.5.sp, FontWeight.Normal),
    bodyMedium = studioTextStyle(14.sp, 20.sp, 0.25.sp, FontWeight.Normal),
    bodySmall = studioTextStyle(12.sp, 16.sp, 0.4.sp, FontWeight.Normal),
    labelLarge = studioTextStyle(14.sp, 20.sp, 0.1.sp, FontWeight.Medium),
    labelMedium = studioTextStyle(12.sp, 16.sp, 0.5.sp, FontWeight.Medium),
    labelSmall = studioTextStyle(11.sp, 16.sp, 0.5.sp, FontWeight.Medium),
)
