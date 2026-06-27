package com.quranku.app.viewmodel

import com.quranku.app.domain.model.AddStaticResult
import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.BookmarkType
import com.quranku.app.domain.model.Dynamic_Bookmark
import com.quranku.app.domain.model.RenameResult
import com.quranku.app.domain.model.Static_Bookmark
import com.quranku.app.domain.model.Tilawah_Bookmark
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
 * Covers:
 * - Initial / empty state with isEmpty = true (Requirement 3.14)
 * - Bookmark list with type-discriminated rows (Static, Dynamic, Tilawah) (Requirement 3.13)
 * - Display order: Tilawah first, then Dynamic, then Static by creation time (Requirement 3.13)
 * - Add static bookmark — success and limit-reached flag (Requirements 3.1, 3.2)
 * - Set dynamic bookmark — silent replacement, no limit error (Requirements 3.4, 3.5)
 * - Set tilawah bookmark — silent advance, no limit error (Requirements 3.6, 3.7)
 * - Rename — success and nameTooLong flag (Requirements 3.10, 3.11, 3.12)
 * - Delete static, dynamic, tilawah (Requirements 3.17, 3.18, 3.19)
 * - Navigation: navigateToBookmark emits page, onNavigationHandled resets it (Requirement 3.15)
 * - clearLimitReached / clearNameTooLong helpers
 * - MSG_LIMIT_REACHED constant text
 *
 * All tests use an in-memory [FakeBookmarkRepository] — no Room or Android runtime required.
 *
 * Requirements: 3.1, 3.2, 3.4, 3.5, 3.6, 3.7, 3.10, 3.11, 3.12, 3.13, 3.14,
 *               3.15, 3.17, 3.18, 3.19
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BookmarkViewModelTest {

    // ── Test dispatcher ───────────────────────────────────────────────────────

    private val testDispatcher = StandardTestDispatcher()

    @BeforeEach
    fun setUpDispatcher() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterEach
    fun tearDownDispatcher() {
        Dispatchers.resetMain()
    }

    // ── In-memory fake repository ─────────────────────────────────────────────

    /**
     * Minimal in-memory implementation of [BookmarkRepository].
     * Emits the current bookmark list as a reactive [Flow] so the ViewModel can observe it.
     */
    private class FakeBookmarkRepository : BookmarkRepository {

        private val staticBookmarks = mutableListOf<Static_Bookmark>()
        private var dynamicBookmark: Dynamic_Bookmark? = null
        private var tilawahBookmark: Tilawah_Bookmark? = null
        private var nextId = 1L

        // Tracks calls for verification
        var deleteStaticCalledWith: Long? = null
        var deleteDynamicCalled = false
        var deleteTilawahCalled = false

        // Configurable rename result
        var renameResult: RenameResult = RenameResult.Renamed(
            BookmarkEntry(0, 1, "renamed", BookmarkType.STATIC)
        )

        private val _listFlow = MutableStateFlow<List<BookmarkEntry>>(emptyList())

        private fun rebuildList() {
            val entries = mutableListOf<BookmarkEntry>()
            tilawahBookmark?.let {
                entries.add(BookmarkEntry(it.id, it.page, it.name, BookmarkType.TILAWAH))
            }
            dynamicBookmark?.let {
                entries.add(BookmarkEntry(it.id, it.page, it.name, BookmarkType.DYNAMIC))
            }
            staticBookmarks.forEach {
                entries.add(BookmarkEntry(it.id, it.page, it.name, BookmarkType.STATIC))
            }
            _listFlow.value = entries
        }

        override fun list(): Flow<List<BookmarkEntry>> = _listFlow.asStateFlow()

        override suspend fun addStatic(page: Int, name: String?): AddStaticResult {
            if (staticBookmarks.size >= 5) return AddStaticResult.LimitReached
            val bm = Static_Bookmark(id = nextId++, page = page, name = name ?: "Page $page")
            staticBookmarks.add(bm)
            rebuildList()
            return AddStaticResult.Added(bm)
        }

        override suspend fun deleteStatic(id: Long) {
            deleteStaticCalledWith = id
            staticBookmarks.removeAll { it.id == id }
            rebuildList()
        }

        override suspend fun setDynamic(page: Int, name: String?): Dynamic_Bookmark {
            val bm = Dynamic_Bookmark(id = nextId++, page = page, name = name ?: "Page $page")
            dynamicBookmark = bm
            rebuildList()
            return bm
        }

        override suspend fun deleteDynamic() {
            deleteDynamicCalled = true
            dynamicBookmark = null
            rebuildList()
        }

        override suspend fun setTilawah(page: Int, name: String?): Tilawah_Bookmark {
            val bm = Tilawah_Bookmark(id = nextId++, page = page, name = name ?: "Page $page")
            tilawahBookmark = bm
            rebuildList()
            return bm
        }

        override suspend fun deleteTilawah() {
            deleteTilawahCalled = true
            tilawahBookmark = null
            rebuildList()
        }

        override suspend fun rename(id: Long, type: BookmarkType, name: String?): RenameResult {
            if (renameResult is RenameResult.Renamed) {
                // Update in-memory state to reflect the rename
                when (type) {
                    BookmarkType.STATIC -> {
                        val idx = staticBookmarks.indexOfFirst { it.id == id }
                        if (idx >= 0) {
                            staticBookmarks[idx] = staticBookmarks[idx].copy(name = name ?: "Page ${staticBookmarks[idx].page}")
                        }
                    }
                    BookmarkType.DYNAMIC -> dynamicBookmark = dynamicBookmark?.copy(name = name ?: "Page ${dynamicBookmark!!.page}")
                    BookmarkType.TILAWAH -> tilawahBookmark = tilawahBookmark?.copy(name = name ?: "Page ${tilawahBookmark!!.page}")
                }
                rebuildList()
            }
            return renameResult
        }

        /** Helper to pre-populate 5 static bookmarks for limit-testing. */
        suspend fun fillStaticBookmarks() {
            repeat(5) { addStatic(page = it + 1, name = "Bookmark ${it + 1}") }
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
    // 1. Initial / empty state
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `initial state has empty bookmarks list`() = runTest {
        viewModel = buildViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.bookmarks.isEmpty(), "Initial bookmarks list should be empty")
    }

    @Test
    fun `isEmpty is true when no bookmarks are stored (Req 3 14)`() = runTest {
        viewModel = buildViewModel()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isEmpty,
            "isEmpty should be true when there are no bookmarks (Requirement 3.14)")
    }

    @Test
    fun `initial state has no error flags set`() = runTest {
        viewModel = buildViewModel()
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.limitReached, "limitReached should be false initially")
        assertFalse(state.nameTooLong, "nameTooLong should be false initially")
    }

    @Test
    fun `initial navigateToPage is null`() = runTest {
        viewModel = buildViewModel()
        advanceUntilIdle()

        assertNull(viewModel.navigateToPage.value, "navigateToPage should be null initially")
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 2. Bookmark list populated and isEmpty reacts correctly
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `isEmpty is false after adding a static bookmark`() = runTest {
        viewModel = buildViewModel()
        viewModel.addStaticBookmark(page = 10, name = "My Bookmark")
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isEmpty,
            "isEmpty should be false once a bookmark is added")
    }

    @Test
    fun `isEmpty is false after setting dynamic bookmark`() = runTest {
        viewModel = buildViewModel()
        viewModel.setDynamicBookmark(page = 50, name = "Reading pos")
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isEmpty)
    }

    @Test
    fun `isEmpty is false after setting tilawah bookmark`() = runTest {
        viewModel = buildViewModel()
        viewModel.setTilawahBookmark(page = 100, name = "Tilawah")
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isEmpty)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 3. Bookmark list — type-discriminated rows (Requirement 3.13)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `static bookmark row carries STATIC type discriminator (Req 3 13)`() = runTest {
        viewModel = buildViewModel()
        viewModel.addStaticBookmark(page = 5, name = "Static")
        advanceUntilIdle()

        val entry = viewModel.uiState.value.bookmarks.single()
        assertEquals(BookmarkType.STATIC, entry.type,
            "Static bookmark entry must have type=STATIC (Requirement 3.13)")
        assertEquals(5, entry.page)
        assertEquals("Static", entry.name)
    }

    @Test
    fun `dynamic bookmark row carries DYNAMIC type discriminator (Req 3 13)`() = runTest {
        viewModel = buildViewModel()
        viewModel.setDynamicBookmark(page = 20, name = "Dynamic")
        advanceUntilIdle()

        val entry = viewModel.uiState.value.bookmarks.single()
        assertEquals(BookmarkType.DYNAMIC, entry.type,
            "Dynamic bookmark entry must have type=DYNAMIC (Requirement 3.13)")
        assertEquals(20, entry.page)
        assertEquals("Dynamic", entry.name)
    }

    @Test
    fun `tilawah bookmark row carries TILAWAH type discriminator (Req 3 13)`() = runTest {
        viewModel = buildViewModel()
        viewModel.setTilawahBookmark(page = 300, name = "Tilawah")
        advanceUntilIdle()

        val entry = viewModel.uiState.value.bookmarks.single()
        assertEquals(BookmarkType.TILAWAH, entry.type,
            "Tilawah bookmark entry must have type=TILAWAH (Requirement 3.13)")
        assertEquals(300, entry.page)
        assertEquals("Tilawah", entry.name)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 4. Display order: Tilawah first, Dynamic second, Static last (Requirement 3.13)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `display order is Tilawah first then Dynamic then Static (Req 3 13)`() = runTest {
        viewModel = buildViewModel()
        viewModel.addStaticBookmark(page = 1, name = "Static1")
        viewModel.setDynamicBookmark(page = 50, name = "Dyn")
        viewModel.setTilawahBookmark(page = 200, name = "Til")
        advanceUntilIdle()

        val bookmarks = viewModel.uiState.value.bookmarks
        assertEquals(3, bookmarks.size)
        assertEquals(BookmarkType.TILAWAH, bookmarks[0].type,
            "First entry should be TILAWAH")
        assertEquals(BookmarkType.DYNAMIC, bookmarks[1].type,
            "Second entry should be DYNAMIC")
        assertEquals(BookmarkType.STATIC, bookmarks[2].type,
            "Third entry should be STATIC")
    }

    @Test
    fun `static bookmarks appear in creation order after reading-progress entries`() = runTest {
        viewModel = buildViewModel()
        viewModel.setTilawahBookmark(page = 100, name = "Til")
        viewModel.addStaticBookmark(page = 10, name = "S1")
        viewModel.addStaticBookmark(page = 20, name = "S2")
        viewModel.addStaticBookmark(page = 30, name = "S3")
        advanceUntilIdle()

        val bookmarks = viewModel.uiState.value.bookmarks
        assertEquals(4, bookmarks.size)
        assertEquals(BookmarkType.TILAWAH, bookmarks[0].type)
        val staticEntries = bookmarks.drop(1)
        assertEquals(listOf("S1", "S2", "S3"), staticEntries.map { it.name },
            "Static bookmarks should appear in creation order")
    }

    @Test
    fun `list with only dynamic and tilawah has no static rows`() = runTest {
        viewModel = buildViewModel()
        viewModel.setDynamicBookmark(page = 5, name = "D")
        viewModel.setTilawahBookmark(page = 10, name = "T")
        advanceUntilIdle()

        val bookmarks = viewModel.uiState.value.bookmarks
        assertEquals(2, bookmarks.size)
        assertTrue(bookmarks.none { it.type == BookmarkType.STATIC })
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 5. Add static bookmark — success and limit-reached (Requirements 3.1, 3.2)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `addStaticBookmark under the limit adds entry with no limitReached flag (Req 3 1)`() =
        runTest {
            viewModel = buildViewModel()
            viewModel.addStaticBookmark(page = 42, name = "Bookmark")
            advanceUntilIdle()

            val state = viewModel.uiState.value
            assertFalse(state.limitReached, "limitReached should be false when under the limit")
            assertEquals(1, state.bookmarks.size)
            assertEquals(42, state.bookmarks.first().page)
        }

    @Test
    fun `addStaticBookmark at the limit sets limitReached to true (Req 3 2)`() = runTest {
        viewModel = buildViewModel()
        fakeRepo.fillStaticBookmarks() // fills 5 bookmarks in the fake repo directly
        advanceUntilIdle()

        // Attempt to add a 6th
        viewModel.addStaticBookmark(page = 99, name = "6th")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.limitReached,
            "limitReached must be true when 5 static bookmarks already exist (Requirement 3.2)")
        assertEquals(5, state.bookmarks.count { it.type == BookmarkType.STATIC },
            "The bookmark list must still have exactly 5 static entries — none was added")
    }

    @Test
    fun `addStaticBookmark at the limit does not change existing bookmarks (Req 3 2)`() = runTest {
        viewModel = buildViewModel()
        fakeRepo.fillStaticBookmarks()
        advanceUntilIdle()

        val before = viewModel.uiState.value.bookmarks.map { it.id }
        viewModel.addStaticBookmark(page = 500, name = "Extra")
        advanceUntilIdle()

        val after = viewModel.uiState.value.bookmarks.map { it.id }
        assertEquals(before, after, "Existing bookmarks must not change on limit-reached (Req 3.2)")
    }

    @Test
    fun `clearLimitReached resets limitReached to false`() = runTest {
        viewModel = buildViewModel()
        fakeRepo.fillStaticBookmarks()
        advanceUntilIdle()

        viewModel.addStaticBookmark(page = 99, name = "6th")
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.limitReached)

        viewModel.clearLimitReached()
        assertFalse(viewModel.uiState.value.limitReached,
            "clearLimitReached should reset the flag to false")
    }

    @Test
    fun `MSG_LIMIT_REACHED contains the number 5`() {
        assertTrue(BookmarkViewModel.MSG_LIMIT_REACHED.contains("5"),
            "The limit-reached message should mention 5 (Requirement 3.2)")
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 6. Set dynamic bookmark — silent replacement, no limit error (Req 3.4, 3.5)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `setDynamicBookmark creates entry with correct page and type (Req 3 4)`() = runTest {
        viewModel = buildViewModel()
        viewModel.setDynamicBookmark(page = 77, name = "My Pos")
        advanceUntilIdle()

        val entry = viewModel.uiState.value.bookmarks.single()
        assertEquals(77, entry.page)
        assertEquals(BookmarkType.DYNAMIC, entry.type)
    }

    @Test
    fun `setDynamicBookmark replaces previous without limit error (Req 3 5)`() = runTest {
        viewModel = buildViewModel()
        viewModel.setDynamicBookmark(page = 10, name = "First")
        advanceUntilIdle()

        viewModel.setDynamicBookmark(page = 99, name = "Second")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.limitReached,
            "No limitReached when replacing dynamic bookmark (Requirement 3.5)")
        val dynamicEntries = state.bookmarks.filter { it.type == BookmarkType.DYNAMIC }
        assertEquals(1, dynamicEntries.size,
            "There should be exactly one dynamic bookmark after replacement")
        assertEquals(99, dynamicEntries.first().page, "Dynamic bookmark should be updated to page 99")
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 7. Set tilawah bookmark — silent advance, no limit error (Req 3.6, 3.7)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `setTilawahBookmark creates entry with correct page and type (Req 3 6)`() = runTest {
        viewModel = buildViewModel()
        viewModel.setTilawahBookmark(page = 150, name = "Tilawah")
        advanceUntilIdle()

        val entry = viewModel.uiState.value.bookmarks.single()
        assertEquals(150, entry.page)
        assertEquals(BookmarkType.TILAWAH, entry.type)
    }

    @Test
    fun `setTilawahBookmark advances without limit error (Req 3 7)`() = runTest {
        viewModel = buildViewModel()
        viewModel.setTilawahBookmark(page = 100, name = "First")
        advanceUntilIdle()

        viewModel.setTilawahBookmark(page = 200, name = "Advanced")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.limitReached,
            "No limitReached when advancing tilawah bookmark (Requirement 3.7)")
        val tilawahEntries = state.bookmarks.filter { it.type == BookmarkType.TILAWAH }
        assertEquals(1, tilawahEntries.size,
            "There should be exactly one tilawah bookmark after advance")
        assertEquals(200, tilawahEntries.first().page,
            "Tilawah bookmark should be advanced to page 200")
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 8. Rename — success and nameTooLong flag (Req 3.10, 3.11, 3.12)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `renameBookmark success clears nameTooLong flag`() = runTest {
        viewModel = buildViewModel()
        viewModel.addStaticBookmark(page = 1, name = "Old Name")
        advanceUntilIdle()

        val entry = viewModel.uiState.value.bookmarks.first()
        fakeRepo.renameResult = RenameResult.Renamed(entry.copy(name = "New Name"))

        viewModel.renameBookmark(entry.id, entry.type, "New Name")
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.nameTooLong,
            "nameTooLong should be false after a successful rename")
    }

    @Test
    fun `renameBookmark with TooLong result sets nameTooLong to true (Req 3 12)`() = runTest {
        viewModel = buildViewModel()
        viewModel.addStaticBookmark(page = 1, name = "Original")
        advanceUntilIdle()

        val entry = viewModel.uiState.value.bookmarks.first()
        fakeRepo.renameResult = RenameResult.TooLong

        viewModel.renameBookmark(entry.id, entry.type, "a".repeat(51))
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.nameTooLong,
            "nameTooLong must be true when name exceeds 50 characters (Requirement 3.12)")
    }

    @Test
    fun `renameBookmark TooLong does not update bookmark name`() = runTest {
        viewModel = buildViewModel()
        viewModel.addStaticBookmark(page = 5, name = "Valid")
        advanceUntilIdle()

        fakeRepo.renameResult = RenameResult.TooLong
        val entry = viewModel.uiState.value.bookmarks.first()

        viewModel.renameBookmark(entry.id, entry.type, "a".repeat(51))
        advanceUntilIdle()

        // Name should still be "Valid" since TooLong retains the previous name
        assertEquals("Valid", viewModel.uiState.value.bookmarks.first().name,
            "Name must be unchanged when rename is rejected as TooLong")
    }

    @Test
    fun `clearNameTooLong resets nameTooLong to false`() = runTest {
        viewModel = buildViewModel()
        viewModel.addStaticBookmark(page = 1, name = "X")
        advanceUntilIdle()

        fakeRepo.renameResult = RenameResult.TooLong
        val entry = viewModel.uiState.value.bookmarks.first()
        viewModel.renameBookmark(entry.id, entry.type, "a".repeat(51))
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.nameTooLong)

        viewModel.clearNameTooLong()
        assertFalse(viewModel.uiState.value.nameTooLong,
            "clearNameTooLong should reset the flag to false")
    }

    @Test
    fun `renameBookmark delegates to correct type — dynamic`() = runTest {
        viewModel = buildViewModel()
        viewModel.setDynamicBookmark(page = 30, name = "Dyn")
        advanceUntilIdle()

        val entry = viewModel.uiState.value.bookmarks.first { it.type == BookmarkType.DYNAMIC }
        fakeRepo.renameResult = RenameResult.Renamed(entry.copy(name = "Dyn Renamed"))

        viewModel.renameBookmark(entry.id, BookmarkType.DYNAMIC, "Dyn Renamed")
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.nameTooLong)
    }

    @Test
    fun `renameBookmark delegates to correct type — tilawah`() = runTest {
        viewModel = buildViewModel()
        viewModel.setTilawahBookmark(page = 50, name = "Til")
        advanceUntilIdle()

        val entry = viewModel.uiState.value.bookmarks.first { it.type == BookmarkType.TILAWAH }
        fakeRepo.renameResult = RenameResult.Renamed(entry.copy(name = "Til Renamed"))

        viewModel.renameBookmark(entry.id, BookmarkType.TILAWAH, "Til Renamed")
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.nameTooLong)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 9. Delete operations (Requirements 3.17, 3.18, 3.19)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `deleteStaticBookmark removes the entry from the list (Req 3 17)`() = runTest {
        viewModel = buildViewModel()
        viewModel.addStaticBookmark(page = 10, name = "ToDelete")
        advanceUntilIdle()

        val id = viewModel.uiState.value.bookmarks.first().id
        viewModel.deleteStaticBookmark(id)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.bookmarks.isEmpty(),
            "Static bookmark should be removed from the list (Requirement 3.17)")
        assertEquals(id, fakeRepo.deleteStaticCalledWith,
            "deleteStatic should be called with the correct id")
    }

    @Test
    fun `deleteStaticBookmark only removes the targeted entry`() = runTest {
        viewModel = buildViewModel()
        viewModel.addStaticBookmark(page = 5, name = "Keep")
        viewModel.addStaticBookmark(page = 10, name = "Delete")
        advanceUntilIdle()

        val targetId = viewModel.uiState.value.bookmarks
            .first { it.name == "Delete" }.id
        viewModel.deleteStaticBookmark(targetId)
        advanceUntilIdle()

        val remaining = viewModel.uiState.value.bookmarks
        assertEquals(1, remaining.size)
        assertEquals("Keep", remaining.first().name)
    }

    @Test
    fun `deleteDynamicBookmark removes the dynamic entry (Req 3 18)`() = runTest {
        viewModel = buildViewModel()
        viewModel.setDynamicBookmark(page = 50, name = "Dyn")
        advanceUntilIdle()

        viewModel.deleteDynamicBookmark()
        advanceUntilIdle()

        val dynamicEntries = viewModel.uiState.value.bookmarks.filter { it.type == BookmarkType.DYNAMIC }
        assertTrue(dynamicEntries.isEmpty(),
            "Dynamic bookmark should be removed (Requirement 3.18)")
        assertTrue(fakeRepo.deleteDynamicCalled,
            "deleteDynamic should have been called on the repository")
    }

    @Test
    fun `deleteTilawahBookmark removes the tilawah entry (Req 3 19)`() = runTest {
        viewModel = buildViewModel()
        viewModel.setTilawahBookmark(page = 300, name = "Til")
        advanceUntilIdle()

        viewModel.deleteTilawahBookmark()
        advanceUntilIdle()

        val tilawahEntries = viewModel.uiState.value.bookmarks.filter { it.type == BookmarkType.TILAWAH }
        assertTrue(tilawahEntries.isEmpty(),
            "Tilawah bookmark should be removed (Requirement 3.19)")
        assertTrue(fakeRepo.deleteTilawahCalled,
            "deleteTilawah should have been called on the repository")
    }

    @Test
    fun `deleteTilawahBookmark leaves static and dynamic bookmarks intact (Req 3 19)`() = runTest {
        viewModel = buildViewModel()
        viewModel.addStaticBookmark(page = 1, name = "S")
        viewModel.setDynamicBookmark(page = 2, name = "D")
        viewModel.setTilawahBookmark(page = 3, name = "T")
        advanceUntilIdle()

        viewModel.deleteTilawahBookmark()
        advanceUntilIdle()

        val remaining = viewModel.uiState.value.bookmarks
        assertEquals(2, remaining.size)
        assertTrue(remaining.any { it.type == BookmarkType.STATIC })
        assertTrue(remaining.any { it.type == BookmarkType.DYNAMIC })
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 10. Navigation (Requirement 3.15)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `navigateToBookmark emits the bookmark page (Req 3 15)`() = runTest {
        viewModel = buildViewModel()
        viewModel.addStaticBookmark(page = 42, name = "Bookmark")
        advanceUntilIdle()

        val entry = viewModel.uiState.value.bookmarks.first()
        viewModel.navigateToBookmark(entry)

        assertEquals(42, viewModel.navigateToPage.value,
            "navigateToPage should emit the bookmark's page (Requirement 3.15)")
    }

    @Test
    fun `navigateToBookmark works for dynamic and tilawah entries`() = runTest {
        viewModel = buildViewModel()
        viewModel.setDynamicBookmark(page = 77, name = "Dyn")
        viewModel.setTilawahBookmark(page = 200, name = "Til")
        advanceUntilIdle()

        val dynamicEntry = viewModel.uiState.value.bookmarks.first { it.type == BookmarkType.DYNAMIC }
        viewModel.navigateToBookmark(dynamicEntry)
        assertEquals(77, viewModel.navigateToPage.value)

        val tilawahEntry = viewModel.uiState.value.bookmarks.first { it.type == BookmarkType.TILAWAH }
        viewModel.navigateToBookmark(tilawahEntry)
        assertEquals(200, viewModel.navigateToPage.value)
    }

    @Test
    fun `onNavigationHandled resets navigateToPage to null`() = runTest {
        viewModel = buildViewModel()
        viewModel.addStaticBookmark(page = 10, name = "Nav")
        advanceUntilIdle()

        val entry = viewModel.uiState.value.bookmarks.first()
        viewModel.navigateToBookmark(entry)
        assertNotNull(viewModel.navigateToPage.value)

        viewModel.onNavigationHandled()
        assertNull(viewModel.navigateToPage.value,
            "navigateToPage should be null after onNavigationHandled")
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 11. No-bookmarks message scenario (Requirement 3.14)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `isEmpty returns true after deleting all bookmarks`() = runTest {
        viewModel = buildViewModel()
        viewModel.addStaticBookmark(page = 1, name = "Only")
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isEmpty)

        val id = viewModel.uiState.value.bookmarks.first().id
        viewModel.deleteStaticBookmark(id)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isEmpty,
            "isEmpty should be true after all bookmarks are deleted (Requirement 3.14)")
    }

    @Test
    fun `isEmpty returns true after dynamic and tilawah are deleted`() = runTest {
        viewModel = buildViewModel()
        viewModel.setDynamicBookmark(page = 5, name = "D")
        viewModel.setTilawahBookmark(page = 10, name = "T")
        advanceUntilIdle()

        viewModel.deleteDynamicBookmark()
        viewModel.deleteTilawahBookmark()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.isEmpty)
    }
}
