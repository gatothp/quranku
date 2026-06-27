package com.quranku.app.ui.theme

import androidx.compose.ui.graphics.Color

// ── Brand palette (fallback when dynamic color is unavailable) ──────────────
// A quiet paper-and-ink scheme as described in the design document.

/** Warm off-white surface */
val BrandSurface       = Color(0xFFFBF8F2)
/** Deep ink text */
val BrandOnSurface     = Color(0xFF1B1A17)
/** Muted teal-green primary */
val BrandPrimary       = Color(0xFF2E6E5E)
/** On-primary (white) */
val BrandOnPrimary     = Color(0xFFFFFFFF)

// Dark-mode counterparts
val BrandSurfaceDark   = Color(0xFF1B1A17)
val BrandOnSurfaceDark = Color(0xFFFBF8F2)
val BrandPrimaryDark   = Color(0xFF5CB89E)
val BrandOnPrimaryDark = Color(0xFF003829)

// ── Dark reading-mode page background ────────────────────────────────────────
/**
 * Near-black background used when Dark_Mode is enabled. The page image is
 * color-inverted so Arabic text appears white; this background fills the space
 * around the inverted page and avoids a harsh pure-black (#000000) appearance.
 *
 * Design spec: "white letters on a near-black background `#0E0E0E`"
 * Requirements: 11.1, 11.2
 */
val DarkReadingBackground = Color(0xFF0E0E0E)
