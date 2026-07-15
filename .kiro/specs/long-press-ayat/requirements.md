# Requirements Document

## Introduction

This feature adds long-press (hold-press) gesture recognition to the Quran reader screen. When a user presses and holds on a page image, the system determines which ayat was pressed using bounding-box data from `bbox.json`, then presents a floating context menu with two actions: view the ayat's Indonesian translation or save the ayat as a favorite. The feature also migrates the existing Favorites system from page-based storage to surat+ayat-based storage.

## Glossary

- **AyatBbox**: A bounding-box record for a single ayat on a Quran page; contains `id`, `x`, `y`, `width`, `height`, `surat`, and `ayat` fields in pixel coordinates of the original Mushaf PNG.
- **BboxRepository**: The repository interface responsible for loading and querying `bbox.json` from app assets.
- **BboxIndex**: The in-memory map of page number → list of `AyatBbox` entries, derived from `bbox.json`.
- **Hit-test**: The coordinate-mapping operation that converts a touch position on the rendered image to a position in original PNG pixel space, then finds which `AyatBbox` (if any) contains that point.
- **AyatContextMenu**: The floating overlay Composable that appears after a successful long-press hit-test and presents the Translation and Favorite action icons.
- **AyatRef**: A (surat, ayat) pair that uniquely identifies one verse in the Quran.
- **LongPressAyatViewModel**: The ViewModel responsible for bbox loading, hit-testing, translation triggering, and favorites triggering.
- **FavoriteEntry**: The domain model representing one saved favorite; after this feature it stores surat and ayat instead of page.
- **FavoritesRepository**: The domain repository interface for CRUD operations on user-saved favorites.
- **ReaderScreen**: The Compose screen that renders Quran page images and hosts gesture detection.
- **ContentScale**: The Compose `ContentScale` mode applied to the page image (Fit in portrait, FillWidth in landscape).
- **OriginalImageSize**: The pixel dimensions of the source Mushaf PNG (fixed at 1200 × 1754 px, the dimensions used when bbox coordinates were generated).

---

## Requirements

### Requirement 1: Copy bbox.json to App Assets

**User Story:** As a developer, I want `bbox.json` bundled with the app, so that the app can resolve touches to ayat references at runtime without a network connection.

#### Acceptance Criteria

1. THE BboxRepository SHALL load `bbox.json` from the app's `assets/` folder at runtime.
2. WHEN `bbox.json` is absent, unreadable, or contains malformed JSON, THE BboxRepository SHALL return an empty index without throwing an unhandled exception.
3. THE BboxIndex SHALL be parsed once and cached in memory for the lifetime of the process.

---

### Requirement 2: Bounding-Box Data Model

**User Story:** As a developer, I want a typed domain model for bbox data, so that hit-testing is type-safe and easy to reason about.

#### Acceptance Criteria

1. THE System SHALL define an `AyatBbox` data class with fields: `id: Int`, `x: Int`, `y: Int`, `width: Int`, `height: Int`, `surat: Int`, `ayat: Int`.
2. THE System SHALL define a `BboxPage` type as a list of `AyatBbox` records for one page.
3. THE BboxRepository SHALL expose a `bboxesForPage(page: Int): List<AyatBbox>` method that returns the bounding boxes for the given page, or an empty list if none exist.
4. IF `page` is outside the range 1–604, THEN THE BboxRepository SHALL return an empty list.

---

### Requirement 3: Long-Press Gesture Detection

**User Story:** As a reader, I want to long-press on any ayat in the reader, so that I can quickly access translation or favorite actions for that ayat.

#### Acceptance Criteria

1. WHEN a user presses and holds on the page image for 500 ms or longer, THE ReaderScreen SHALL treat the gesture as a long-press.
2. WHEN a long-press is detected, THE ReaderScreen SHALL NOT also trigger the existing single-tap (top-bar toggle) or swipe (page change) behavior for the same touch event.
3. WHEN a long-press begins, THE ReaderScreen SHALL capture the touch position in screen-space coordinates relative to the rendered image bounds.
4. WHILE a long-press is in progress, THE ReaderScreen SHALL NOT navigate to the next or previous page.

