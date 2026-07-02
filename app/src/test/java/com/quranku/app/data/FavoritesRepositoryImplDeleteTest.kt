package com.quranku.app.data

import com.quranku.app.data.room.FavoriteEntity
import com.quranku.app.data.room.FavoritesDao
import com.quranku.app.domain.model.FavoriteDeleteResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for [FavoritesRepositoryImpl.delete] method.
 *
 * Validates:
 * - Requirement 4.5: No-op (silent success) if favorite with id doesn't exist
 * - Requirement 4.6: Catch exceptions and return DatabaseError
 * - Requirement 4.2: Successfully deletes existing favorite and triggers list update
 */
class FavoritesRepositoryImplDeleteTest {

    private lateinit var dao: FavoritesDao
    private lateinit var repository: FavoritesRepositoryImpl

    @Before
    fun setup() {
        dao = mockk()
        repository = FavoritesRepositoryImpl(dao)
    }

    @Test
    fun `delete existing favorite returns Deleted and calls DAO deleteById`() = runBlocking {
        // Arrange
        val id = 1L
        coEvery { dao.deleteById(id) } returns Unit

        // Act
        val result = repository.delete(id)

        // Assert
        assert(result is FavoriteDeleteResult.Deleted)
        coVerify(exactly = 1) { dao.deleteById(id) }
    }

    @Test
    fun `delete non-existing favorite returns Deleted and calls DAO deleteById`() = runBlocking {
        // Arrange: DAO delete succeeds even if no rows affected (SQL no-op)
        val id = 999L
        coEvery { dao.deleteById(id) } returns Unit

        // Act
        val result = repository.delete(id)

        // Assert: Should return Deleted (silent success per Requirement 4.5)
        assert(result is FavoriteDeleteResult.Deleted)
        coVerify(exactly = 1) { dao.deleteById(id) }
    }

    @Test
    fun `delete with database error returns DatabaseError`() = runBlocking {
        // Arrange
        val id = 1L
        val exception = Exception("Database locked")
        coEvery { dao.deleteById(id) } throws exception

        // Act
        val result = repository.delete(id)

        // Assert: Should return DatabaseError (Requirement 4.6)
        assert(result is FavoriteDeleteResult.DatabaseError)
        coVerify(exactly = 1) { dao.deleteById(id) }
    }

    @Test
    fun `delete without pre-checking existence honors no-op semantics`() = runBlocking {
        // Arrange: Verify that delete does NOT query before deleting
        val id = 42L
        coEvery { dao.deleteById(id) } returns Unit

        // Act
        val result = repository.delete(id)

        // Assert: Deleted is returned, and only deleteById was called (no getById pre-check)
        assert(result is FavoriteDeleteResult.Deleted)
        coVerify(exactly = 1) { dao.deleteById(id) }
        // Verify getById was NOT called (no pre-check)
        coVerify(exactly = 0) { dao.getById(any()) }
    }
}
