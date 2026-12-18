package com.universaldocumentstudio.app.ui.theme

import androidx.compose.animation.core.SnapSpec
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
class MotionTest {
    @Test
    fun `requested profile is kept when system animation is enabled`() {
        assertEquals(
            MotionProfile.SYSTEM,
            resolveEffectiveMotionProfile(MotionProfile.SYSTEM, 1f),
        )
        assertEquals(
            MotionProfile.EXPRESSIVE,
            resolveEffectiveMotionProfile(MotionProfile.EXPRESSIVE, 0.5f),
        )
        assertEquals(
            MotionProfile.REDUCED,
            resolveEffectiveMotionProfile(MotionProfile.REDUCED, 1f),
        )
    }

    @Test
    fun `zero or invalid system animator scale forces reduced motion`() {
        assertEquals(
            MotionProfile.REDUCED,
            resolveEffectiveMotionProfile(MotionProfile.SYSTEM, 0f),
        )
        assertEquals(
            MotionProfile.REDUCED,
            resolveEffectiveMotionProfile(MotionProfile.EXPRESSIVE, 0f),
        )
        assertEquals(
            MotionProfile.REDUCED,
            resolveEffectiveMotionProfile(MotionProfile.EXPRESSIVE, Float.NaN),
        )
        assertEquals(
            MotionProfile.REDUCED,
            resolveEffectiveMotionProfile(MotionProfile.SYSTEM, -1f),
        )
    }

    @Test
    fun `reduced motion scheme uses snap for every effect and spatial spec`() {
        val reducedScheme = motionSchemeFor(MotionProfile.REDUCED)

        assertTrue(reducedScheme.defaultSpatialSpec<Float>() is SnapSpec<*>)
        assertTrue(reducedScheme.fastSpatialSpec<Float>() is SnapSpec<*>)
        assertTrue(reducedScheme.slowSpatialSpec<Float>() is SnapSpec<*>)
        assertTrue(reducedScheme.defaultEffectsSpec<Float>() is SnapSpec<*>)
        assertTrue(reducedScheme.fastEffectsSpec<Float>() is SnapSpec<*>)
        assertTrue(reducedScheme.slowEffectsSpec<Float>() is SnapSpec<*>)
    }
}
