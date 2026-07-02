# Implementation Plan: Favorites Feature

## Overview

This implementation plan converts the Favorites feature design into discrete, executable coding tasks. The feature adds unlimited user-saved favorite pages with optional custom names to the Quranku Android app, following the same layered architecture as the existing Bookmarks feature.

Implementation proceeds through five phases:

1. **Foundation Setup**: Domain models, repository interfaces, and room DAOs
2. **Repository Implementation**: Room-backed persistence with name validation
3. **ViewModel & State Management**: UI state, CRUD coordination, navigation events
4. **UI Components**: FavoritesScreen and integration points
5. **Integration & Testing**: Wiring together all layers, property-based tests, unit tests

---

## Tasks

- [x] 1. Set up domain layer and data models
  - Create FavoriteEntry data class (domain model)
  - Create AddResult, DeleteResult, RenameResult sealed interfaces
  - Create FavoritesRepository interface with list(), add(), delete(), rename() contracts
  - _Requirements: 1.1–1.8, 4.1–4.6, 5.2–5.7, 6.1–6.5_

- [x] 2. Create Room entities and data access layer
  - Create FavoriteEntity Room entity with id, page, name, createdAt columns
  - Create toDomain() extension function for FavoriteEntity → FavoriteEntry mapping
  - Create FavoritesDao with observeAll(), insert(), deleteById(), updateName(), getById() methods
  - Add @Query annotations for ORDER BY created_at ASC and conditional updates
  - _Requirements: 1.1–1.8, 2.3, 4.2, 6.1, 6.2_

- [x] 3. Create FavoritesRepositoryImpl with name validation logic
  - Implement FavoritesRepository.list() to emit Flow<List<FavoriteEntry>> from DAO
  - Implement page validation (1–604 range check) for add operations
  - Implement name validation rules: empty/whitespace → "Page {page}", 1–50 chars → verbatim, >50 chars → rejection or default
  - Create helper methods applyNameRulesOrDefault() and applyNameRulesForRename()
  - _Requirements: 1.2, 1.3, 1.5, 1.6, 5.2, 5.4, 5.5_

- [x] 4. Implement FavoritesRepositoryImpl.add() method
  - Validate page is in range 1–604; return InvalidPage if not
  - Apply name rules to resolve input name to final stored name
  - Insert FavoriteEntity into DAO and return Added(entry) on success
  - Catch exceptions and return DatabaseError
  - _Requirements: 1.1–1.8_

- [x] 5. Implement FavoritesRepositoryImpl.delete() method
  - Call dao.deleteById(id) without pre-checking existence (silent no-op if missing)
  - Return Deleted on success
  - Catch exceptions and return DatabaseError
  - _Requirements: 4.1–4.6_

- [x] 6. Implement FavoritesRepositoryImpl.rename() method
  - Query existing entry via dao.getById(id) to validate existence and extract page number
  - Apply rename-specific name rules: empty → default "Page {page}", 1–50 → verbatim, >50 → null (TooLong)
  - Return TooLong without updating database if name exceeds 50 chars
  - Call dao.updateName() and return Renamed(updated) on success
  - Catch exceptions and return DatabaseError
  - _Requirements: 5.2–5.5, 5.7_

- [ ]* 6.1 Write property test for page range validation (Property 1)
  - **Property 1: Add Constraint Enforcement**
  - **Validates: Requirement 1 (AC 2, 3)**
  - Use fast-check to generate pages < 1 and > 604; verify add() returns InvalidPage and database count unchanged
  - Verify list() emits identical list before and after invalid add attempt

- [ ]* 6.2 Write property test for duplicate page handling (Property 2)
  - **Property 2: Duplicate Pages Allowed**
  - **Validates: Requirement 1 (AC 5)**
  - Generate multiple adds with same page; verify each creates unique entry with different ids
  - Verify entry count increments correctly

- [ ]* 6.3 Write unit tests for FavoritesRepositoryImpl
  - Test add() with valid and invalid pages
  - Test add() with various name inputs (null, empty, whitespace, 1–50 chars, >50 chars)
  - Test delete() for existing and non-existing ids
  - Test rename() for valid renames and name > 50 chars rejection
  - _Requirements: 1, 4, 5_

- [x] 7. Create FavoritesUiState data class with reactive properties
  - Add favorites list, addError, deleteError, nameTooLong, successMessage fields
  - Add isEmpty computed property
  - _Requirements: 2.3, 2.4, 4.6, 5.6_

- [x] 8. Create FavoritesViewModel with initialization and state management
  - Initialize _uiState with empty FavoritesUiState
  - Launch collection of repository.list() in init block; update _uiState.favorites on emit
  - Handle repository Flow errors gracefully without crashing
  - Expose uiState StateFlow to UI layer
  - _Requirements: 1.4, 6.3, 6.4, 6.5_

