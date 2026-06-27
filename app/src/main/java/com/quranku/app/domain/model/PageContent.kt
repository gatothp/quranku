package com.quranku.app.domain.model

import androidx.compose.ui.graphics.ImageBitmap

/**
 * A successfully loaded Quran page image.
 * [page] is the 1..604 page number; [bitmap] is the decoded PNG ready for rendering.
 */
data class PageImage(
    val page: Int,
    val bitmap: ImageBitmap
)

/**
 * Indicates which boundary was hit during swipe navigation, used to present a
 * visible boundary indication to the reader (Requirement 2.3, 2.4).
 */
enum class BoundaryHint {
    /** The reader is on the first page and swiped left-to-right (previous). */
    FIRST_PAGE,
    /** The reader is on the last page (604) and swiped right-to-left (next). */
    LAST_PAGE
}

/**
 * Describes a page image load failure for display in the UI (Requirement 1.4, 7.6).
 * [page] identifies the page that failed to load; [message] is a human-readable
 * description of the error.
 */
data class PageLoadError(
    val page: Int,
    val message: String
)
