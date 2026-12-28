package com.quranku.app.viewmodel

import com.quranku.app.domain.model.AddUserResult
import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.BookmarkType
import com.quranku.app.domain.model.RenameResult
import com.quranku.app.domain.model.UpdatePageResult
import com.quranku.app.domain.repository.BookmarkRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * Unit tests for [BookmarkViewModel].
 *
 * The Quran app uses two bookmark types:
 * - [BookmarkType.TILAWAH]: single mandatory recitation-progress bookmark (always exists)
 * - [BookmarkType.USER]: up to 4 user-created bookmarks
 *
 * Covers:
 * - Initial/empty state
 * - Tilawah bookmark operations (set, rename, forward/backward)
 * - User bookmark operations (add, delete, move, limit enforcement)
 * - Rename operations and nameTooLong flag
 * - Display order: Tilawah first, then User by creation time
 * - Navigation events
 * - Error flag helpers
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BookmarkViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeEach fun setUpDispatcher()   { Dispatchers.setMain(testDispatcher) }
    @AfterEach  fun tearDownDispatcher() { Dispatchers.resetMain() }

    // ── In-memory fake repository ─────────────────────────────────────────────

    private class FakeBookmarkRepository : BookmarkRepository {

        private var tilawahBookmark: BookmarkEntry? = null
        private val userBookmarks = mutableListOf<BookmarkEntry>()
        private var nextId = 1L

        var renameResult: RenameResult = RenameResult.Renamed(
            BookmarkEntry(0, 1, "renamed", BookmarkType.TILAWAH)
        )
        var ensureTilawahCalled = false

        private val _listFlow = MutableStateFlow<List<BookmarkEntry>>(emptyList())

        private fun rebuildList() {
            val entries = mutableListOf<BookmarkEntry>()
            tilawahBookmark?.let { entries.add(it) }
            entries.addAll(userBookmarks)
            _listFlow.value = entries
        }

        override fun list(): Flow<List<BookmarkEntry>> = _listFlow.asStateFlow()

        override suspend fun getTilawah(): BookmarkEntry? = tilawahBookmark

        override suspend fun isPageBookmarked(page: Int): Boolean =
            tilawahBookmark?.page == page || userBookmarks.any { it.page == page }

        override suspend fun ensureTilawahExists() {
            ensureTilawahCalled = true
            if (tilawahBookmark == null) {
                tilawahBookmark = BookmarkEntry(nextId++, 1, "Tilawah", BookmarkType.TILAWAH)
                rebuildList()
            }
        }

        override suspend fun setTilawah(page: Int, name: String?): BookmarkEntry {
            val resolved = name?.trim()?.takeIf { it.isNotEmpty() } ?: tilawahBookmark?.name ?: "Tilawah"
            val entry = tilawahBookmark?.copy(page = page, name = resolved)
                ?: BookmarkEntry(nextId++, page, resolved, BookmarkType.TILAWAH)
            tilawahBookmark = entry
            rebuildList()
            return entry
        }

        override suspend fun renameTilawah(name: String?): RenameResult {
            if (renameResult is RenameResult.TooLong) return RenameResult.TooLong
            val t = tilawahBookmark ?: return RenameResult.NotFound
            val resolved = name?.trim()?.takeIf { it.isNotEmpty() } ?: "Page ${t.page}"
            tilawahBookmark = t.copy(name = resolved)
            rebuildList()
            return RenameResult.Renamed(tilawahBookmark!!)
        }

        override suspend fun addUserBookmark(page: Int, name: String?): AddUserResult {
            if (userBookmarks.size >= 4) return AddUserResult.LimitReached
            val resolved = name?.trim()?.takeIf { it.isNotEmpty() } ?: "Page $page"
            val entry = BookmarkEntry(nextId++, page, resolved, BookmarkType.USER)
            userBookmarks.add(entry)
            rebuildList()
            return AddUserResult.Added(entry)
        }

        override suspend fun deleteUserBookmark(id: Long) {
            userBookmarks.removeAll { it.id == id }
            rebuildList()
        }

        override suspend fun updateUserBookmarkPage(id: Long, page: Int): UpdatePageResult {
            val idx = userBookmarks.indexOfFirst { it.id == id }
            if (idx < 0) return UpdatePageResult.NotFound
            val updated = userBookmarks[idx].copy(page = page)
            userBookmarks[idx] = updated
            rebuildList()
            return UpdatePageResult.Updated(updated)
        }

        override suspend fun updateTilawahPositionOnly(page: Int, name: String?): BookmarkEntry {
            val resolved = name?.trim()?.takeIf { it.isNotEmpty() } ?: tilawahBookmark?.name ?: "Tilawah"
            val entry = tilawahBookmark?.copy(page = page, name = resolved)
                ?: BookmarkEntry(nextId++, page, resolved, BookmarkType.TILAWAH)
            tilawahBookmark = entry
            rebuildList()
            return entry
        }

        override suspend fun undoTilawahMove(currentPage: Int, originalPage: Int) {
            tilawahBookmark = tilawahBookmark?.copy(page = originalPage)
            rebuildList()
        }

        override suspend fun rename(id: Long, type: BookmarkType, name: String?): RenameResult {
            if (renameResult is RenameResult.TooLong) return RenameResult.TooLong
            val resolved = name?.trim()?.takeIf { it.isNotEmpty() } ?: "Page 1"
            return when (type) {
                BookmarkType.TILAWAH -> {
                    tilawahBookmark = tilawahBookmark?.copy(name = resolved)
                    rebuildList()
                    RenameResult.Renamed(tilawahBookmark!!)
                }
                BookmarkType.USER -> {
                    val idx = userBookmarks.indexOfFirst { it.id == id }
                    if (idx < 0) return RenameResult.NotFound
                    userBookmarks[idx] = userBookmarks[idx].copy(name = resolved)
                    rebuildList()
                    RenameResult.Renamed(userBookmarks[idx])
                }
            }
        }

        /** Helper: pre-populate 4 user bookmarks for limit testing. */
        suspend fun fillUserBookmarks() {
            repeat(4) { addUserBookmark(page = it + 1, name = "Bookmark ${it + 1}") }
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private lateinit var fakeRepo: FakeBookmarkRepository
    private lateinit var viewModel: BookmarkViewModel

    private fun buildViewModel(): BookmarkViewModel {
        fakeRepo = FakeBookmarkRepository()
        return BookmarkViewModel(fakeRepo)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 1. Initial state
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `initial state starts empty before ensureTilawah completes`() = runTest {
        viewModel = buildViewModel()
        // Before advancing, list is empty
        assertTrue(viewModel.uiState.value.bookmarks.isEmpty())
    }

    @Test
    fun `after ensureTilawahExists Tilawah bookmark appears`() = runTest {
        viewModel = buildViewModel()
        advanceUntilIdle()
        // ensureTilawahExists is called in init
        assertTrue(fakeRepo.ensureTilawahCalled)
        val tilawah = viewModel.uiState.value.tilawah
        assertNotNull(tilawah)
        assertEquals(BookmarkType.TILAWAH, tilawah!!.type)
    }

    @Test
    fun `initial navigateToPage is null`() = runTest {
        viewModel = buildViewModel()
        advanceUntilIdle()
        assertNull(viewModel.navigateToPage.value)
    }

    @Test
    fun `initial error flags are false`() = runTest {
        viewModel = buildViewModel()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.limitReached)
        assertFalse(viewModel.uiState.value.nameTooLong)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 2. Tilawah bookmark
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `setTilawahBookmark updates the Tilawah entry page`() = runTest {
        viewModel = buildViewModel()
        advanceUntilIdle()

        viewModel.setTilawahBookmark(page = 300)
        advanceUntilIdle()

        assertEquals(300, viewModel.uiState.value.tilawah?.page)
    }

    @Test
    fun `setTilawahBookmark carries TILAWAH type discriminator`() = runTest {
        viewModel = buildViewModel()
        viewModel.setTilawahBookmark(page = 150, name = "Recitation")
        advanceUntilIdle()

        val entry = viewModel.uiState.value.tilawah
        assertNotNull(entry)
        assertEquals(BookmarkType.TILAWAH, entry!!.type)
    }

    @Test
    fun `setTilawahBookmark does not set limitReached`() = runTest {
        viewModel = buildViewModel()
        viewModel.setTilawahBookmark(page = 200)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.limitReached)
    }

    @Test
    fun `isTilawahPage returns true only for the current Tilawah page`() = runTest {
        viewModel = buildViewModel()
        viewModel.setTilawahBookmark(page = 77)
        advanceUntilIdle()

        assertTrue(viewModel.isTilawahPage(77))
        assertFalse(viewModel.isTilawahPage(78))
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 3. User bookmarks
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `addUserBookmark under limit adds entry with no limitReached`() = runTest {
        viewModel = buildViewModel()
        viewModel.addUserBookmark(page = 42, name = "My spot")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.limitReached)
        assertEquals(1, state.userBookmarks.size)
        assertEquals(42, state.userBookmarks.first().page)
    }

    @Test
    fun `addUserBookmark at limit of 4 sets limitReached to true`() = runTest {
        viewModel = buildViewModel()
        fakeRepo.fillUserBookmarks()
        advanceUntilIdle()

        viewModel.addUserBookmark(page = 99, name = "5th")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.limitReached,
            "limitReached must be true when 4 user bookmarks already exist")
        assertEquals(4, state.userBookmarks.size,
            "No 5th bookmark should have been added")
    }

    @Test
    fun `addUserBookmark carries USER type discriminator`() = runTest {
        viewModel = buildViewModel()
        viewModel.addUserBookmark(page = 10, name = "User bm")
        advanceUntilIdle()

        val entry = viewModel.uiState.value.userBookmarks.single()
        assertEquals(BookmarkType.USER, entry.type)
    }

    @Test
    fun `deleteUserBookmark removes the targeted entry`() = runTest {
        viewModel = buildViewModel()
        viewModel.addUserBookmark(page = 10, name = "Delete me")
        viewModel.addUserBookmark(page = 20, name = "Keep me")
        advanceUntilIdle()

        val targetId = viewModel.uiState.value.userBookmarks.first { it.name == "Delete me" }.id
        viewModel.deleteUserBookmark(targetId)
        advanceUntilIdle()

        val remaining = viewModel.uiState.value.userBookmarks
        assertEquals(1, remaining.size)
        assertEquals("Keep me", remaining.first().name)
    }

    @Test
    fun `moveUserBookmark updates the page of the targeted bookmark`() = runTest {
        viewModel = buildViewModel()
        viewModel.addUserBookmark(page = 10, name = "Movable")
        advanceUntilIdle()

        val id = viewModel.uiState.value.userBookmarks.single().id
        viewModel.moveUserBookmark(id, 50)
        advanceUntilIdle()

        assertEquals(50, viewModel.uiState.value.userBookmarks.single().page)
    }

    @Test
    fun `clearLimitReached resets limitReached to false`() = runTest {
        viewModel = buildViewModel()
        fakeRepo.fillUserBookmarks()
        advanceUntilIdle()

        viewModel.addUserBookmark(page = 99, name = "5th")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.limitReached)

        viewModel.clearLimitReached()
        assertFalse(viewModel.uiState.value.limitReached)
    }

    @Test
    fun `MSG_LIMIT_REACHED contains the number 4`() {
        assertTrue(
            BookmarkViewModel.MSG_LIMIT_REACHED.contains("4"),
            "The limit-reached message should mention 4"
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 4. Display order
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `display order is Tilawah first then User bookmarks`() = runTest {
        viewModel = buildViewModel()
        advanceUntilIdle()  // creates Tilawah

        viewModel.addUserBookmark(page = 10, name = "U1")
        viewModel.addUserBookmark(page = 20, name = "U2")
        advanceUntilIdle()

        val bookmarks = viewModel.uiState.value.bookmarks
        assertTrue(bookmarks.isNotEmpty())
        assertEquals(BookmarkType.TILAWAH, bookmarks.first().type,
            "Tilawah must be the first entry")
        val userEntries = bookmarks.filter { it.type == BookmarkType.USER }
        assertEquals(listOf("U1", "U2"), userEntries.map { it.name },
            "User bookmarks must appear after Tilawah in creation order")
    }

    @Test
    fun `userLimitReached is false when fewer than 4 user bookmarks exist`() = runTest {
        viewModel = buildViewModel()
        viewModel.addUserBookmark(page = 1, name = "A")
        viewModel.addUserBookmark(page = 2, name = "B")
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.userLimitReached)
    }

    @Test
    fun `userLimitReached is true when 4 user bookmarks exist`() = runTest {
        viewModel = buildViewModel()
        fakeRepo.fillUserBookmarks()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.userLimitReached)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 5. Rename
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `renameBookmark success clears nameTooLong flag`() = runTest {
        viewModel = buildViewModel()
        viewModel.addUserBookmark(page = 1, name = "Old")
        advanceUntilIdle()

        val entry = viewModel.uiState.value.userBookmarks.first()
        viewModel.renameBookmark(entry.id, BookmarkType.USER, "New Name")
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.nameTooLong)
    }

    @Test
    fun `renameBookmark TooLong sets nameTooLong to true`() = runTest {
        viewModel = buildViewModel()
        viewModel.addUserBookmark(page = 1, name = "Original")
        advanceUntilIdle()

        fakeRepo.renameResult = RenameResult.TooLong
        val entry = viewModel.uiState.value.userBookmarks.first()
        viewModel.renameBookmark(entry.id, BookmarkType.USER, "a".repeat(51))
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.nameTooLong)
    }

    @Test
    fun `renameBookmark TooLong does not update bookmark name`() = runTest {
        viewModel = buildViewModel()
        viewModel.addUserBookmark(page = 5, name = "Valid")
        advanceUntilIdle()

        fakeRepo.renameResult = RenameResult.TooLong
        val entry = viewModel.uiState.value.userBookmarks.first()
        viewModel.renameBookmark(entry.id, BookmarkType.USER, "a".repeat(51))
        advanceUntilIdle()

        assertEquals("Valid", viewModel.uiState.value.userBookmarks.first().name,
            "Name must be unchanged when rename is rejected as TooLong")
    }

    @Test
    fun `renameBookmark for Tilawah type works correctly`() = runTest {
        viewModel = buildViewModel()
        advanceUntilIdle()

        val tilawah = viewModel.uiState.value.tilawah!!
        viewModel.renameBookmark(tilawah.id, BookmarkType.TILAWAH, "My Tilawah")
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.nameTooLong)
    }

    @Test
    fun `clearNameTooLong resets nameTooLong to false`() = runTest {
        viewModel = buildViewModel()
        viewModel.addUserBookmark(page = 1, name = "X")
        advanceUntilIdle()

        fakeRepo.renameResult = RenameResult.TooLong
        val entry = viewModel.uiState.value.userBookmarks.first()
        viewModel.renameBookmark(entry.id, BookmarkType.USER, "a".repeat(51))
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.nameTooLong)

        viewModel.clearNameTooLong()
        assertFalse(viewModel.uiState.value.nameTooLong)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 6. Navigation
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `navigateToBookmark emits the bookmark page`() = runTest {
        viewModel = buildViewModel()
        viewModel.addUserBookmark(page = 42, name = "Bookmark")
        advanceUntilIdle()

        val entry = viewModel.uiState.value.userBookmarks.first()
        viewModel.navigateToBookmark(entry)

        assertEquals(42, viewModel.navigateToPage.value)
    }

    @Test
    fun `navigateToBookmark works for Tilawah entry`() = runTest {
        viewModel = buildViewModel()
        viewModel.setTilawahBookmark(page = 200)
        advanceUntilIdle()

        val tilawah = viewModel.uiState.value.tilawah!!
        viewModel.navigateToBookmark(tilawah)
        assertEquals(200, viewModel.navigateToPage.value)
    }

    @Test
    fun `onNavigationHandled resets navigateToPage to null`() = runTest {
        viewModel = buildViewModel()
        viewModel.addUserBookmark(page = 10, name = "Nav")
        advanceUntilIdle()

        val entry = viewModel.uiState.value.userBookmarks.first()
        viewModel.navigateToBookmark(entry)
        assertNotNull(viewModel.navigateToPage.value)

        viewModel.onNavigationHandled()
        assertNull(viewModel.navigateToPage.value)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 7. isPageBookmarked
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `isPageBookmarked returns true for Tilawah page`() = runTest {
        viewModel = buildViewModel()
        viewModel.setTilawahBookmark(page = 77)
        advanceUntilIdle()

        assertTrue(viewModel.isPageBookmarked(77))
    }

    @Test
    fun `isPageBookmarked returns true for User bookmark page`() = runTest {
        viewModel = buildViewModel()
        viewModel.addUserBookmark(page = 55)
        advanceUntilIdle()

        assertTrue(viewModel.isPageBookmarked(55))
    }

    @Test
    fun `isPageBookmarked returns false for unmarked page`() = runTest {
        viewModel = buildViewModel()
        advanceUntilIdle()

        assertFalse(viewModel.isPageBookmarked(200))
    }
}
