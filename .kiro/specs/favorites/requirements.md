# Requirements Document

## Introduction

The Favorites feature allows readers of the Quranku Android app to save, name, navigate to, and manage a list of favorite Quran pages. A favorite captures the current reading page number and an optional user-supplied label.

Favorites can be accessed from two entry points: the Favorites button on the HomeScreen, and a star icon in the top bar of the ReaderScreen. The Favorites section presents a list of all saved favorites and supports adding, renaming, and deleting individual entries.

The feature follows the same architectural patterns as the existing Bookmarks feature: a domain repository interface, a Room-backed implementation, a ViewModel exposing StateFlow-based UI state, and Jetpack Compose screens.

---

## Glossary

- **Favorite**: A saved record consisting of a page number (1–604) and a user-editable name.
- **Favorites_List**: The ordered collection of all Favorite entries stored by the user.
- **FavoriteEntry**: The domain model representing one saved Favorite (id, page, name).
- **FavoritesScreen**: The full-screen Compose destination that displays the Favorites_List and its management controls.
- **FavoritesViewModel**: The ViewModel that owns FavoritesUiState and delegates persistence to FavoritesRepository.
- **FavoritesRepository**: The domain repository interface for CRUD operations on Favorites.
- **FavoritesRepositoryImpl**: The Room-backed implementation of FavoritesRepository.
- **ReaderScreen**: The existing full-screen Quran page viewer.
- **HomeScreen**: The existing app home screen.
- **Star_Button**: The icon button in the ReaderScreen top bar that saves the current page as a Favorite and opens FavoritesScreen.
- **Favorites_Icon**: The circle icon button on HomeScreen that navigates to FavoritesScreen.

---

## Requirements

### Requirement 1: Add a Favorite

**User Story:** As a reader, I want to save the current page as a favorite so that I can quickly return to pages I find important.

#### Acceptance Criteria

1. WHEN the reader taps the Star_Button in the ReaderScreen top bar, THE FavoritesViewModel SHALL capture the page number displayed at the exact moment of the tap and pass it to FavoritesRepository.add with a default name of "Page {page}", regardless of any subsequent page navigation before processing completes.
2. WHEN FavoritesRepository.add is called, THE FavoritesRepository SHALL validate that the page number is in the range 1–604 before persisting the FavoriteEntry to the local on-disk Room database.
3. IF the supplied page number is outside 1–604, THEN THE FavoritesRepository SHALL reject the add operation and return an InvalidPage error result without writing to the database.
4. WHEN a Favorite is added successfully, THE FavoritesViewModel SHALL emit an updated Favorites_List containing the new entry via its StateFlow.
5. IF the same page number already exists in the Favorites_List, THEN THE FavoritesRepository SHALL add a second entry for that page rather than replacing the existing one.
6. THE FavoritesRepository SHALL enforce no application-level cap on the number of Favorite entries.
7. IF FavoritesRepository.add fails due to a database error, THEN THE FavoritesViewModel SHALL set an addError flag in FavoritesUiState to true.
8. WHEN the addError flag is true, THE FavoritesScreen SHALL display an error message "Could not save favorite. Please try again."

---

### Requirement 2: View Favorites List

**User Story:** As a reader, I want to see all my saved favorites in one place so that I can choose which page to navigate to.

#### Acceptance Criteria

1. WHEN the reader taps the Favorites_Icon on HomeScreen, THE App SHALL navigate to FavoritesScreen.
2. WHEN the reader taps the Star_Button on ReaderScreen and FavoritesScreen is already the active navigation destination, THE App SHALL emit no additional navigation event and SHALL NOT push a new FavoritesScreen instance onto the back stack.
3. WHILE FavoritesScreen is displayed, THE FavoritesViewModel SHALL expose the Favorites_List ordered by the timestamp at which each FavoriteEntry was persisted (oldest first) via its StateFlow.
4. WHEN the Favorites_List is empty, THE FavoritesScreen SHALL display a "No favorites yet" empty-state message.
5. WHEN the Favorites_List contains one or more entries, THE FavoritesScreen SHALL display each FavoriteEntry with both its name and its page number concurrently visible in the same row.
6. WHILE the user is on a screen other than FavoritesScreen, THE App SHALL NOT display the Favorites_List.

---

### Requirement 3: Navigate to a Favorite

**User Story:** As a reader, I want to tap a favorite entry to open that page in the reader so that I can resume reading from a saved page.

#### Acceptance Criteria

1. WHEN the reader taps a FavoriteEntry in FavoritesScreen, THE FavoritesViewModel SHALL emit a one-shot navigation event containing the FavoriteEntry's page number.
2. WHEN the navigation event is emitted, THE App SHALL call ReaderViewModel.requestPage with the emitted page number.
3. WHEN ReaderViewModel.requestPage has been called, THE App SHALL navigate to ReaderScreen as the active destination.
4. WHEN ReaderScreen becomes the active destination, THE App SHALL dismiss FavoritesScreen.
5. IF a FavoriteEntry's page number is outside 1–604, THEN THE App SHALL NOT call ReaderViewModel.requestPage and SHALL NOT navigate away from FavoritesScreen.

