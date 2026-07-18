package com.quranku.app.data

import com.quranku.app.data.room.LastReadDao
import com.quranku.app.data.room.LastReadEntity
import com.quranku.app.data.room.toDomain
import com.quranku.app.domain.model.LastReadEntry
import com.quranku.app.domain.repository.LastReadRepository
import com.quranku.app.domain.repository.LastReadRepository.Companion.MAX_ENTRIES
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Room-backed implementation of [LastReadRepository].
 *
 * Behaviour:
 * 1. [save] is a no-op when [page] equals the most-recently saved page.
 * 2. If [page] exists elsewhere in the list (older entry), delete it first.
 * 3. Insert a new row with the current timestamp (moves page to most-recent).
 * 4. Trim to at most [MAX_ENTRIES] rows by deleting the oldest entry if needed.
 * 5. [list] exposes a reactive Flow ordered by most-recent first.
 */
class LastReadRepositoryImpl(
    private val dao: LastReadDao
) : LastReadRepository {

    override fun list(): Flow<List<LastReadEntry>> =
        dao.observeAll().map { entities -> entities.map { it.toDomain() } }

    override suspend fun save(page: Int) {
        // No-op for consecutive same-page saves (avoid duplicate timestamps)
        val mostRecent = dao.getMostRecent()
        if (mostRecent != null && mostRecent.pageNumber == page) return

        // Delete any older entry with the same page number to avoid duplicates
        dao.deleteByPage(page)

        // Insert new entry with current timestamp (becomes most-recent)
        dao.insert(LastReadEntity(pageNumber = page))

        // Prune oldest entry if over the limit
        if (dao.count() > MAX_ENTRIES) {
            dao.deleteOldest()
        }
    }
}
