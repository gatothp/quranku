package com.quranku.app.ui.screens

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.quranku.app.domain.model.AyatBbox

/**
 * A [Painter] that renders a Quran page bitmap and draws red bounding-box rectangles
 * on top of it, all in the bitmap's own pixel coordinate space.
 *
 * The Painter's [intrinsicSize] is the bitmap's actual pixel dimensions (e.g. 369×596).
 * Compose scales the DrawScope uniformly to fit/fill the Image slot via [ContentScale],
 * so rectangles drawn here are guaranteed to align with the rendered image pixels.
 *
 * Bbox coordinates are in a 1200×H logical space. The origH is NOT hardcoded as 1754 —
 * instead it is derived from the bitmap's actual aspect ratio so that the X and Y scales
 * are equal (uniform downsampling assumption):
 *
 *   origH_effective = bitmapH * (origW / bitmapW)
 *
 * This accounts for the fact that the deployed PNG assets (369×596) have a different
 * aspect ratio than the bbox coordinate space comment of 1200×1754, which was measured
 * on a differently-proportioned source image.
 *
 * @param bitmap   The page image bitmap (e.g. 369×596 px).
 * @param bboxes   Bounding boxes in the 1200-unit-wide coordinate space.
 * @param origW    Width of the bbox coordinate space (default 1200).
 */
class BboxOverlayPainter(
    private val bitmap: ImageBitmap,
    private val bboxes: List<AyatBbox>,
    private val origW: Float = 1200f,
) : Painter() {

    // Effective origH derived from the bitmap's aspect ratio — makes scaleX == scaleY.
    private val origH: Float = bitmap.height.toFloat() * (origW / bitmap.width.toFloat())

    override val intrinsicSize: Size
        get() = Size(bitmap.width.toFloat(), bitmap.height.toFloat())

    override fun DrawScope.onDraw() {
        // Draw the bitmap filling the DrawScope (Compose handles the Fit/FillWidth scaling)
        drawImage(
            image     = bitmap,
            srcOffset = IntOffset.Zero,
            srcSize   = IntSize(bitmap.width, bitmap.height),
            dstOffset = IntOffset.Zero,
            dstSize   = IntSize(size.width.toInt(), size.height.toInt()),
        )

        if (!DEBUG_SHOW_BBOXES || bboxes.isEmpty()) return

        val scale = size.width / origW
        bboxes.forEach { bbox ->
            drawRect(
                color   = Color.Red,
                topLeft = Offset(bbox.x * scale, bbox.y * scale),
                size    = Size(bbox.width * scale, bbox.height * scale),
                style   = Stroke(width = 2f)
            )
        }
    }

    companion object {
        /** Flip to true to draw debug bbox rectangles over the page image. */
        const val DEBUG_SHOW_BBOXES = false
    }
}