---

### Requirement 4: Delete a Favorite

**User Story:** As a reader, I want to remove a favorite I no longer need so that my list stays relevant.

#### Acceptance Criteria

1. WHEN the reader taps the delete icon on a FavoriteEntry row in FavoritesScreen, THE FavoritesViewModel SHALL call FavoritesRepository.delete with that FavoriteEntry's id.
2. WHEN FavoritesRepository.delete completes successfully, THE FavoritesRepository SHALL remove the entry from the Room database and emit an updated Favorites_List that no longer contains the deleted entry.
3. WHEN a FavoriteEntry is deleted and the Favorites_List still contains at least one entry, THE FavoritesScreen SHALL display the remaining entries without the deleted one.
4. WHEN the last FavoriteEntry is deleted successfully, THE FavoritesScreen SHALL display the empty-state message "No favorites yet".
5. IF the FavoriteEntry to delete does not exist in the database, THEN THE FavoritesRepository SHALL perform a no-op and return a success result without writing to or reading from the database.
6. IF FavoritesRepository.delete fails due to a database error, THEN THE FavoritesViewModel SHALL set a deleteError flag in FavoritesUiState and THE FavoritesScreen SHALL display an error message "Could not delete favorite. Please try again."

---

### Requirement 5: Rename a Favorite

**User Story:** As a reader, I want to give each favorite a meaningful name so that I can identify pages at a glance.

#### Acceptance Criteria

1. WHEN the reader taps the rename icon on a FavoriteEntry row in FavoritesScreen, THE FavoritesScreen SHALL present an inline input field pre-filled with the current name of that FavoriteEntry.
2. WHEN the reader submits a new name, THE FavoritesViewModel SHALL call FavoritesRepository.rename with the FavoriteEntry's id and the trimmed input string.
3. WHEN FavoritesRepository.rename completes successfully, THE FavoritesRepository SHALL persist the accepted trimmed name to the database and emit an updated Favorites_List in which the renamed FavoriteEntry shows the new name; the rename input SHALL be dismissed.
4. IF the reader submits an empty or whitespace-only string, THEN THE FavoritesViewModel SHALL call FavoritesRepository.rename with an empty string and THE FavoritesRepositoryImpl SHALL store the default name "Page {page}" for that FavoriteEntry.
5. IF FavoritesRepository.rename returns a TooLong result, THEN THE FavoritesViewModel SHALL set the nameTooLong error flag in FavoritesUiState to true AND THE FavoritesRepository SHALL retain the previous name in the database unchanged.
6. WHILE the nameTooLong error flag is true, THE FavoritesScreen SHALL display an inline validation error: "Name must be 50 characters or fewer."
7. WHEN the reader edits the name input field or dismisses the rename input, THE FavoritesViewModel SHALL reset the nameTooLong flag to false.

---

### Requirement 6: Persistence

**User Story:** As a reader, I want my favorites to persist across app restarts so that I do not lose saved pages.

#### Acceptance Criteria

1. THE FavoritesRepositoryImpl SHALL store all FavoriteEntry data in an on-disk (non-in-memory) Room database table named "favorites".
2. WHEN the app is closed and relaunched, THE FavoritesViewModel SHALL restore the Favorites_List from the Room database such that the count, id, page, name, and creation-time order of every FavoriteEntry are identical to those present before the app was closed.
3. WHEN a FavoriteEntry is added to the database, THE FavoritesRepositoryImpl SHALL emit an updated Favorites_List via its Flow.
4. WHEN a FavoriteEntry is deleted from the database, THE FavoritesRepositoryImpl SHALL emit an updated Favorites_List via its Flow.
5. WHEN a FavoriteEntry is renamed in the database, THE FavoritesRepositoryImpl SHALL emit an updated Favorites_List via its Flow.

---

### Requirement 7: Entry Points

**User Story:** As a reader, I want to reach my favorites from both the home screen and the reader so that the feature is always accessible.

#### Acceptance Criteria

1. WHEN the reader taps the Favorites_Icon on HomeScreen, THE App SHALL navigate to FavoritesScreen.
2. WHEN the reader taps the Star_Button in the ReaderScreen top bar, THE FavoritesViewModel SHALL call FavoritesRepository.add with the current page number.
3. WHEN FavoritesRepository.add completes successfully after a Star_Button tap, THE App SHALL navigate to FavoritesScreen.
4. IF FavoritesRepository.add fails after a Star_Button tap, THEN THE App SHALL display an error snackbar "Could not save favorite." and SHALL NOT navigate to FavoritesScreen.
5. WHEN FavoritesScreen is opened from ReaderScreen via the Star_Button and the save was successful, THE FavoritesScreen SHALL display a snackbar message "Page {page} added to favorites" for a short duration.
6. WHEN the reader presses the system back button or the back arrow while FavoritesScreen is active, THE App SHALL navigate back to the previous screen (HomeScreen or ReaderScreen).