- [x] 9. Implement FavoritesViewModel.addFavorite() method
  - Call repository.add(page, name) in viewModelScope.launch
  - On AddResult.Added: update addError = false, emit successMessage snackbar with "Page {page} added to favorites"
  - On InvalidPage or DatabaseError: set addError = true
  - _Requirements: 1.1, 1.4, 1.7, 1.8, 7.5_

- [x] 10. Implement FavoritesViewModel.deleteFavorite() method
  - Call repository.delete(id) in viewModelScope.launch
  - On DeleteResult.Deleted: update deleteError = false
  - On DatabaseError: set deleteError = true
  - _Requirements: 4.1, 4.2, 4.6_

- [x] 11. Implement FavoritesViewModel.renameFavorite() method
  - Call repository.rename(id, name) in viewModelScope.launch
  - On RenameResult.Renamed: set nameTooLong = false
  - On RenameResult.TooLong: set nameTooLong = true (retain previous name)
  - On DatabaseError: set deleteError = true
  - _Requirements: 5.2, 5.3, 5.5, 5.6_

- [x] 12. Implement FavoritesViewModel error dismissal methods
  - Create clearAddError() to set addError = false
  - Create clearDeleteError() to set deleteError = false
  - Create clearNameTooLong() to set nameTooLong = false
  - Create clearSuccessMessage() to set successMessage = null
  - _Requirements: 1.8, 4.6, 5.6, 5.7_

- [x] 13. Implement FavoritesViewModel navigation event methods
  - Create _navigateToPage MutableStateFlow<Int?> and expose as navigateToPage StateFlow
  - Implement navigateToFavorite(entry) to emit page if in range 1–604
  - Implement onNavigationHandled() to reset _navigateToPage to null
  - _Requirements: 3.1, 3.2, 3.5_

- [ ]* 13.1 Write property test for reactive list emission (Property 3)
  - **Property 3: Reactive List Emission**
  - **Validates: Requirement 6 (AC 3, 4, 5)**
  - Generate sequences of add/delete/rename operations
  - Verify list() Flow emits after each successful operation
  - Verify emitted lists reflect exact state of each operation

- [ ]* 13.2 Write unit tests for FavoritesViewModel
  - Test uiState initialization with empty list
  - Test addFavorite() sets addError on invalid page
  - Test addFavorite() emits successMessage on success
  - Test deleteFavorite() and deleteError flag
  - Test renameFavorite() and nameTooLong flag
  - Test navigateToFavorite() emits page and rejects invalid pages (Requirement 3.5)
  - Test onNavigationHandled() clears navigation event
  - Test all error dismissal methods clear corresponding flags
  - _Requirements: 1, 3, 4, 5, 7_

- [x] 14. Create FavoritesScreen composable
  - Create top-level @Composable function accepting FavoritesViewModel
  - Create state collectors: favoritesUiState, navigateToPage using collectAsState()
  - Handle navigation event: when navigateToPage is not null, call onNavigationHandled() and navigate to ReaderScreen with page
  - _Requirements: 2.1, 3.1, 3.2, 3.3_

- [x] 15. Implement FavoritesScreen empty state UI
  - Create empty state composable that displays "No favorites yet" message
  - Display empty state conditionally when uiState.isEmpty
  - _Requirements: 2.4_

- [x] 16. Implement FavoritesScreen favorites list display
  - Create LazyColumn or LazyVerticalGrid displaying all favorites
  - For each FavoriteEntry display: page number and name concurrently visible in same row
  - Order by creation time (oldest first) as provided by ViewModel
  - _Requirements: 2.3, 2.5_

- [x] 17. Implement FavoritesScreen interaction row for each favorite
  - For each favorite row, add three action buttons: rename icon, delete icon, navigation tap
  - Tapping row or navigation button calls viewModel.navigateToFavorite(entry)
  - Tapping delete icon calls viewModel.deleteFavorite(id)
  - Tapping rename icon expands inline rename input or opens dialog
  - _Requirements: 4.1, 5.1_

- [x] 18. Implement FavoritesScreen rename input field
  - Create inline text input field pre-filled with current favorite name
  - On submit: call viewModel.renameFavorite(id, newName) and dismiss input
  - On dismiss (back press or cancel): dismiss input without calling rename
  - Display validation error "Name must be 50 characters or fewer" when nameTooLong is true
  - _Requirements: 5.1, 5.6_

- [x] 19. Implement FavoritesScreen error messages
  - Display snackbar or inline error "Could not save favorite. Please try again." when addError is true
  - Display snackbar or inline error "Could not delete favorite. Please try again." when deleteError is true
  - Call viewModel.clearAddError() and viewModel.clearDeleteError() when snackbar dismissed
  - _Requirements: 1.8, 4.6_

- [x] 20. Implement FavoritesScreen success message
  - Display snackbar with message from uiState.successMessage when not null
  - Call viewModel.clearSuccessMessage() when snackbar dismissed
  - _Requirements: 7.5_

- [x] 21. Integrate FavoritesScreen with HomeScreen
  - Add Favorites_Icon button to HomeScreen
  - On tap, navigate to FavoritesScreen (not pushing if already active per Requirement 2 AC 2)
  - _Requirements: 2.1, 7.1_