---

### Requirement 4: Hit-Test Coordinate Mapping

**User Story:** As a reader, I want the app to correctly identify which ayat I pressed regardless of screen size or orientation, so that the context menu always refers to the right ayat.

#### Acceptance Criteria

1. WHEN a long-press position is captured, THE LongPressAyatViewModel SHALL map the screen-space position to original-image pixel space by scaling using the ratio of original image dimensions to rendered image dimensions.
2. WHEN the rendered image has any non-zero offset component in x or y (e.g. letterboxing in portrait Fit mode), THE LongPressAyatViewModel SHALL subtract that offset component before applying the scale factor.
3. WHEN the mapped position falls within the bounds of exactly one `AyatBbox` on the current page, THE LongPressAyatViewModel SHALL identify that bbox's `surat` and `ayat` as the pressed ayat.
4. WHEN the mapped position falls within the bounds of more than one overlapping `AyatBbox`, THE LongPressAyatViewModel SHALL select the first matching entry in the page's bbox list.
5. IF the mapped position falls outside all bounding boxes on the current page, THEN THE LongPressAyatViewModel SHALL produce no result and THE AyatContextMenu SHALL NOT be shown.
6. IF the current page has no bbox entries, THEN THE LongPressAyatViewModel SHALL produce no result and THE AyatContextMenu SHALL NOT be shown.

---

### Requirement 5: Floating Ayat Context Menu

**User Story:** As a reader, I want a small floating menu to appear near my finger when I long-press an ayat, so that I can choose what to do with it.

#### Acceptance Criteria

1. WHEN a long-press hit-test successfully identifies an ayat, THE ReaderScreen SHALL display the AyatContextMenu as a floating overlay near the press position.
2. THE AyatContextMenu SHALL contain exactly two action icons: a Translation icon (`Icons.Outlined.Language`) and a Favorite icon (`star-filled.png` when already favorited, `star-hollow.png` when not).
3. THE AyatContextMenu SHALL display the ayat reference (e.g. "Al-Fatiha 1:1" or "Surat 1 Ayat 1") as a label above the action icons.
4. WHEN the AyatContextMenu is visible and the user taps anywhere outside it, THE AyatContextMenu SHALL dismiss without performing any action.
5. WHEN the AyatContextMenu is visible and the user presses the back button, THE AyatContextMenu SHALL dismiss without performing any action.
6. THE AyatContextMenu SHALL NOT obscure the top app bar.
7. WHEN the AyatContextMenu is positioned near the edge of the screen, THE AyatContextMenu SHALL adjust its position so it remains fully within the visible screen area.

---

### Requirement 6: Translation Action

**User Story:** As a reader, I want to view the Indonesian translation of an ayat I long-pressed, so that I can understand its meaning immediately.

#### Acceptance Criteria

1. WHEN the user taps the Translation icon in the AyatContextMenu, THE AyatContextMenu SHALL dismiss.
2. WHEN the Translation icon is tapped, THE LongPressAyatViewModel SHALL call `TranslationViewModel.loadSingleAyat(surat, ayat)` with the identified ayat reference.
3. WHEN the Translation icon is tapped, THE ReaderScreen SHALL display the existing single-ayat translation sheet (the same `SingleAyatUiState`-backed sheet used elsewhere in the app).
4. IF the translation for the identified ayat is unavailable, THEN THE ReaderScreen SHALL display the existing `SingleAyatUiState.Unavailable` UI state.

---

### Requirement 7: Favorite Action

**User Story:** As a reader, I want to save an ayat I long-pressed as a favorite, so that I can return to it later.

#### Acceptance Criteria

