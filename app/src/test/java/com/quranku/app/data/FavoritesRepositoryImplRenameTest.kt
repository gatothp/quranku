package com.quranku.app.data

import com.quranku.app.data.room.FavoriteEntity
import com.quranku.app.data.room.FavoritesDao
import com.quranku.app.domain.model.FavoriteRenameResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for [FavoritesRepositoryImpl.rename] method.
 *
 * Tests verify:
 * - Requirement 5.2: Trimmed name rules applied (empty → default, 1–50 → verbatim, >50 → TooLong)
 * - Requirement 5.3: Successful rename returns Renamed with updated entry
 * - Requirement 5.4: Empty/whitespace defaults to "Page {page}"
 * - Requirement 5.5: Names > 50 chars return TooLong and retain previous name
 * - Requirement 5.7: Catch exceptions and return DatabaseError
 * - Task 6: Validates existence via dao.getById(id), applies name rules, updates via dao.updateName()
 *
 * Requirements: 5.2–5.5, 5.7
 */
class FavoritesRepositoryImplRenameTest {

    private lateinit var dao: FavoritesDao
    private lateinit var repository: FavoritesRepositoryImpl

    @Before
    fun setup() {
        dao = mockk()
        repository = FavoritesRepositoryImpl(dao)
    }

    // ── Successful Rename Tests ────────────────────────────────────────────────

