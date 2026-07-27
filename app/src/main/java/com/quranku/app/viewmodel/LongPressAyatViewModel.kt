package com.quranku.app.viewmodel

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.model.AyatBbox
import com.quranku.app.domain.model.AyatRef
import com.quranku.app.domain.model.FavoriteAddResult
import com.quranku.app.domain.model.ImageRenderParams
import com.quranku.app.domain.repository.BboxRepository
import com.quranku.app.domain.repository.FavoritesRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// ── State types ───────────────────────────────────────────────────────────────

/**
 * State of the floating ayat context menu.
 *
 * Requirements: 10.2
 */
sealed interface AyatContextMenuState {
    /** The menu is not visible. */
    data object Hidden : AyatContextMenuState

    /**
     * The menu is visible for a specific ayat.
     *
     * @param ayatRef          The identified surat and ayat.
     * @param screenPosition   Touch position in the outer Box's coordinate space (pixels).
     * @param isFavorited      Whether this ayat is currently in the user's favorites.
     * @param suratDisplayName Display name of the surat (e.g. "Surat 1").
     * @param selectedBboxes   All bounding boxes for this ayat on the current page
     *                         (an ayat may span multiple lines), in original-image pixel space.
     */
    data class Visible(
        val ayatRef: AyatRef,
        val screenPosition: Offset,
        val isFavorited: Boolean,
        val suratDisplayName: String,
        val selectedBboxes: List<AyatBbox> = emptyList()
    ) : AyatContextMenuState
}

/**
 * Result of a favorite toggle action initiated from the context menu.
 *
 * Requirements: 7.4, 7.5, 7.6
 */
sealed interface FavoriteActionResult {
    data object Added   : FavoriteActionResult
    data object Removed : FavoriteActionResult
    data object Error   : FavoriteActionResult
}

// ── ViewModel ─────────────────────────────────────────────────────────────────

/**
 * ViewModel that owns bbox loading, hit-test logic, and the [AyatContextMenuState].
 *
 * Receives long-press events from [ReaderScreen], resolves them to an [AyatRef] using
 * bounding-box data, and exposes the context menu state so the UI can render
 * [AyatContextMenu].
 *
 * Requirements: 3, 4, 5, 6, 7, 10
 */
