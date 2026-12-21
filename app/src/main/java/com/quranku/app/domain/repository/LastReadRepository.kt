package com.quranku.app.domain.repository

import com.quranku.app.domain.model.LastReadEntry
import kotlinx.coroutines.flow.Flow

/**
 * Repository for tracking the last-read pages.
 *
 * Stores up to [MAX_ENTRIES] recent pages, ordered by most-recent first.
 * Consecutive saves of the same page are ignored (no duplicate consecutive entries).
 *
 * When more than [MAX_ENTRIES] rows exist the oldest entry is automatically deleted.
 */
interface LastReadRepository {

    /**
     * Reactive stream of up to [MAX_ENTRIES] recent last-read pages, most-recent first.
     * Emits a new list whenever the underlying data changes.
     */
    fun list(): Flow<List<LastReadEntry>>

    /**
     * Records [page] as the last-read page.
     *
     * - If [page] matches the most-recently saved page, no new record is written (no-op).
     * - Deletes the entry for [page - 1] if present (prevents consecutive pages accumulating).
     * - Otherwise inserts a new row with the current timestamp.
     * - Trims the table to at most [MAX_ENTRIES] rows (oldest deleted first).
     */
    suspend fun save(page: Int)

    companion object {
        /** Maximum number of last-read entries stored. */
        const val MAX_ENTRIES = 10
    }
}
