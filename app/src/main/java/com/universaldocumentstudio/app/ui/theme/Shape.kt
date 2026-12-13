package com.universaldocumentstudio.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class ShapeProfile {
    BALANCED,
    ROUNDED,
    EXPRESSIVE,
}

internal data class ShapeTokens(
    val extraSmall: Dp,
    val small: Dp,
    val medium: Dp,
    val large: Dp,
    val extraLarge: Dp,
)

internal fun shapeTokensFor(profile: ShapeProfile): ShapeTokens = when (profile) {
    ShapeProfile.BALANCED -> ShapeTokens(
        extraSmall = 4.dp,
        small = 8.dp,
        medium = 12.dp,
        large = 16.dp,
        extraLarge = 28.dp,
    )
    ShapeProfile.ROUNDED -> ShapeTokens(
        extraSmall = 8.dp,
        small = 12.dp,
        medium = 20.dp,
        large = 28.dp,
        extraLarge = 36.dp,
    )
    ShapeProfile.EXPRESSIVE -> ShapeTokens(
        extraSmall = 12.dp,
        small = 16.dp,
        medium = 24.dp,
        large = 32.dp,
        extraLarge = 44.dp,
    )
}

internal fun studioShapes(profile: ShapeProfile): Shapes {
    val tokens = shapeTokensFor(profile)
    return Shapes(
        extraSmall = RoundedCornerShape(tokens.extraSmall),
        small = RoundedCornerShape(tokens.small),
        medium = RoundedCornerShape(tokens.medium),
        large = RoundedCornerShape(tokens.large),
        extraLarge = RoundedCornerShape(tokens.extraLarge),
    )
}
