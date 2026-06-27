package com.quranku.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

/**
 * Material 3 shape scale for Quranku.
 *
 * - `extraLarge` / `large`: 28 dp — bottom sheets and dialogs
 * - `medium`:               16 dp — cards
 * - `small`:                12 dp — buttons
 *
 * The design document specifies:
 *   "Material 3 rounded shapes — 28dp for bottom sheets and dialogs,
 *    16dp for cards, 12dp for buttons."
 */
val QurankulShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small      = RoundedCornerShape(12.dp),   // buttons
    medium     = RoundedCornerShape(16.dp),   // cards
    large      = RoundedCornerShape(28.dp),   // bottom sheets / dialogs
    extraLarge = RoundedCornerShape(28.dp),   // large bottom sheets
)
