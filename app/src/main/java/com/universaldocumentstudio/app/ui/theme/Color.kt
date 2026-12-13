package com.universaldocumentstudio.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

private val IndigoPrimary = Color(0xFF415F91)
private val IndigoOnPrimary = Color(0xFFFFFFFF)
private val IndigoContainer = Color(0xFFD6E3FF)
private val IndigoOnContainer = Color(0xFF001B3E)
private val SlateSecondary = Color(0xFF565F71)
private val SlateOnSecondary = Color(0xFFFFFFFF)
private val SlateContainer = Color(0xFFDAE2F9)
private val SlateOnContainer = Color(0xFF131C2B)
private val PlumTertiary = Color(0xFF705575)
private val PlumOnTertiary = Color(0xFFFFFFFF)
private val PlumContainer = Color(0xFFFAD8FD)
private val PlumOnContainer = Color(0xFF28132E)
private val LightBackground = Color(0xFFF9F9FF)
private val LightOnBackground = Color(0xFF191C20)
private val LightSurfaceVariant = Color(0xFFE0E2EC)
private val LightOnSurfaceVariant = Color(0xFF44474E)
private val LightOutline = Color(0xFF74777F)
private val ErrorLight = Color(0xFFBA1A1A)
private val OnErrorLight = Color(0xFFFFFFFF)
private val ErrorContainerLight = Color(0xFFFFDAD6)
private val OnErrorContainerLight = Color(0xFF410002)

private val IndigoPrimaryDark = Color(0xFFAAC7FF)
private val IndigoOnPrimaryDark = Color(0xFF0A305F)
private val IndigoContainerDark = Color(0xFF284777)
private val IndigoOnContainerDark = Color(0xFFD6E3FF)
private val SlateSecondaryDark = Color(0xFFBEC6DC)
private val SlateOnSecondaryDark = Color(0xFF283141)
private val SlateContainerDark = Color(0xFF3E4759)
private val SlateOnContainerDark = Color(0xFFDAE2F9)
private val PlumTertiaryDark = Color(0xFFDDBCE0)
private val PlumOnTertiaryDark = Color(0xFF3F2844)
private val PlumContainerDark = Color(0xFF573E5C)
private val PlumOnContainerDark = Color(0xFFFAD8FD)
private val DarkBackground = Color(0xFF111318)
private val DarkOnBackground = Color(0xFFE2E2E9)
private val DarkSurfaceVariant = Color(0xFF44474E)
private val DarkOnSurfaceVariant = Color(0xFFC4C6D0)
private val DarkOutline = Color(0xFF8E9099)
private val ErrorDark = Color(0xFFFFB4AB)
private val OnErrorDark = Color(0xFF690005)
private val ErrorContainerDark = Color(0xFF93000A)
private val OnErrorContainerDark = Color(0xFFFFDAD6)

internal val StudioLightColorScheme = lightColorScheme(
    primary = IndigoPrimary,
    onPrimary = IndigoOnPrimary,
    primaryContainer = IndigoContainer,
    onPrimaryContainer = IndigoOnContainer,
    secondary = SlateSecondary,
    onSecondary = SlateOnSecondary,
    secondaryContainer = SlateContainer,
    onSecondaryContainer = SlateOnContainer,
    tertiary = PlumTertiary,
    onTertiary = PlumOnTertiary,
    tertiaryContainer = PlumContainer,
    onTertiaryContainer = PlumOnContainer,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightBackground,
    onSurface = LightOnBackground,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    error = ErrorLight,
    onError = OnErrorLight,
    errorContainer = ErrorContainerLight,
    onErrorContainer = OnErrorContainerLight,
)

internal val StudioDarkColorScheme = darkColorScheme(
    primary = IndigoPrimaryDark,
    onPrimary = IndigoOnPrimaryDark,
    primaryContainer = IndigoContainerDark,
    onPrimaryContainer = IndigoOnContainerDark,
    secondary = SlateSecondaryDark,
    onSecondary = SlateOnSecondaryDark,
    secondaryContainer = SlateContainerDark,
    onSecondaryContainer = SlateOnContainerDark,
    tertiary = PlumTertiaryDark,
    onTertiary = PlumOnTertiaryDark,
    tertiaryContainer = PlumContainerDark,
    onTertiaryContainer = PlumOnContainerDark,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkBackground,
    onSurface = DarkOnBackground,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    error = ErrorDark,
    onError = OnErrorDark,
    errorContainer = ErrorContainerDark,
    onErrorContainer = OnErrorContainerDark,
)
