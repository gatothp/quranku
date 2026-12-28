package com.quranku.app.data

import com.quranku.app.data.room.FavoriteEntity
import com.quranku.app.data.room.FavoritesDao
import com.quranku.app.domain.model.FavoriteAddResult
import com.quranku.app.domain.model.FavoriteDeleteResult
import com.quranku.app.domain.model.FavoriteRenameResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for [FavoritesRepositoryImpl], backed by an in-memory [FakeFavoritesDao]
 * (no mocking framework / Room runtime needed).
 *
 * Covers:
 * - Surat/ayat validation on [FavoritesRepositoryImpl.add] (1–114 / >=1)
 * - Name rules (trim, empty/whitespace default, 1–50 chars verbatim, >50 chars default)
 * - delete() and rename() outcomes, including the not-found and database-error paths
 */
class FavoritesRepositoryImplTest {

    /** In-memory fake DAO — no Room, no mocking framework needed. */
    private class FakeFavoritesDao : FavoritesDao {
        val entities = mutableListOf<FavoriteEntity>()
        private var nextId = 1L
        private val flow = MutableStateFlow<List<FavoriteEntity>>(emptyList())

        /** When true, every mutating call throws to exercise the DatabaseError paths. */
        var throwOnMutate = false

        override fun observeAll(): Flow<List<FavoriteEntity>> = flow

        override suspend fun insert(entity: FavoriteEntity): Long {
            if (throwOnMutate) throw RuntimeException("Database error")
            val saved = entity.copy(id = nextId++)
            entities.add(saved)
            flow.value = entities.toList()
            return saved.id
        }

        override suspend fun deleteById(id: Long) {
            if (throwOnMutate) throw RuntimeException("Database error")
            entities.removeAll { it.id == id }
            flow.value = entities.toList()
        }

        override suspend fun updateName(id: Long, name: String) {
            if (throwOnMutate) throw RuntimeException("Database error")
            val index = entities.indexOfFirst { it.id == id }
            if (index >= 0) {
                entities[index] = entities[index].copy(name = name)
                flow.value = entities.toList()
            }
        }

        override suspend fun getById(id: Long): FavoriteEntity? =
            entities.firstOrNull { it.id == id }

        override suspend fun isFavorited(surat: Int, ayat: Int): Boolean =
            entities.any { it.surat == surat && it.ayat == ayat }

        override suspend fun findBySuratAyat(surat: Int, ayat: Int): FavoriteEntity? =
            entities.firstOrNull { it.surat == surat && it.ayat == ayat }
    }

    private lateinit var dao: FakeFavoritesDao
    private lateinit var repository: FavoritesRepositoryImpl

    @Before
    fun setup() {
        dao = FakeFavoritesDao()
        repository = FavoritesRepositoryImpl(dao)
    }

    // ── Surat/ayat validation ───────────────────────────────────────────────