- [x] 22. Integrate FavoritesScreen with ReaderScreen
  - Add Star_Button to ReaderScreen top bar
  - On tap, capture current page number from ReaderViewModel
  - Call favoritesViewModel.addFavorite(currentPage)
  - Handle success: show snackbar "Page {page} added to favorites" and navigate to FavoritesScreen
  - Handle error: show snackbar "Could not save favorite. Please try again." without navigating
  - _Requirements: 1.1, 7.2, 7.3, 7.4, 7.5, 7.6_

- [x] 23. Create and register Room database schema
  - Create or update existing AppDatabase to include FavoritesDao
  - Add Room migration if adding to existing database schema
  - Ensure "favorites" table is created on first run
  - _Requirements: 6.1, 6.2_

- [ ]* 23.1 Write property test for name validation (Property 4, 5)
  - **Property 4: Name Validation on Rename**
  - **Validates: Requirement 5 (AC 5)**
  - Generate names > 50 chars; verify rename() returns TooLong and previous name retained
  - Verify database unchanged after TooLong result

- [ ]* 23.2 Write property test for empty string default (Property 5)
  - **Property 5: Empty String Defaults**
  - **Validates: Requirement 5 (AC 4)**
  - Generate empty, null, and whitespace-only names for add and rename
  - Verify stored name is "Page {page}"

- [ ]* 23.3 Write property test for persistence across restart (Property 6)
  - **Property 6: Persistence Across Restart**
  - **Validates: Requirement 6 (AC 2)**
  - Create favorites, read from repository.list(), close app simulation, reopen
  - Verify all favorites restored with identical count, id, page, name, creation order
  - (Note: May require app instrumentation test or integration test harness)

- [x] 24. Checkpoint - Ensure all core functionality is implemented and tested
  - Verify all domain models, repository, ViewModel, and UI components are created
  - Verify unit tests pass for repository and ViewModel
  - Ensure property tests compile and execute
  - Ask the user if questions arise.

- [x] 25. Integration test: Add → View → Navigate → Delete workflow
  - Write instrumentation test covering full user journey
  - Add favorite from ReaderScreen star button
  - Navigate to FavoritesScreen
  - Verify favorite displays with correct page and name
  - Navigate to favorite page via tap
  - Verify ReaderScreen loads correct page
  - Return to FavoritesScreen and delete favorite
  - Verify empty state displays
  - _Requirements: 1, 2, 3, 4, 7_

- [ ]* 25.1 Write unit test for ReaderScreen Star_Button integration
  - Test star button passes current page to favoritesViewModel.addFavorite()
  - Test success triggers navigation to FavoritesScreen
  - Test error prevents navigation but displays error snackbar
  - _Requirements: 7.2, 7.3, 7.4_

- [ ]* 25.2 Write unit test for HomeScreen Favorites_Icon integration
  - Test Favorites_Icon navigates to FavoritesScreen
  - Test navigation stack behavior (Requirement 2 AC 2)
  - _Requirements: 2.1, 2.2, 7.1_

- [x] 26. Final checkpoint - Ensure all tests pass and feature is complete
  - Run full test suite including property tests, unit tests, and integration tests
  - Verify no compilation errors or lint violations
  - Confirm all requirements are met per checklist
  - Ask the user if questions arise.

---

## Notes

- Tasks marked with `*` are optional and can be skipped for an MVP, but are recommended for comprehensive validation of correctness properties.
- All tasks reference specific requirements for traceability to requirements.md.
- Domain layer (FavoriteEntry, FavoritesRepository interface) established first in tasks 1–2 to enable all downstream implementations.
- Repository implementation (tasks 3–6) provides the persistence and validation backbone.
- ViewModel (tasks 7–13) coordinates business logic and state management.
- UI layer (tasks 14–22) implements screens and user interactions.
- Room database schema (task 23) is created last to avoid dependency issues.
- Checkpoints (tasks 24, 26) ensure incremental validation and allow user feedback before proceeding.
- Property-based tests validate universal correctness properties; unit tests validate specific examples and edge cases.

---

## Task Dependency Graph

```json
{
  "waves": [
    { "id": 0, "tasks": ["1", "2"] },
    { "id": 1, "tasks": ["3", "7"] },
    { "id": 2, "tasks": ["4", "5", "6"] },
    { "id": 3, "tasks": ["6.1", "6.2", "6.3"] },
    { "id": 4, "tasks": ["8", "9", "10", "11", "12", "13"] },
    { "id": 5, "tasks": ["13.1", "13.2"] },
    { "id": 6, "tasks": ["14", "15", "16", "17", "18", "19", "20"] },
    { "id": 7, "tasks": ["21", "22", "23"] },
    { "id": 8, "tasks": ["23.1", "23.2", "23.3"] },
    { "id": 9, "tasks": ["25", "25.1", "25.2"] }
  ]
}
```

