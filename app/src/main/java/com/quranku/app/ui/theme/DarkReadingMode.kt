package com.quranku.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix

/**
 * Dark reading-mode color inversion utilities for Quranku.
 *
 * The Mushaf page images contain black Arabic letters on a white background.
 * When Dark_Mode is enabled the images must be rendered with colors inverted
 * — white letters on a near-black (#0E0E0E) background — without needing
 * separate pre-inverted image assets (design: "Coil's ColorMatrix/ColorFilter
 * performs color inversion for dark mode").
 *
 * Requirements: 11.1, 11.2, 11.3
 */
object DarkReadingMode {

    /**
     * A [ColorFilter] that inverts RGB channels while preserving the alpha channel.
     *
     * The standard inversion matrix negates each color channel and offsets by 1
     * (in normalized 0..1 space, or 255 in 0..255 space):
     *
     * ```
     * | -1  0  0  0  255 |   R' = 255 - R
     * |  0 -1  0  0  255 |   G' = 255 - G
     * |  0  0 -1  0  255 |   B' = 255 - B
     * |  0  0  0  1    0 |   A' = A        (alpha unchanged)
     * ```
     *
     * Applied to a white pixel (255,255,255) → (0,0,0): black.
     * Applied to a black pixel (0,0,0) → (255,255,255): white.
     * Applied to the near-white page background → near-black, matching [DarkReadingBackground].
     *
     * Usage with Coil (AsyncImage):
     * ```kotlin
     * AsyncImage(
     *     model = pageUri,
     *     colorFilter = if (darkMode) DarkReadingMode.colorFilter else null,
     *     ...
     * )
     * ```
     *
     * Usage with Compose Image:
     * ```kotlin
     * Image(
     *     painter = painter,
     *     colorFilter = if (darkMode) DarkReadingMode.colorFilter else null,
     *     ...
     * )
     * ```
     */
    val colorFilter: ColorFilter by lazy {
        val matrix = ColorMatrix(
            floatArrayOf(
                -1f,  0f,  0f, 0f, 255f,   // R' = 255 - R
                 0f, -1f,  0f, 0f, 255f,   // G' = 255 - G
                 0f,  0f, -1f, 0f, 255f,   // B' = 255 - B
                 0f,  0f,  0f, 1f,   0f    // A' = A (alpha preserved)
            )
        )
        ColorFilter.colorMatrix(matrix)
    }

    /**
     * The background color to use behind the page image when Dark_Mode is enabled.
     *
     * Near-black #0E0E0E — softer than pure black (#000000) and paired with the
     * inverted white-on-dark image so the page edges don't create harsh contrast.
     *
     * Requirements: 11.1, 11.2
     */
    val pageBackground: Color = DarkReadingBackground

    /**
     * The background color to use behind the page image when Dark_Mode is disabled
     * (light reading mode).
     *
     * Warm off-white #FBF8F2 — the brand surface color that matches the original
     * white background of the page images.
     */
    val lightPageBackground: Color = BrandSurface

    /**
     * Returns the appropriate page background color based on the [darkMode] flag.
     *
     * @param darkMode `true` when Dark_Mode (color-inverted reading) is active.
     */
    fun pageBackgroundFor(darkMode: Boolean): Color =
        if (darkMode) pageBackground else lightPageBackground

    /**
     * Returns the [ColorFilter] to apply to the page [androidx.compose.ui.graphics.ImageBitmap]
     * / image painter based on the [darkMode] flag.
     *
     * Returns `null` (no filter) when dark mode is off, so the original page colors
     * are displayed unmodified (Requirement 11.2).
     *
     * @param darkMode `true` when Dark_Mode (color-inverted reading) is active.
     */
    fun colorFilterFor(darkMode: Boolean): ColorFilter? =
        if (darkMode) colorFilter else null
}
