package com.quranku.app.domain.repository

import com.quranku.app.domain.model.PageImage

/**
 * Resolves the asset path for a Quran page under the active Mushaf edition and loads the PNG.
 *
 * Path format: `files/mushaf/{edition}/juz-{NN}/{page}.png`
 * where `NN` is the zero-padded juz folder number (01..30) that contains [page],
 * derived via [QuranIndexRepository.juzFolderForPage].
 *
 * Separation of concerns:
 * - [resolvePath] is **pure** (no I/O); it produces the path string or fails for out-of-range pages.
 * - [loadPage] performs I/O and returns the decoded [PageImage] bitmap on success.
 * - [availableEditions] lists subfolders under `files/mushaf/` to enumerate installed editions.
 *
 * Requirements: 1.2, 7.1, 7.2, 7.5, 7.6, 9.1
 */
interface PageImageRepository {

    /**
     * Produces the asset path `files/mushaf/{edition}/juz-{NN}/{page}.png` for the given
     * [edition] and [page] number. The juz folder `NN` is the zero-padded folder number
     * (01..30) whose page range contains [page].
     *
     * Returns [Result.failure] when [page] is not in 1..604 (Requirement 7.5) or when the
     * juz folder cannot be resolved.
     *
     * This function is **pure** — it performs no I/O and may be called from any thread.
     *
     * Requirements: 1.2, 7.1, 7.2
     */
    fun resolvePath(edition: String, page: Int): Result<String>

    /**
     * Loads the PNG page image for [page] in [edition] from the bundled assets and returns a
     * [PageImage] containing the decoded [androidx.compose.ui.graphics.ImageBitmap].
     *
     * Returns [Result.failure] when:
     * - [page] is out of 1..604 (Requirement 7.5)
     * - the resolved path does not exist in the assets (Requirement 7.6)
     * - the PNG file cannot be decoded
     *
     * Requirements: 1.2, 7.2, 7.6
     */
    suspend fun loadPage(edition: String, page: Int): Result<PageImage>

    /**
     * Returns the list of Mushaf edition identifiers available for selection.
     * The set is determined by the names of the subfolders present under `files/mushaf/`
     * in the bundled assets (Requirement 9.1).
     *
     * Returns an empty list when no subfolders are found (e.g. in a stripped build).
     *
     * Requirement: 9.1
     */
    suspend fun availableEditions(): List<String>
}
