package com.quranku.app.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

// ── Static brand colour schemes (Android < 12 fallback) ─────────────────────

private val BrandLightColorScheme = lightColorScheme(
    primary          = BrandPrimary,
    onPrimary        = BrandOnPrimary,
    surface          = BrandSurface,
    onSurface        = BrandOnSurface,
    background       = BrandSurface,
    onBackground     = BrandOnSurface,
    // Subtle tonal surface for juz section headers and elevated surfaces
    surfaceVariant   = BrandSurface,
    onSurfaceVariant = BrandOnSurface,
)

private val BrandDarkColorScheme = darkColorScheme(
    primary          = BrandPrimaryDark,
    onPrimary        = BrandOnPrimaryDark,
    surface          = BrandSurfaceDark,
    onSurface        = BrandOnSurfaceDark,
    background       = BrandSurfaceDark,
    onBackground     = BrandOnSurfaceDark,
    surfaceVariant   = BrandSurfaceDark,
    onSurfaceVariant = BrandOnSurfaceDark,
)

// ── Reduced-motion composition local ─────────────────────────────────────────

/**
 * Provides a flag indicating whether the user has enabled the "remove animations"
 * / reduced-motion accessibility setting.  When `true`, page-flip and overlay
 * transitions should fall back to instant cross-fades (design: "Motion honors the
 * system 'remove animations' / reduced-motion accessibility setting").
 *
 * Consumers: `LocalReducedMotion.current`
 */
val LocalReducedMotion = compositionLocalOf { false }

/**
 * Reads the system animation-scale and returns `true` when the user has disabled
 * animations (scale == 0f) or reduced them (scale < 1f is close enough to the
 * intent of the accessibility setting to warrant simplified motion).
 */
private fun isReducedMotion(context: android.content.Context): Boolean {
    val scale = android.provider.Settings.Global.getFloat(
        context.contentResolver,
        android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
        1f
    )
    return scale < 0.5f
}

// ── Standard transition durations (respects reduced motion) ──────────────────

/**
 * Standard durations for page-flip and overlay animations.
 * When reduced motion is active, callers should use [DURATION_INSTANT] (0ms).
 *
 * Design spec: "short, soft transitions (~200–250ms, standard easing)"
 */
object MotionDuration {
    /** Standard animation duration for most UI transitions (200ms). */
    const val STANDARD = 200

    /** Slightly longer duration for page horizontal transitions (250ms). */
    const val PAGE_FLIP = 250

    /** Instant (no animation) — used when the reduced-motion flag is set. */
    const val INSTANT = 0
}

/**
 * Returns the appropriate animation duration in milliseconds, respecting the
 * system's reduced-motion setting exposed through [LocalReducedMotion].
 *
 * Usage:
 * ```kotlin
 * val duration = motionDuration(preferred = MotionDuration.PAGE_FLIP)
 * ```
 */
@Composable
fun motionDuration(preferred: Int): Int {
    return if (LocalReducedMotion.current) MotionDuration.INSTANT else preferred
}

// ── Root Compose theme ────────────────────────────────────────────────────────

/**
 * Root Compose theme for Quranku.
 *
 * Applies dynamic color (Material You) on Android 12+ and falls back to the
 * curated brand palette on older devices. The [darkTheme] parameter mirrors the
 * app's dark-mode setting (Requirement 11), not the system dark-mode preference,
 * so the page-image inversion and the chrome color scheme stay in sync.
 *
 * Provides [LocalReducedMotion] so descendant composables can respect the system
 * animation-scale accessibility setting.
 *
 * Requirements: 11.1, 11.2
 */
@Composable
fun QurankulTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+.
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> BrandDarkColorScheme
        else      -> BrandLightColorScheme
    }

    val reducedMotion = isReducedMotion(context)

    // Keep status bar icons readable against the edge-to-edge surface.
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            @Suppress("DEPRECATION")
            window.statusBarColor = colorScheme.background.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }

    CompositionLocalProvider(LocalReducedMotion provides reducedMotion) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography  = QurankulTypography,
            shapes      = QurankulShapes,
            content     = content,
        )
    }
}

// ── Color helpers ─────────────────────────────────────────────────────────────

/**
 * Extension to convert a Compose [androidx.compose.ui.graphics.Color] to an ARGB int.
 * Delegates to the Compose Color.toArgb() extension already available in the runtime,
 * provided here as a convenience import target so callers don't need an explicit import.
 */
private fun androidx.compose.ui.graphics.Color.toArgb(): Int =
    android.graphics.Color.argb(
        (alpha * 255).toInt(),
        (red   * 255).toInt(),
        (green * 255).toInt(),
        (blue  * 255).toInt(),
    )
