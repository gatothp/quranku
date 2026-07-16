package com.quranku.app.domain.model

/**
 * Precomputed parameters describing how a Mushaf page bitmap is rendered on screen.
 *
 * These values are derived once in `onGloballyPositioned` from the Image composable's
 * actual layout size and the bitmap's intrinsic dimensions. Both the bbox overlay and
 * the long-press hit-test use these values so they always agree on the coordinate mapping.
 *
 * Bbox coordinates are in the original image space (1200 × 1754 px). The actual loaded
 * bitmap may differ in size (e.g. 369 × 596 px), so X and Y have separate scale factors.
 *
 * @param scaleX  Horizontal scale: bbox original-X → screen px.
 * @param scaleY  Vertical scale:   bbox original-Y → screen px.
 * @param offsetX Letterbox left offset in screen px (0 if image fills full width).
 * @param offsetY Letterbox top  offset in screen px (0 if image fills full height).
 * @param slotW   Width  of the image slot in screen px.
 * @param slotH   Height of the image slot in screen px.
 */
data class ImageRenderParams(
    val scaleX: Float,
    val scaleY: Float,
    val offsetX: Float,
    val offsetY: Float,
    val slotW: Float,
    val slotH: Float
)
