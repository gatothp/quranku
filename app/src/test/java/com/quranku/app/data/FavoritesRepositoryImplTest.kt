package com.quranku.app.data

import com.quranku.app.data.room.FavoriteEntity
import com.quranku.app.data.room.FavoritesDao
import com.quranku.app.domain.model.FavoriteAddResult
import com.quranku.app.domain.model.FavoriteEntry
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for [FavoritesRepositoryImpl.add] method.
 *
 * Tests verify:
 * - Page validation (1–604 range) - Requirement 1.2, 1.3
 * - Name rules application - Requirement 5.2, 5.4, 5.5
 * - FavoriteEntity insertion and return value - Requirement 1.1–1.8
 * - Exception handling (DatabaseError) - Requirement 1.7
 *
 * Requirements: 1.1–1.8, 5.2, 5.4, 5.5
 */
class FavoritesRepositoryImplTest {

    private lateinit var dao: FavoritesDao
    private lateinit var repository: FavoritesRepositoryImpl

    @Before
    fun setup() {
        dao = mockk()
        repository = FavoritesRepositoryImpl(dao)
    }

    // ── Page Validation Tests ──────────────────────────────────────────────────

    @Test
    fun `add with page 1 succeeds`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 1, name = "Test")

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.page == 1)
        coVerify(exactly = 1) { dao.insert(any()) }
    }

    @Test
    fun `add with page 604 succeeds`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 604, name = "Test")

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.page == 604)
        coVerify(exactly = 1) { dao.insert(any()) }
    }

    @Test
    fun `add with page 300 succeeds`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 300, name = "Test")

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.page == 300)
        coVerify(exactly = 1) { dao.insert(any()) }
    }

    @Test
    fun `add with page 0 returns InvalidPage and does not call DAO`() = runBlocking {
        // Act
        val result = repository.add(page = 0, name = "Test")

        // Assert
        assert(result is FavoriteAddResult.InvalidPage)
        coVerify(exactly = 0) { dao.insert(any()) }
    }

    @Test
    fun `add with page -1 returns InvalidPage and does not call DAO`() = runBlocking {
        // Act
        val result = repository.add(page = -1, name = "Test")

        // Assert
        assert(result is FavoriteAddResult.InvalidPage)
        coVerify(exactly = 0) { dao.insert(any()) }
    }

    @Test
    fun `add with page -100 returns InvalidPage and does not call DAO`() = runBlocking {
        // Act
        val result = repository.add(page = -100, name = "Test")

        // Assert
        assert(result is FavoriteAddResult.InvalidPage)
        coVerify(exactly = 0) { dao.insert(any()) }
    }

    @Test
    fun `add with page 605 returns InvalidPage and does not call DAO`() = runBlocking {
        // Act
        val result = repository.add(page = 605, name = "Test")

        // Assert
        assert(result is FavoriteAddResult.InvalidPage)
        coVerify(exactly = 0) { dao.insert(any()) }
    }

    @Test
    fun `add with page 1000 returns InvalidPage and does not call DAO`() = runBlocking {
        // Act
        val result = repository.add(page = 1000, name = "Test")

        // Assert
        assert(result is FavoriteAddResult.InvalidPage)
        coVerify(exactly = 0) { dao.insert(any()) }
    }

    @Test
    fun `add with page Int.MAX_VALUE returns InvalidPage and does not call DAO`() = runBlocking {
        // Act
        val result = repository.add(page = Int.MAX_VALUE, name = "Test")

        // Assert
        assert(result is FavoriteAddResult.InvalidPage)
        coVerify(exactly = 0) { dao.insert(any()) }
    }

    @Test
    fun `add with page Int.MIN_VALUE returns InvalidPage and does not call DAO`() = runBlocking {
        // Act
        val result = repository.add(page = Int.MIN_VALUE, name = "Test")

        // Assert
        assert(result is FavoriteAddResult.InvalidPage)
        coVerify(exactly = 0) { dao.insert(any()) }
    }

    // ── Name Rules Tests ───────────────────────────────────────────────────────

    @Test
    fun `add with null name defaults to Page {page}`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 42, name = null)

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.name == "Page 42")
    }

    @Test
    fun `add with empty string defaults to Page {page}`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 42, name = "")

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.name == "Page 42")
    }

    @Test
    fun `add with whitespace-only string defaults to Page {page}`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 42, name = "   ")

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.name == "Page 42")
    }

    @Test
    fun `add with whitespace-only string with tabs and newlines defaults to Page {page}`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 42, name = "\t\n   \t")

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.name == "Page 42")
    }

    @Test
    fun `add with single character name stores it verbatim`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 42, name = "A")

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.name == "A")
    }

    @Test
    fun `add with name of exactly 50 characters stores it verbatim`() = runBlocking {
        // Arrange
        val name = "a".repeat(50)
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 42, name = name)

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.name == name)
    }

    @Test
    fun `add with name of 1–50 characters stores it verbatim`() = runBlocking {
        // Arrange
        val name = "My Favorite Page"
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 42, name = name)

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.name == name)
    }

    @Test
    fun `add with name exceeding 50 characters defaults to Page {page}`() = runBlocking {
        // Arrange
        val name = "a".repeat(51)
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 42, name = name)

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.name == "Page 42")
    }

    @Test
    fun `add with name exceeding 100 characters defaults to Page {page}`() = runBlocking {
        // Arrange
        val name = "a".repeat(100)
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 42, name = name)

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.name == "Page 42")
    }

    @Test
    fun `add trims leading and trailing whitespace before applying rules`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 42, name = "   Valid Name   ")

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.name == "Valid Name")
    }

    @Test
    fun `add with name containing only leading whitespace defaults after trim`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 42, name = "     ")

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.name == "Page 42")
    }

    @Test
    fun `add trims whitespace even for names > 50 chars before applying default`() = runBlocking {
        // Arrange
        val nameTrimmedTo51 = "a".repeat(51) + "   " // 54 chars before trim
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 42, name = nameTrimmedTo51)

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.name == "Page 42")
    }

    // ── Database Insertion Tests ───────────────────────────────────────────────

    @Test
    fun `add with valid page and name inserts entity into DAO`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 42, name = "Test Page")

        // Assert
        assert(result is FavoriteAddResult.Added)
        coVerify(exactly = 1) { dao.insert(match { it.page == 42 && it.name == "Test Page" }) }
    }

    @Test
    fun `add returns FavoriteAddResult.Added with correct entry`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 42, name = "Test Page")

        // Assert
        assert(result is FavoriteAddResult.Added)
        val entry = (result as FavoriteAddResult.Added).entry
        assert(entry.page == 42)
        assert(entry.name == "Test Page")
        assert(entry.id == 1)  // mock DAO returns 1
    }

    @Test
    fun `add sets createdAt timestamp on entity`() = runBlocking {
        // Arrange
        var capturedEntity: FavoriteEntity? = null
        coEvery { dao.insert(any()) }.invoke { call ->
            capturedEntity = call.invocation.args[0] as FavoriteEntity
            1L
        }
        val beforeTime = System.currentTimeMillis()

        // Act
        repository.add(page = 42, name = "Test")
        val afterTime = System.currentTimeMillis()

        // Assert
        assert(capturedEntity != null)
        assert(capturedEntity!!.createdAt >= beforeTime)
        assert(capturedEntity!!.createdAt <= afterTime)
    }

    @Test
    fun `add allows duplicate page numbers - each add creates new entry`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } returns 1L andThen 2L

        // Act
        val result1 = repository.add(page = 42, name = "First")
        val result2 = repository.add(page = 42, name = "Second")

        // Assert
        assert(result1 is FavoriteAddResult.Added)
        assert(result2 is FavoriteAddResult.Added)
        val entry1 = (result1 as FavoriteAddResult.Added).entry
        val entry2 = (result2 as FavoriteAddResult.Added).entry
        assert(entry1.page == 42)
        assert(entry2.page == 42)
        assert(entry1.id != entry2.id)
        coVerify(exactly = 2) { dao.insert(any()) }
    }

    @Test
    fun `add allows unlimited entries - no application-level cap`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } answers { call -> call.invocation.args[0].let { 1L } }
        var insertCount = 0L
        coEvery { dao.insert(any()) } answers { insertCount++; insertCount }

        // Act & Assert: Add 100 favorites with different pages
        repeat(100) { i ->
            val result = repository.add(page = (i % 604) + 1, name = "Favorite $i")
            assert(result is FavoriteAddResult.Added)
        }
        coVerify(exactly = 100) { dao.insert(any()) }
    }

    // ── Exception Handling Tests ───────────────────────────────────────────────

    @Test
    fun `add returns DatabaseError when DAO insert throws exception`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } throws Exception("Database error")

        // Act
        val result = repository.add(page = 42, name = "Test")

        // Assert
        assert(result is FavoriteAddResult.DatabaseError)
    }

    @Test
    fun `add returns DatabaseError and does not crash on DAO exception`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } throws RuntimeException("Database locked")

        // Act
        val result = repository.add(page = 42, name = "Test")

        // Assert
        assert(result is FavoriteAddResult.DatabaseError)
        coVerify(exactly = 1) { dao.insert(any()) }
    }

    // ── Edge Cases ─────────────────────────────────────────────────────────────

    @Test
    fun `add with page 1 and name 50 chars succeeds`() = runBlocking {
        // Arrange
        val name = "a".repeat(50)
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 1, name = name)

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.page == 1)
        assert((result as FavoriteAddResult.Added).entry.name == name)
    }

    @Test
    fun `add with page 604 and default name succeeds`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 604, name = null)

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.page == 604)
        assert((result as FavoriteAddResult.Added).entry.name == "Page 604")
    }

    @Test
    fun `add with special characters in name preserves them if <= 50 chars`() = runBlocking {
        // Arrange
        val name = "جزء 42 - Part Two #2"
        coEvery { dao.insert(any()) } returns 1L

        // Act
        val result = repository.add(page = 42, name = name)

        // Assert
        assert(result is FavoriteAddResult.Added)
        assert((result as FavoriteAddResult.Added).entry.name == name)
    }

    @Test
    fun `multiple sequential adds produce unique IDs`() = runBlocking {
        // Arrange
        coEvery { dao.insert(any()) } returns 1L andThen 2L andThen 3L

        // Act
        val result1 = repository.add(page = 10, name = "A")
        val result2 = repository.add(page = 20, name = "B")
        val result3 = repository.add(page = 30, name = "C")

        // Assert
        val id1 = (result1 as FavoriteAddResult.Added).entry.id
        val id2 = (result2 as FavoriteAddResult.Added).entry.id
        val id3 = (result3 as FavoriteAddResult.Added).entry.id
        assert(id1 == 1L)
        assert(id2 == 2L)
        assert(id3 == 3L)
    }
}