    @Test
    fun `add with surat 1 succeeds`() = runTest {
        val result = repository.add(surat = 1, ayat = 1, name = "Test")
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.surat == 1)
    }

    @Test
    fun `add with surat 114 succeeds`() = runTest {
        val result = repository.add(surat = 114, ayat = 1, name = "Test")
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.surat == 114)
    }

    @Test
    fun `add with surat 0 returns InvalidAyat and does not call DAO`() = runTest {
        val result = repository.add(surat = 0, ayat = 1, name = "Test")
        assert(result is FavoriteAddResult.InvalidAyat)
        assert(dao.entities.isEmpty())
    }

    @Test
    fun `add with surat 115 returns InvalidAyat and does not call DAO`() = runTest {
        val result = repository.add(surat = 115, ayat = 1, name = "Test")
        assert(result is FavoriteAddResult.InvalidAyat)
        assert(dao.entities.isEmpty())
    }

    @Test
    fun `add with ayat 0 returns InvalidAyat and does not call DAO`() = runTest {
        val result = repository.add(surat = 1, ayat = 0, name = "Test")
        assert(result is FavoriteAddResult.InvalidAyat)
        assert(dao.entities.isEmpty())
    }

    @Test
    fun `add with negative ayat returns InvalidAyat and does not call DAO`() = runTest {
        val result = repository.add(surat = 1, ayat = -1, name = "Test")
        assert(result is FavoriteAddResult.InvalidAyat)
        assert(dao.entities.isEmpty())
    }

    // ── Name rules ──────────────────────────────────────────────────────────

    @Test
    fun `add with null name defaults to surat-ayat name`() = runTest {
        val result = repository.add(surat = 2, ayat = 42, name = null)
        assert((result as FavoriteAddResult.Added).entry.name == "2:42")
    }

    @Test
    fun `add with empty string defaults to surat-ayat name`() = runTest {
        val result = repository.add(surat = 2, ayat = 42, name = "")
        assert((result as FavoriteAddResult.Added).entry.name == "2:42")
    }

    @Test
    fun `add with whitespace-only string defaults to surat-ayat name`() = runTest {
        val result = repository.add(surat = 2, ayat = 42, name = "   ")
        assert((result as FavoriteAddResult.Added).entry.name == "2:42")
    }

    @Test
    fun `add with name of exactly 50 characters stores it verbatim`() = runTest {
        val name = "a".repeat(50)
        val result = repository.add(surat = 2, ayat = 42, name = name)
        assert((result as FavoriteAddResult.Added).entry.name == name)
    }

    @Test
    fun `add with name exceeding 50 characters defaults to surat-ayat name`() = runTest {
        val name = "a".repeat(51)
        val result = repository.add(surat = 2, ayat = 42, name = name)
        assert((result as FavoriteAddResult.Added).entry.name == "2:42")
    }

    @Test
    fun `add trims leading and trailing whitespace before applying rules`() = runTest {
        val result = repository.add(surat = 2, ayat = 42, name = "   Valid Name   ")
        assert((result as FavoriteAddResult.Added).entry.name == "Valid Name")
    }

    // ── Insertion / duplicates ─────────────────────────────────────────────

    @Test
    fun `add allows duplicate surat-ayat - each add creates a new entry`() = runTest {
        val result1 = repository.add(surat = 2, ayat = 42, name = "First")
        val result2 = repository.add(surat = 2, ayat = 42, name = "Second")
        val id1 = (result1 as FavoriteAddResult.Added).entry.id
        val id2 = (result2 as FavoriteAddResult.Added).entry.id
        assert(id1 != id2)
        assert(dao.entities.size == 2)
    }

    @Test
    fun `add returns DatabaseError when DAO insert throws`() = runTest {
        dao.throwOnMutate = true
        val result = repository.add(surat = 2, ayat = 42, name = "Test")
        assert(result is FavoriteAddResult.DatabaseError)
    }

    // ── delete ──────────────────────────────────────────────────────────────

    @Test
    fun `delete removes an existing entry`() = runTest {
        val added = (repository.add(surat = 2, ayat = 42, name = "Test") as FavoriteAddResult.Added).entry
        val result = repository.delete(added.id)
        assert(result is FavoriteDeleteResult.Deleted)
        assert(dao.entities.isEmpty())
    }

    @Test
    fun `delete is a no-op success for an unknown id`() = runTest {
        val result = repository.delete(999L)
        assert(result is FavoriteDeleteResult.Deleted)
    }

    @Test
    fun `delete returns DatabaseError when DAO throws`() = runTest {
        dao.throwOnMutate = true
        val result = repository.delete(1L)
        assert(result is FavoriteDeleteResult.DatabaseError)
    }

    // ── rename ──────────────────────────────────────────────────────────────

    @Test
    fun `rename stores a valid new name verbatim`() = runTest {
        val added = (repository.add(surat = 2, ayat = 42, name = "Old") as FavoriteAddResult.Added).entry
        val result = repository.rename(added.id, "New Name")
        assert(result is FavoriteRenameResult.Renamed)
        assert((result as FavoriteRenameResult.Renamed).entry.name == "New Name")
        assert(dao.entities.first { it.id == added.id }.name == "New Name")
    }

    @Test
    fun `rename with a name over 50 chars returns TooLong and keeps the previous name`() = runTest {
        val added = (repository.add(surat = 2, ayat = 42, name = "Old") as FavoriteAddResult.Added).entry
        val result = repository.rename(added.id, "a".repeat(51))
        assert(result is FavoriteRenameResult.TooLong)
        assert(dao.entities.first { it.id == added.id }.name == "Old")
    }

    @Test
    fun `rename with empty name resets to the default surat-ayat name`() = runTest {
        val added = (repository.add(surat = 2, ayat = 42, name = "Old") as FavoriteAddResult.Added).entry
        val result = repository.rename(added.id, "")
        assert((result as FavoriteRenameResult.Renamed).entry.name == "2:42")
    }

    @Test
    fun `rename returns DatabaseError when DAO throws`() = runTest {
        val added = (repository.add(surat = 2, ayat = 42, name = "Old") as FavoriteAddResult.Added).entry
        dao.throwOnMutate = true
        val result = repository.rename(added.id, "New")
        assert(result is FavoriteRenameResult.DatabaseError)
    }

    // ── isFavorited / findBySuratAyat ───────────────────────────────────────

    @Test
    fun `isFavorited returns true only for a saved surat-ayat pair`() = runTest {
        repository.add(surat = 2, ayat = 42, name = "Test")
        assert(repository.isFavorited(2, 42))
        assert(!repository.isFavorited(3, 1))
    }

    @Test
    fun `findBySuratAyat returns the matching entry or null`() = runTest {
        repository.add(surat = 2, ayat = 42, name = "Test")
        assert(repository.findBySuratAyat(2, 42)?.name == "Test")
        assert(repository.findBySuratAyat(3, 1) == null)
    }
}