1. WHEN the user taps the Favorite icon in the AyatContextMenu, THE AyatContextMenu SHALL dismiss.
2. WHEN the Favorite icon is tapped and the ayat is NOT already favorited, THE LongPressAyatViewModel SHALL call `FavoritesRepository.add(surat, ayat, name = null)` to create a new favorite.
3. WHEN the Favorite icon is tapped and the ayat IS already favorited, THE LongPressAyatViewModel SHALL call `FavoritesRepository.delete(id)` to remove the existing favorite (toggle behavior).
4. WHEN a favorite is successfully added via the context menu, THE ReaderScreen SHALL show a brief snackbar confirmation: "Ayat added to favorites."
5. WHEN a favorite is successfully removed via the context menu, THE ReaderScreen SHALL show a brief snackbar confirmation: "Ayat removed from favorites."
6. IF `FavoritesRepository.add` returns `FavoriteAddResult.DatabaseError`, THEN THE ReaderScreen SHALL show the snackbar: "Could not save favorite. Please try again."
7. THE Favorite icon in the AyatContextMenu SHALL reflect the current favorited state of the pressed ayat at the moment the menu is shown.

---

### Requirement 8: Migrate Favorites to Surat+Ayat

**User Story:** As a developer, I want favorites to be identified by surat and ayat instead of page number, so that the Favorite action from the context menu stores a meaningful, page-independent reference.

#### Acceptance Criteria

1. THE System SHALL update `FavoriteEntry` to replace the `page: Int` field with `surat: Int` and `ayat: Int` fields.
2. THE FavoritesRepository `add` method SHALL accept `surat: Int` and `ayat: Int` instead of `page: Int`.
3. IF `surat` is outside 1–114 or `ayat` is less than 1, THEN THE FavoritesRepository SHALL return `FavoriteAddResult.InvalidAyat`.
4. THE System SHALL update the Room `FavoriteEntity` table schema to store `surat` and `ayat` columns instead of `page`.
5. THE System SHALL increment the Room database version and apply a destructive migration (acceptable per project convention).
6. THE `FavoritesRepository.list()` Flow SHALL emit `FavoriteEntry` items with `surat` and `ayat` fields.
7. THE FavoritesViewModel `isPageFavorited(page: Int)` method SHALL be replaced with `isAyatFavorited(surat: Int, ayat: Int): Boolean`.
8. THE FavoritesScreen SHALL display "Surat X, Ayat Y" as the supporting text for each favorite row instead of "Page N".
9. THE FavoritesViewModel `navigateToFavorite(entry: FavoriteEntry)` SHALL use `TranslationViewModel` or `QuranIndexRepository` to resolve the page for the favorited ayat and navigate to it.

---

### Requirement 9: Name Rules for Ayat Favorites

**User Story:** As a user, I want my ayat favorites to be named sensibly by default, so that the favorites list is easy to scan.

#### Acceptance Criteria

1. WHEN a favorite is added with a null, empty, or whitespace-only name, THE FavoritesRepository SHALL assign the default name `"Surat {surat}, Ayat {ayat}"`.
2. WHEN a favorite is renamed to empty or whitespace, THE FavoritesRepository SHALL restore the default name `"Surat {surat}, Ayat {ayat}"`.
3. WHEN a name of 1–50 trimmed characters is supplied, THE FavoritesRepository SHALL store it verbatim.
4. IF a name exceeds 50 trimmed characters, THEN THE FavoritesRepository SHALL return `FavoriteRenameResult.TooLong` and leave the previous name unchanged.

---

### Requirement 10: Integration of LongPressAyatViewModel into Reader

**User Story:** As a developer, I want the long-press feature to be cleanly integrated into the existing reader architecture, so that it follows the same MVVM patterns as the rest of the app.

#### Acceptance Criteria

1. THE System SHALL create a `LongPressAyatViewModel` that owns bbox loading, hit-test logic, and the `AyatContextMenuState`.
2. THE LongPressAyatViewModel SHALL expose a `StateFlow<AyatContextMenuState>` where `AyatContextMenuState` is a sealed interface with `Hidden` and `Visible(ayatRef, position, isFavorited)` states.
3. THE LongPressAyatViewModel SHALL be instantiated via the existing `ViewModelFactory`.
4. THE ReaderScreen SHALL receive the `LongPressAyatViewModel` as a parameter and render the `AyatContextMenu` based on its state.
5. WHEN the reader navigates to a new page, THE LongPressAyatViewModel SHALL dismiss any visible AyatContextMenu.