    @Test
    fun `rename with valid 1-50 char name succeeds and updates database`() = runBlocking {
        // Arrange
        val id = 1L
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old Name", createdAt = 12345L)
        val newName = "New Name"
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, newName) } returns Unit

        // Act
        val result = repository.rename(id, newName)

        // Assert
        assert(result is FavoriteFavoriteRenameResult.Renamed)
        val renamed = result as FavoriteFavoriteRenameResult.Renamed
        assert(renamed.entry.name == "New Name")
        assert(renamed.entry.page == 42)
        coVerify(exactly = 1) { dao.getById(id) }
        coVerify(exactly = 1) { dao.updateName(id, "New Name") }
    }

    @Test
    fun `rename with name exactly 50 characters succeeds`() = runBlocking {
        // Arrange
        val id = 1L
        val name50Chars = "a".repeat(50)
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, name50Chars) } returns Unit

        // Act
        val result = repository.rename(id, name50Chars)

        // Assert
        assert(result is FavoriteFavoriteRenameResult.Renamed)
        val renamed = result as FavoriteFavoriteRenameResult.Renamed
        assert(renamed.entry.name == name50Chars)
        coVerify(exactly = 1) { dao.updateName(id, name50Chars) }
    }

    @Test
    fun `rename with single character succeeds`() = runBlocking {
        // Arrange
        val id = 1L
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, "A") } returns Unit

        // Act
        val result = repository.rename(id, "A")

        // Assert
        assert(result is FavoriteRenameResult.Renamed)
        val renamed = result as FavoriteRenameResult.Renamed
        assert(renamed.entry.name == "A")
        coVerify(exactly = 1) { dao.updateName(id, "A") }
    }

    @Test
    fun `rename with special characters succeeds if within 50 chars`() = runBlocking {
        // Arrange
        val id = 1L
        val specialName = "جزء 42 - Part #2"
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, specialName) } returns Unit

        // Act
        val result = repository.rename(id, specialName)

        // Assert
        assert(result is FavoriteRenameResult.Renamed)
        val renamed = result as FavoriteRenameResult.Renamed
        assert(renamed.entry.name == specialName)
        coVerify(exactly = 1) { dao.updateName(id, specialName) }
    }

    // ── Empty/Whitespace Tests (Default to "Page {page}") ─────────────────────

    @Test
    fun `rename with null name defaults to Page {page}`() = runBlocking {
        // Arrange
        val id = 1L
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old Name", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, "Page 42") } returns Unit

        // Act
        val result = repository.rename(id, null)

        // Assert
        assert(result is FavoriteRenameResult.Renamed)
        val renamed = result as FavoriteRenameResult.Renamed
        assert(renamed.entry.name == "Page 42")
        coVerify(exactly = 1) { dao.updateName(id, "Page 42") }
    }

    @Test
    fun `rename with empty string defaults to Page {page}`() = runBlocking {
        // Arrange
        val id = 1L
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old Name", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, "Page 42") } returns Unit

        // Act
        val result = repository.rename(id, "")

        // Assert
        assert(result is FavoriteRenameResult.Renamed)
        val renamed = result as FavoriteRenameResult.Renamed
        assert(renamed.entry.name == "Page 42")
        coVerify(exactly = 1) { dao.updateName(id, "Page 42") }
    }

    @Test
    fun `rename with spaces-only string defaults to Page {page}`() = runBlocking {
        // Arrange
        val id = 1L
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old Name", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, "Page 42") } returns Unit

        // Act
        val result = repository.rename(id, "     ")

        // Assert
        assert(result is FavoriteRenameResult.Renamed)
        val renamed = result as FavoriteRenameResult.Renamed
        assert(renamed.entry.name == "Page 42")
        coVerify(exactly = 1) { dao.updateName(id, "Page 42") }
    }

    @Test
    fun `rename with tabs and newlines defaults to Page {page}`() = runBlocking {
        // Arrange
        val id = 1L
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old Name", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, "Page 42") } returns Unit

        // Act
        val result = repository.rename(id, "\t\n  \t")

        // Assert
        assert(result is FavoriteRenameResult.Renamed)
        val renamed = result as FavoriteRenameResult.Renamed
        assert(renamed.entry.name == "Page 42")
        coVerify(exactly = 1) { dao.updateName(id, "Page 42") }
    }

    // ── Name Trimming Tests ────────────────────────────────────────────────────

    @Test
    fun `rename trims leading and trailing whitespace before applying rules`() = runBlocking {
        // Arrange
        val id = 1L
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, "Valid Name") } returns Unit

        // Act
        val result = repository.rename(id, "   Valid Name   ")

        // Assert
        assert(result is FavoriteRenameResult.Renamed)
        val renamed = result as FavoriteRenameResult.Renamed
        assert(renamed.entry.name == "Valid Name")
        coVerify(exactly = 1) { dao.updateName(id, "Valid Name") }
    }

    @Test
    fun `rename trims all types of whitespace correctly`() = runBlocking {
        // Arrange
        val id = 1L
        val existingEntry = FavoriteEntity(id = id, page = 99, name = "Old", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, "Trimmed") } returns Unit

        // Act
        val result = repository.rename(id, "\t  Trimmed  \n")

        // Assert
        assert(result is FavoriteRenameResult.Renamed)
        val renamed = result as FavoriteRenameResult.Renamed
        assert(renamed.entry.name == "Trimmed")
        coVerify(exactly = 1) { dao.updateName(id, "Trimmed") }
    }

    // ── Name Too Long Tests (>50 chars) ────────────────────────────────────────

    @Test
    fun `rename with name 51 characters returns TooLong`() = runBlocking {
        // Arrange
        val id = 1L
        val name51Chars = "a".repeat(51)
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old Name", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry

        // Act
        val result = repository.rename(id, name51Chars)

        // Assert
        assert(result is FavoriteRenameResult.TooLong)
        // Verify updateName was NOT called (previous name retained)
        coVerify(exactly = 0) { dao.updateName(any(), any()) }
    }

    @Test
    fun `rename with name 100 characters returns TooLong`() = runBlocking {
        // Arrange
        val id = 1L
        val name100Chars = "b".repeat(100)
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old Name", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry

        // Act
        val result = repository.rename(id, name100Chars)

        // Assert
        assert(result is FavoriteRenameResult.TooLong)
        coVerify(exactly = 0) { dao.updateName(any(), any()) }
    }

    @Test
    fun `rename with very long name returns TooLong`() = runBlocking {
        // Arrange
        val id = 1L
        val veryLongName = "x".repeat(1000)
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old Name", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry

        // Act
        val result = repository.rename(id, veryLongName)

        // Assert
        assert(result is FavoriteRenameResult.TooLong)
        coVerify(exactly = 0) { dao.updateName(any(), any()) }
    }

    @Test
    fun `rename with name exceeding 50 chars after trimming returns TooLong`() = runBlocking {
        // Arrange
        val id = 1L
        val nameWithWhitespace = "a".repeat(51) + "   "  // 54 chars total, 51 after trim
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old Name", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry

        // Act
        val result = repository.rename(id, nameWithWhitespace)

        // Assert
        assert(result is FavoriteRenameResult.TooLong)
        coVerify(exactly = 0) { dao.updateName(any(), any()) }
    }

    @Test
    fun `rename with TooLong result does NOT update database`() = runBlocking {
        // Arrange
        val id = 1L
        val name51Chars = "a".repeat(51)
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Original Name", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry

        // Act
        val result = repository.rename(id, name51Chars)

        // Assert
        assert(result is FavoriteRenameResult.TooLong)
        // Verify getById was called to fetch existing entry
        coVerify(exactly = 1) { dao.getById(id) }
        // Verify updateName was NOT called (previous name retained unchanged)
        coVerify(exactly = 0) { dao.updateName(any(), any()) }
    }

    // ── Non-Existent Entry Tests ───────────────────────────────────────────────

    @Test
    fun `rename with non-existent id returns Renamed with default placeholder entry`() = runBlocking {
        // Arrange
        val id = 999L
        coEvery { dao.getById(id) } returns null

        // Act
        val result = repository.rename(id, "New Name")

        // Assert
        assert(result is FavoriteRenameResult.Renamed)
        val renamed = result as FavoriteRenameResult.Renamed
        // Per implementation, returns placeholder entry with page=0, name=""
        assert(renamed.entry.page == 0)
        assert(renamed.entry.name == "")
        // Verify updateName was NOT called (entry doesn't exist)
        coVerify(exactly = 0) { dao.updateName(any(), any()) }
    }

    @Test
    fun `rename with non-existent id does not call updateName`() = runBlocking {
        // Arrange
        val id = 999L
        coEvery { dao.getById(id) } returns null

        // Act
        val result = repository.rename(id, "New Name")

        // Assert
        coVerify(exactly = 1) { dao.getById(id) }
        coVerify(exactly = 0) { dao.updateName(any(), any()) }
    }

    // ── Database Error Tests ───────────────────────────────────────────────────

    @Test
    fun `rename returns DatabaseError when getById throws exception`() = runBlocking {
        // Arrange
        val id = 1L
        coEvery { dao.getById(id) } throws Exception("Database error")

        // Act
        val result = repository.rename(id, "New Name")

        // Assert
        assert(result is FavoriteRenameResult.DatabaseError)
        // Verify updateName was not called
        coVerify(exactly = 0) { dao.updateName(any(), any()) }
    }

    @Test
    fun `rename returns DatabaseError when updateName throws exception`() = runBlocking {
        // Arrange
        val id = 1L
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old Name", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, any()) } throws Exception("Database locked")

        // Act
        val result = repository.rename(id, "New Name")

        // Assert
        assert(result is FavoriteRenameResult.DatabaseError)
        coVerify(exactly = 1) { dao.updateName(id, "New Name") }
    }

    @Test
    fun `rename returns DatabaseError and does not crash on DAO exception`() = runBlocking {
        // Arrange
        val id = 1L
        coEvery { dao.getById(id) } throws RuntimeException("Database connection lost")

        // Act
        val result = repository.rename(id, "New Name")

        // Assert
        assert(result is FavoriteRenameResult.DatabaseError)
    }

    // ── Page Extraction Tests ──────────────────────────────────────────────────

    @Test
    fun `rename extracts page number correctly from existing entry`() = runBlocking {
        // Arrange
        val id = 1L
        val existingEntry = FavoriteEntity(id = id, page = 123, name = "Old", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, "Page 123") } returns Unit

        // Act: Rename with empty string to trigger default name rule
        val result = repository.rename(id, "")

        // Assert: Verify the default name uses the correct page from existing entry
        assert(result is FavoriteRenameResult.Renamed)
        val renamed = result as FavoriteRenameResult.Renamed
        assert(renamed.entry.name == "Page 123")
        assert(renamed.entry.page == 123)
    }

    @Test
    fun `rename preserves page number after successful rename`() = runBlocking {
        // Arrange
        val id = 1L
        val originalPage = 604
        val existingEntry = FavoriteEntity(id = id, page = originalPage, name = "Old", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, "New Name") } returns Unit

        // Act
        val result = repository.rename(id, "New Name")

        // Assert
        assert(result is FavoriteRenameResult.Renamed)
        val renamed = result as FavoriteRenameResult.Renamed
        assert(renamed.entry.page == originalPage)
        assert(renamed.entry.name == "New Name")
    }

    // ── Entry Mutation Tests ───────────────────────────────────────────────────

    @Test
    fun `rename returns updated entry with new name`() = runBlocking {
        // Arrange
        val id = 1L
        val newName = "Updated Name"
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old Name", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, newName) } returns Unit

        // Act
        val result = repository.rename(id, newName)

        // Assert
        assert(result is FavoriteRenameResult.Renamed)
        val renamed = result as FavoriteRenameResult.Renamed
        assert(renamed.entry.id == id)
        assert(renamed.entry.page == 42)
        assert(renamed.entry.name == newName)
    }

    @Test
    fun `rename preserves other fields from existing entry`() = runBlocking {
        // Arrange
        val id = 5L
        val originalCreatedAt = 999999L
        val existingEntry = FavoriteEntity(id = id, page = 100, name = "Old", createdAt = originalCreatedAt)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, "New") } returns Unit

        // Act
        val result = repository.rename(id, "New")

        // Assert
        assert(result is FavoriteRenameResult.Renamed)
        val renamed = result as FavoriteRenameResult.Renamed
        assert(renamed.entry.id == id)
        assert(renamed.entry.createdAt == originalCreatedAt)
        assert(renamed.entry.page == 100)
    }

    // ── Edge Cases ─────────────────────────────────────────────────────────────

    @Test
    fun `rename on page 1 with default name succeeds`() = runBlocking {
        // Arrange
        val id = 1L
        val existingEntry = FavoriteEntity(id = id, page = 1, name = "Old", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, "Page 1") } returns Unit

        // Act
        val result = repository.rename(id, null)

        // Assert
        assert(result is FavoriteRenameResult.Renamed)
        val renamed = result as FavoriteRenameResult.Renamed
        assert(renamed.entry.name == "Page 1")
    }

    @Test
    fun `rename on page 604 with default name succeeds`() = runBlocking {
        // Arrange
        val id = 1L
        val existingEntry = FavoriteEntity(id = id, page = 604, name = "Old", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, "Page 604") } returns Unit

        // Act
        val result = repository.rename(id, null)

        // Assert
        assert(result is FavoriteRenameResult.Renamed)
        val renamed = result as FavoriteRenameResult.Renamed
        assert(renamed.entry.name == "Page 604")
    }

    @Test
    fun `rename with maximum valid id succeeds`() = runBlocking {
        // Arrange
        val id = Long.MAX_VALUE
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, "New") } returns Unit

        // Act
        val result = repository.rename(id, "New")

        // Assert
        assert(result is FavoriteRenameResult.Renamed)
        coVerify(exactly = 1) { dao.updateName(id, "New") }
    }

    @Test
    fun `rename multiple times updates each time correctly`() = runBlocking {
        // Arrange
        val id = 1L
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Initial", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, any()) } returns Unit

        // Act: Rename multiple times
        val result1 = repository.rename(id, "First Update")
        val result2 = repository.rename(id, "Second Update")
        val result3 = repository.rename(id, "Third Update")

        // Assert
        assert(result1 is FavoriteRenameResult.Renamed)
        assert(result2 is FavoriteRenameResult.Renamed)
        assert(result3 is FavoriteRenameResult.Renamed)
        coVerify(exactly = 3) { dao.getById(id) }
        coVerify(exactly = 1) { dao.updateName(id, "First Update") }
        coVerify(exactly = 1) { dao.updateName(id, "Second Update") }
        coVerify(exactly = 1) { dao.updateName(id, "Third Update") }
    }

    @Test
    fun `rename only calls getById and updateName, no other DAO methods`() = runBlocking {
        // Arrange
        val id = 1L
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, "New") } returns Unit

        // Act
        repository.rename(id, "New")

        // Assert: Verify only getById and updateName were called
        coVerify(exactly = 1) { dao.getById(id) }
        coVerify(exactly = 1) { dao.updateName(id, "New") }
        // Verify other DAO methods were not called
        coVerify(exactly = 0) { dao.insert(any()) }
        coVerify(exactly = 0) { dao.deleteById(any()) }
        coVerify(exactly = 0) { dao.observeAll() }
    }

    @Test
    fun `rename with special unicode characters within 50 chars succeeds`() = runBlocking {
        // Arrange
        val id = 1L
        val unicodeName = "🌙 Ayat 42 - الرحمن"
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, unicodeName) } returns Unit

        // Act
        val result = repository.rename(id, unicodeName)

        // Assert
        assert(result is FavoriteRenameResult.Renamed)
        val renamed = result as FavoriteRenameResult.Renamed
        assert(renamed.entry.name == unicodeName)
    }

    @Test
    fun `rename with mixed content and whitespace trims correctly`() = runBlocking {
        // Arrange
        val id = 1L
        val existingEntry = FavoriteEntity(id = id, page = 42, name = "Old", createdAt = 12345L)
        coEvery { dao.getById(id) } returns existingEntry
        coEvery { dao.updateName(id, "Middle Content") } returns Unit

        // Act
        val result = repository.rename(id, "  \t Middle Content \n  ")

        // Assert
        assert(result is FavoriteRenameResult.Renamed)
        val renamed = result as FavoriteRenameResult.Renamed
        assert(renamed.entry.name == "Middle Content")
    }
}