class LongPressAyatViewModel(
    private val bboxRepository: BboxRepository,
    private val favoritesRepository: FavoritesRepository
) : ViewModel() {

    private val _menuState = MutableStateFlow<AyatContextMenuState>(AyatContextMenuState.Hidden)

    /**
     * Observable context menu state.
     * Requirements: 10.2
     */
    val menuState: StateFlow<AyatContextMenuState> = _menuState.asStateFlow()

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Called by [ReaderScreen] when a long-press fires on the page image.
     *
     * Maps the touch position from image-local pixel space to original-image pixel space,
     * performs a hit-test against the bbox list for [page], checks the favorited state, and
     * updates [menuState] to [AyatContextMenuState.Visible] on a hit or
     * [AyatContextMenuState.Hidden] when no ayat is found.
     *
     * @param page                Current Quran page number (1–604).
     * @param touchOffset         Touch position relative to the top-left of the Image composable
     *                            in rendered pixels.
     * @param renderedImageSize   Actual rendered pixel dimensions of the Image composable slot.
     * @param renderedImageOffset Top-left of the Image composable in root coordinates (pixels),
     *                            used for letterbox correction in portrait Fit mode.
     * @param screenPosition      Touch position in the outer Box's coordinate space (px), used to
     *                            position the popup. If null, [touchOffset] is used.
     *
     * Requirements: 3.1, 3.3, 4.1–4.6, 10.1
     */
    fun onLongPress(
        page: Int,
        touchOffset: Offset,
        renderParams: ImageRenderParams,
        screenPosition: Offset = touchOffset
    ) {
        // Map touch (screen px, content-area-relative) → original bbox coordinate space.
        // Inverse of overlay formula: origX = (screenX - offsetX) / scaleX
        val origX = (touchOffset.x - renderParams.offsetX) / renderParams.scaleX
        val origY = (touchOffset.y - renderParams.offsetY) / renderParams.scaleY

        val bboxes = bboxRepository.bboxesForPage(page)
        val hit = bboxes.firstOrNull { bbox ->
            origX >= bbox.x && origX < bbox.x + bbox.width &&
            origY >= bbox.y && origY < bbox.y + bbox.height
        }

        if (hit == null) {
            _menuState.value = AyatContextMenuState.Hidden
            return
        }

        // Collect all bboxes for the same ayat (may span multiple lines)
        val allBboxesForAyat = bboxes.filter { it.surat == hit.surat && it.ayat == hit.ayat }

        viewModelScope.launch {
            val favorited = try {
                favoritesRepository.isFavorited(hit.surat, hit.ayat)
            } catch (_: Exception) { false }
            _menuState.value = AyatContextMenuState.Visible(
                ayatRef          = AyatRef(hit.surat, hit.ayat),
                screenPosition   = screenPosition,
                isFavorited      = favorited,
                suratDisplayName = "Surat ${hit.surat}",
                selectedBboxes   = allBboxesForAyat
            )
        }
    }

    /** Legacy overload kept for tests; uses the old single-scale mapping. */
    fun onLongPress(
        page: Int,
        touchOffset: Offset,
        renderedImageSize: IntSize,
        renderedImageOffset: IntOffset,
        screenPosition: Offset = touchOffset
    ) {
        // Map to original-image pixel coordinates
        val originalPx = mapToOriginalImageSpace(touchOffset, renderedImageSize)

        // Hit-test
        val bboxes = bboxRepository.bboxesForPage(page)
        val hit = bboxes.firstOrNull { bbox ->
            originalPx.x >= bbox.x &&
            originalPx.x < bbox.x + bbox.width &&
            originalPx.y >= bbox.y &&
            originalPx.y < bbox.y + bbox.height
        }

        if (hit == null) {
            _menuState.value = AyatContextMenuState.Hidden
            return
        }

        // Collect all bboxes for the same ayat (may span multiple lines)
        val allBboxesForAyat = bboxes.filter { it.surat == hit.surat && it.ayat == hit.ayat }

        viewModelScope.launch {
            val favorited = try {
                favoritesRepository.isFavorited(hit.surat, hit.ayat)
            } catch (_: Exception) {
                false
            }
            _menuState.value = AyatContextMenuState.Visible(
                ayatRef          = AyatRef(hit.surat, hit.ayat),
                screenPosition   = screenPosition,
                isFavorited      = favorited,
                suratDisplayName = "Surat ${hit.surat}",
                selectedBboxes   = allBboxesForAyat
            )
        }
    }

    /**
     * Called when the Translation icon is tapped in [AyatContextMenu].
     * Dismisses the menu and invokes [onLoadTranslation] with the surat/ayat.
     *
     * Requirements: 6.1, 6.2
     */
    fun onTranslationAction(onLoadTranslation: (surat: Int, ayat: Int) -> Unit) {
        val visible = _menuState.value as? AyatContextMenuState.Visible ?: return
        _menuState.value = AyatContextMenuState.Hidden
        onLoadTranslation(visible.ayatRef.surat, visible.ayatRef.ayat)
    }

    /**
     * Called when the Favorite icon is tapped in [AyatContextMenu].
     * Dismisses the menu, toggles the favorite, and reports the result via [onResult].
     *
     * If already favorited: finds the entry by surat/ayat and deletes it.
     * If not favorited: adds a new favorite with the default name.
     *
     * Requirements: 7.1, 7.2, 7.3, 7.4, 7.5, 7.6
     */
    fun onFavoriteAction(onResult: (FavoriteActionResult) -> Unit) {
        val visible = _menuState.value as? AyatContextMenuState.Visible ?: return
        _menuState.value = AyatContextMenuState.Hidden
        val ref = visible.ayatRef

        viewModelScope.launch {
            val result = if (visible.isFavorited) {
                // Find and delete existing entry
                val entry = try { favoritesRepository.findBySuratAyat(ref.surat, ref.ayat) } catch (_: Exception) { null }
                if (entry != null) {
                    try {
                        favoritesRepository.delete(entry.id)
                        FavoriteActionResult.Removed
                    } catch (_: Exception) {
                        FavoriteActionResult.Error
                    }
                } else {
                    FavoriteActionResult.Error
                }
            } else {
                when (favoritesRepository.add(ref.surat, ref.ayat, name = null)) {
                    is FavoriteAddResult.Added       -> FavoriteActionResult.Added
                    else                             -> FavoriteActionResult.Error
                }
            }
            onResult(result)
        }
    }

    /**
     * Dismisses the context menu without performing any action.
     * Called on tap-outside, back-press, or page change.
     *
     * Requirements: 5.4, 5.5, 10.5
     */
    fun onDismiss() {
        _menuState.value = AyatContextMenuState.Hidden
    }

    // ── Coordinate mapping ────────────────────────────────────────────────────

    /**
     * Maps a touch position from rendered-image-local pixel space to original-image pixel space.
     *
     * Uses the scale factor derived from the ratio of the original image dimensions to the
     * rendered image slot dimensions. In portrait (ContentScale.Fit), the image is uniformly
     * scaled to fit the slot, which may introduce horizontal or vertical letterboxing. The
     * letterbox offsets are computed and subtracted before scaling.
     *
     * In landscape (ContentScale.FillWidth), the image fills the full width and there is no
     * horizontal letterboxing; only the X scale is used and both axes use the same factor.
     *
     * @param touchOffset         Touch position relative to the Image composable top-left (px).
     * @param renderedImageSize   Actual rendered pixel size of the Image composable slot.
     * @return                    Corresponding position in original-image pixel space.
     *
     * Requirements: 4.1, 4.2
     */
    internal fun mapToOriginalImageSpace(
        touchOffset: Offset,
        renderedImageSize: IntSize
    ): Offset {
        val renderedWidth  = renderedImageSize.width.toFloat()
        val renderedHeight = renderedImageSize.height.toFloat()

        if (renderedWidth <= 0f || renderedHeight <= 0f) return Offset.Zero

        // Scale factors for each axis
        val scaleX = ORIGINAL_IMAGE_WIDTH  / renderedWidth
        val scaleY = ORIGINAL_IMAGE_HEIGHT / renderedHeight

        // ContentScale.Fit: image is uniformly scaled by the smaller of the two scales.
        // The larger dimension will have letterbox padding.
        val fitScale = minOf(scaleX, scaleY)

        // Actual rendered image size in slot pixels (may be smaller than slot)
        val actualImageWidthPx  = ORIGINAL_IMAGE_WIDTH  / fitScale
        val actualImageHeightPx = ORIGINAL_IMAGE_HEIGHT / fitScale

        // Letterbox offsets (how far the actual image is inset from the slot top-left)
        val offsetX = (renderedWidth  - actualImageWidthPx)  / 2f
        val offsetY = (renderedHeight - actualImageHeightPx) / 2f

        // Map touch to original-image coordinates
        val origX = (touchOffset.x - offsetX) * fitScale
        val origY = (touchOffset.y - offsetY) * fitScale

        return Offset(origX, origY)
    }

    companion object {
        /** Original Mushaf PNG width in pixels (coordinate space of bbox.json). */
        const val ORIGINAL_IMAGE_WIDTH  = 1200f
        /** Original Mushaf PNG height in pixels (coordinate space of bbox.json). */
        const val ORIGINAL_IMAGE_HEIGHT = 1754f
    }
}
