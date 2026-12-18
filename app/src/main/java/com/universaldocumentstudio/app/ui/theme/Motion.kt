package com.universaldocumentstudio.app.ui.theme

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext

enum class MotionProfile {
    SYSTEM,
    REDUCED,
    EXPRESSIVE,
}

data class StudioMotionState(
    val effectiveProfile: MotionProfile,
    val systemAnimatorScale: Float,
)

internal val LocalStudioMotion = staticCompositionLocalOf {
    StudioMotionState(
        effectiveProfile = MotionProfile.SYSTEM,
        systemAnimatorScale = 1f,
    )
}

internal fun resolveEffectiveMotionProfile(
    requestedProfile: MotionProfile,
    systemAnimatorScale: Float,
): MotionProfile {
    if (requestedProfile == MotionProfile.REDUCED) return MotionProfile.REDUCED
    if (systemAnimatorScale.isNaN() || systemAnimatorScale <= 0f) return MotionProfile.REDUCED
    return requestedProfile
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
internal fun motionSchemeFor(profile: MotionProfile): MotionScheme = when (profile) {
    MotionProfile.SYSTEM -> MotionScheme.standard()
    MotionProfile.REDUCED -> ReducedMotionScheme
    MotionProfile.EXPRESSIVE -> MotionScheme.expressive()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private object ReducedMotionScheme : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> = snap()

    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> = snap()
}

@Composable
internal fun rememberSystemAnimatorScale(): Float {
    val resolver = LocalContext.current.applicationContext.contentResolver
    var scale by remember(resolver) { mutableFloatStateOf(readSystemAnimatorScale(resolver)) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                scale = readSystemAnimatorScale(resolver)
            }
        }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE),
            false,
            observer,
        )
        scale = readSystemAnimatorScale(resolver)
        onDispose {
            resolver.unregisterContentObserver(observer)
        }
    }
    return scale
}

private fun readSystemAnimatorScale(resolver: ContentResolver): Float = try {
    Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
} catch (_: SecurityException) {
    1f
}
