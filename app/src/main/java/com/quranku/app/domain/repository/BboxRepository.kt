package com.quranku.app.domain.repository

import com.quranku.app.domain.model.AyatBbox

/**
 * Repository interface for loading and querying Quran page bounding-box data.
 *
 * Bounding-box data maps each ayat on each page to its pixel rectangle in the
 * original Mushaf PNG coordinate space. This is used for long-press hit-testing
 * in the reader to identify which ayat was pressed.
 *
 * The implementation loads `assets/files/bbox.json` lazily on first access and caches
 * the result in memory for the lifetime of the process.
 *
 * Requirements: 2.3, 2.4
 */
interface BboxRepository {

    /**
     * Returns all [AyatBbox] records for the given [page] number.
     *
     * @param page Quran page number (1–604).
     * @return List of bounding boxes for that page, or an empty list if:
     *   - [page] is outside the range 1–604 (Requirement 2.4)
     *   - The page has no bbox entries in the data
     *   - The bbox data could not be loaded (Requirement 1.2)
     *
     * The returned list preserves the original ordering from bbox.json.
     * For overlapping bboxes, the first match in the list is used for hit-testing.
     *
     * Requirements: 2.3, 2.4
     */
    fun bboxesForPage(page: Int): List<AyatBbox>
}
