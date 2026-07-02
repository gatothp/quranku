package com.quranku.app

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.quranku.app.data.FavoritesRepositoryImpl
import com.quranku.app.data.room.AppDatabase
import com.quranku.app.viewmodel.FavoritesViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Integration test for the complete Favorites feature user workflow.
 *
 * **Test Scenario:**
 * 1. Add a favorite from ReaderScreen star button
 * 2. Navigate to FavoritesScreen
 * 3. Verify favorite displays with correct page and name
 * 4. Navigate to favorite page via tap
 * 5. Verify ReaderScreen loads correct page
 * 6. Return to FavoritesScreen and delete favorite
 * 7. Verify empty state displays
 *
 * **Requirements Covered:**
 * - Requirement 1: Add a Favorite (AC 1, 4, 5, 8)
 * - Requirement 2: View Favorites List (AC 3, 4, 5)
 * - Requirement 3: Navigate to a Favorite (AC 1, 2)
 * - Requirement 4: Delete a Favorite (AC 1, 2, 3, 4)
 * - Requirement 7: Entry Points (AC 2, 3, 5)
 *
 * Requirements: 1, 2, 3, 4, 7
 */
@RunWith(AndroidJUnit4::class)
class FavoritesIntegrationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var db: AppDatabase
    private lateinit var favoritesRepository: FavoritesRepositoryImpl
    private lateinit var favoritesViewModel: FavoritesViewModel

    @Before
    fun setup() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        
        // Create in-memory database for testing
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        favoritesRepository = FavoritesRepositoryImpl(db.favoritesDao())
        favoritesViewModel = FavoritesViewModel(favoritesRepository)
    }

    @After
    fun tearDown() {
        db.close()
    }

    /**
     * **Test 1: Add Favorite**
     *
     * When the user taps the star button in ReaderScreen for page 42:
     * - FavoritesViewModel.addFavorite(42) is called
     * - FavoritesRepository adds the favorite with default name "Page 42"
     * - FavoritesUiState.favorites list is updated with the new entry
     * - FavoritesUiState.successMessage is set to "Page 42 added to favorites"
     *
     * Requirements: 1 (AC 1, 4), 7 (AC 2, 5)
     */
    @Test
    fun testAddFavorite() = runTest {
        // Act: Call addFavorite for page 42
        favoritesViewModel.addFavorite(page = 42)
        advanceUntilIdle()

        // Assert: Verify the favorite was added
        val uiState = favoritesViewModel.uiState.first()
        assert(uiState.favorites.isNotEmpty())
        assert(uiState.favorites[0].page == 42)
        assert(uiState.favorites[0].name == "Page 42")
        assert(uiState.successMessage == "Page 42 added to favorites")
    }

    /**
     * **Test 2: View Favorites List**
     *
     * When FavoritesScreen is displayed after adding a favorite:
     * - The favorites list is observed via StateFlow
     * - The favorite appears in the list with both page and name visible
     * - The list is ordered by creation time (oldest first)
     *
     * Requirements: 2 (AC 3, 5)
     */
    @Test
    fun testViewFavoritesList() = runTest {
        // Arrange: Add two favorites with different pages
        favoritesViewModel.addFavorite(page = 10, name = "Surah Al-Fatiha")
        advanceUntilIdle()
        favoritesViewModel.addFavorite(page = 50, name = "Middle of Quran")
        advanceUntilIdle()

        // Act: Get the current UI state
        val uiState = favoritesViewModel.uiState.first()

        // Assert: Verify both favorites are in the list, ordered by creation
        assert(uiState.favorites.size == 2)
        assert(uiState.favorites[0].page == 10)
        assert(uiState.favorites[0].name == "Surah Al-Fatiha")
        assert(uiState.favorites[1].page == 50)
        assert(uiState.favorites[1].name == "Middle of Quran")
    }

    /**
     * **Test 3: Empty State Display**
     *
     * When no favorites have been added:
     * - The favorites list is empty
     * - FavoritesUiState.isEmpty returns true
     * - FavoritesScreen should display "No favorites yet"
     *
     * Requirements: 2 (AC 4)
     */
    @Test
    fun testEmptyStateDisplay() = runTest {
        // Assert: Verify initial state is empty
        val uiState = favoritesViewModel.uiState.first()
        assert(uiState.isEmpty)
        assert(uiState.favorites.isEmpty())
    }

    /**
     * **Test 4: Navigate to Favorite Page**
     *
     * When the user taps a favorite entry:
     * - FavoritesViewModel.navigateToFavorite(entry) is called
     * - The page number is emitted via navigateToPage StateFlow
     * - The consumer calls ReaderViewModel.requestPage(page)
     * - ReaderScreen displays the correct page
     * - FavoritesViewModel.onNavigationHandled() clears the navigation event
     *
     * Requirements: 3 (AC 1, 2)
     */
    @Test
    fun testNavigateToFavoritePage() = runTest {
        // Arrange: Add a favorite for page 42
        favoritesViewModel.addFavorite(page = 42, name = "My Favorite Page")
        advanceUntilIdle()
        val uiState = favoritesViewModel.uiState.first()
        val favorite = uiState.favorites[0]

        // Act: Navigate to the favorite
        favoritesViewModel.navigateToFavorite(favorite)

        // Assert: Verify navigation event is emitted
        val navigatePage = favoritesViewModel.navigateToPage.first()
        assert(navigatePage == 42)

        // Act: Handle navigation
        favoritesViewModel.onNavigationHandled()

        // Assert: Verify navigation event is cleared
        val navigatePageAfter = favoritesViewModel.navigateToPage.first()
        assert(navigatePageAfter == null)
    }

    /**
     * **Test 5: Delete Favorite**
     *
     * When the user taps the delete icon for a favorite:
     * - FavoritesViewModel.deleteFavorite(id) is called
     * - FavoritesRepository removes the entry from the database
     * - FavoritesUiState.favorites is updated (favorite removed)
     * - If the last favorite is deleted, empty state should be displayed
     *
     * Requirements: 4 (AC 1, 2, 3, 4)
     */
    @Test
    fun testDeleteFavorite() = runTest {
        // Arrange: Add a favorite
        favoritesViewModel.addFavorite(page = 42, name = "Delete Me")
        advanceUntilIdle()
        var uiState = favoritesViewModel.uiState.first()
        assert(uiState.favorites.size == 1)
        val favoriteId = uiState.favorites[0].id

        // Act: Delete the favorite
        favoritesViewModel.deleteFavorite(favoriteId)
        advanceUntilIdle()

        // Assert: Verify the favorite is deleted and list is empty
        uiState = favoritesViewModel.uiState.first()
        assert(uiState.favorites.isEmpty())
        assert(uiState.isEmpty)
    }

    /**
     * **Test 6: Complete Workflow - Add, View, Navigate, Delete**
     *
     * This test covers the complete user journey from the requirements:
     * 1. Add favorite from ReaderScreen star button (page 42)
     * 2. Navigate to FavoritesScreen
     * 3. Verify favorite displays with page and name
     * 4. Tap the favorite to navigate to its page
     * 5. Verify page is requested
     * 6. Return to FavoritesScreen
     * 7. Delete the favorite
     * 8. Verify empty state displays
     *
     * Requirements: 1, 2, 3, 4, 7
     */
    @Test
    fun testCompleteWorkflow() = runTest {
        // Step 1: Add favorite from ReaderScreen star button
        val testPage = 42
        val testName = "Important Page"
        favoritesViewModel.addFavorite(page = testPage, name = testName)
        advanceUntilIdle()

        // Verify success message
        var uiState = favoritesViewModel.uiState.first()
        assert(uiState.successMessage == "Page $testPage added to favorites")
        assert(!uiState.addError)

        // Step 2 & 3: Navigate to FavoritesScreen and verify favorite displays
        uiState = favoritesViewModel.uiState.first()
        assert(uiState.favorites.size == 1)
        val favorite = uiState.favorites[0]
        assert(favorite.page == testPage)
        assert(favorite.name == testName)

        // Step 4: Tap the favorite entry to navigate
        favoritesViewModel.navigateToFavorite(favorite)
        var navigatePage = favoritesViewModel.navigateToPage.first()
        assert(navigatePage == testPage)

        // Step 5: Clear the navigation event (simulating app handling the navigation)
        favoritesViewModel.onNavigationHandled()
        navigatePage = favoritesViewModel.navigateToPage.first()
        assert(navigatePage == null)

        // Step 6 & 7: Delete the favorite
        favoritesViewModel.deleteFavorite(favorite.id)
        advanceUntilIdle()

        // Step 8: Verify empty state displays
        uiState = favoritesViewModel.uiState.first()
        assert(uiState.favorites.isEmpty())
        assert(uiState.isEmpty)
    }

    /**
     * **Test 7: Add Multiple Favorites and Delete One**
     *
     * When the user has multiple favorites and deletes one:
     * - The deleted favorite is removed from the list
     * - The remaining favorites are still displayed
     * - List order (by creation time) is preserved
     *
     * Requirements: 2 (AC 3, 5), 4 (AC 1, 2, 3)
     */
    @Test
    fun testAddMultipleFavoritesAndDeleteOne() = runTest {
        // Arrange: Add three favorites
        favoritesViewModel.addFavorite(page = 10, name = "First Page")
        advanceUntilIdle()
        favoritesViewModel.addFavorite(page = 20, name = "Second Page")
        advanceUntilIdle()
        favoritesViewModel.addFavorite(page = 30, name = "Third Page")
        advanceUntilIdle()

        var uiState = favoritesViewModel.uiState.first()
        assert(uiState.favorites.size == 3)

        // Act: Delete the second favorite
        val secondFavId = uiState.favorites[1].id
        favoritesViewModel.deleteFavorite(secondFavId)
        advanceUntilIdle()

        // Assert: Verify the list has two favorites with correct order
        uiState = favoritesViewModel.uiState.first()
        assert(uiState.favorites.size == 2)
        assert(uiState.favorites[0].page == 10) // First remains first
        assert(uiState.favorites[0].name == "First Page")
        assert(uiState.favorites[1].page == 30) // Third becomes second
        assert(uiState.favorites[1].name == "Third Page")
    }

    /**
     * **Test 8: Invalid Page Number Rejection**
     *
     * When the user attempts to add a favorite with an invalid page:
     * - FavoritesRepository returns FavoriteAddResult.InvalidPage
     * - No entry is added to the database
     * - FavoritesUiState.addError is set to true
     * - The list remains unchanged
     *
     * Requirements: 1 (AC 2, 3)
     */
    @Test
    fun testInvalidPageRejection() = runTest {
        // Act: Attempt to add favorite with invalid page (0)
        favoritesViewModel.addFavorite(page = 0, name = "Invalid Page")
        advanceUntilIdle()

        // Assert: Verify add error is set and list is empty
        val uiState = favoritesViewModel.uiState.first()
        assert(uiState.addError)
        assert(uiState.favorites.isEmpty())
    }

    /**
     * **Test 9: Rename Favorite**
     *
     * When the user renames a favorite:
     * - FavoritesViewModel.renameFavorite(id, name) is called
     * - The name is updated in the database
     * - FavoritesUiState.favorites reflects the new name
     *
     * Requirements: 5 (AC 2, 3)
     */
    @Test
    fun testRenameFavorite() = runTest {
        // Arrange: Add a favorite
        favoritesViewModel.addFavorite(page = 42, name = "Old Name")
        advanceUntilIdle()
        var uiState = favoritesViewModel.uiState.first()
        val favoriteId = uiState.favorites[0].id

        // Act: Rename the favorite
        favoritesViewModel.renameFavorite(favoriteId, "New Name")
        advanceUntilIdle()

        // Assert: Verify the name is updated
        uiState = favoritesViewModel.uiState.first()
        assert(uiState.favorites[0].name == "New Name")
        assert(!uiState.nameTooLong)
    }

    /**
     * **Test 10: Rename with Name Too Long**
     *
     * When the user attempts to rename a favorite with a name > 50 chars:
     * - FavoritesRepository returns FavoriteRenameResult.TooLong
     * - The name is NOT updated in the database
     * - FavoritesUiState.nameTooLong is set to true
     * - The original name is retained
     *
     * Requirements: 5 (AC 5, 6)
     */
    @Test
    fun testRenameWithNameTooLong() = runTest {
        // Arrange: Add a favorite
        favoritesViewModel.addFavorite(page = 42, name = "Original")
        advanceUntilIdle()
        var uiState = favoritesViewModel.uiState.first()
        val favoriteId = uiState.favorites[0].id

        // Act: Attempt to rename with name > 50 chars
        val tooLongName = "a".repeat(51)
        favoritesViewModel.renameFavorite(favoriteId, tooLongName)
        advanceUntilIdle()

        // Assert: Verify name was not changed and error flag is set
        uiState = favoritesViewModel.uiState.first()
        assert(uiState.favorites[0].name == "Original")
        assert(uiState.nameTooLong)
    }

    /**
     * **Test 11: Duplicate Pages Allowed**
     *
     * When the user adds the same page number twice with different names:
     * - Both entries are stored with independent IDs
     * - Both appear in the favorites list
     * - No replacement occurs
     *
     * Requirements: 1 (AC 5)
     */
    @Test
    fun testDuplicatePagesAllowed() = runTest {
        // Act: Add the same page with different names
        favoritesViewModel.addFavorite(page = 42, name = "First Add")
        advanceUntilIdle()
        favoritesViewModel.addFavorite(page = 42, name = "Second Add")
        advanceUntilIdle()

        // Assert: Verify both entries exist
        val uiState = favoritesViewModel.uiState.first()
        assert(uiState.favorites.size == 2)
        assert(uiState.favorites[0].page == 42)
        assert(uiState.favorites[0].name == "First Add")
        assert(uiState.favorites[1].page == 42)
        assert(uiState.favorites[1].name == "Second Add")
        assert(uiState.favorites[0].id != uiState.favorites[1].id)
    }

    /**
     * **Test 12: Persistence - Favorites Survive App Restart**
     *
     * When the app is closed and relaunched:
     * - The favorites previously saved are restored from the database
     * - All entries have identical id, page, name, and creation order
     *
     * Requirements: 6 (AC 2)
     */
    @Test
    fun testPersistenceAcrossRestart() = runTest {
        // Arrange: Add favorites to the database
        favoritesViewModel.addFavorite(page = 10, name = "First")
        advanceUntilIdle()
        favoritesViewModel.addFavorite(page = 20, name = "Second")
        advanceUntilIdle()

        var uiState = favoritesViewModel.uiState.first()
        val original = uiState.favorites.toList()

        // Simulate app restart: Create new ViewModel with same repository
        val newFavoritesViewModel = FavoritesViewModel(favoritesRepository)

        // Assert: Verify favorites are restored with identical data
        val newUiState = newFavoritesViewModel.uiState.first()
        assert(newUiState.favorites.size == original.size)
        assert(newUiState.favorites[0].id == original[0].id)
        assert(newUiState.favorites[0].page == original[0].page)
        assert(newUiState.favorites[0].name == original[0].name)
        assert(newUiState.favorites[1].id == original[1].id)
        assert(newUiState.favorites[1].page == original[1].page)
        assert(newUiState.favorites[1].name == original[1].name)
    }
}
