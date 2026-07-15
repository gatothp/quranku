# Implementation Plan: Long-Press Ayat

## Overview

Implement long-press gesture recognition on the Quran reader screen. A long-press hit-tests against bounding-box data to identify the pressed ayat, then shows a floating context menu with two actions: view translation or toggle favorite. The feature also migrates the Favorites system from page-based to surat+ayat-based storage.

Implementation language: **Kotlin** (Android, existing project).

---

## Tasks

- [x] 1. Copy `bbox.json` to app assets
  - Copy `files/bbox.json` → `app/src/main/assets/files/bbox.json`
  - Verify the file is accessible via `context.assets.open("files/bbox.json")` at runtime
  - _Requirements: 1.1_

- [x] 2. Create domain models for bbox and ayat reference
  - [x] 2.1 Create `AyatBbox` and `AyatRef` data classes
    - Create `app/src/main/java/com/quranku/app/domain/model/AyatBbox.kt`
    - Define `AyatBbox(id, x, y, width, height, surat, ayat: Int)` data class
    - Define `AyatRef(surat: Int, ayat: Int)` data class
    - _Requirements: 2.1, 2.2_

- [x] 3. Migrate `FavoriteEntry` and result types from page to surat+ayat
  - [x] 3.1 Update `domain/model/Favorite.kt`
    - Replace `page: Int` field with `surat: Int` and `ayat: Int` in `FavoriteEntry`
    - Add `FavoriteAddResult.InvalidAyat` variant; remove `InvalidPage`
    - Keep `FavoriteDeleteResult` and `FavoriteRenameResult` unchanged
    - _Requirements: 8.1, 8.3_

- [x] 4. Update `FavoritesRepository` interface
  - [x] 4.1 Rewrite `domain/repository/FavoritesRepository.kt`
    - Change `add(page, name)` → `add(surat: Int, ayat: Int, name: String?)`
    - Add `suspend fun isFavorited(surat: Int, ayat: Int): Boolean`
    - Add `suspend fun findBySuratAyat(surat: Int, ayat: Int): FavoriteEntry?`
    - Update KDoc: replace page-range rules with surat 1–114 / ayat ≥ 1 rules
    - _Requirements: 8.2, 8.3, 7.2, 7.3_

- [x] 5. Update Room `FavoriteEntity` and its mapper
  - [x] 5.1 Rewrite `data/room/FavoriteEntity.kt`
    - Replace `@ColumnInfo(name = "page") val page: Int` with `surat: Int` and `ayat: Int` columns
    - Update `toDomain()` extension to map `surat` and `ayat` fields
    - _Requirements: 8.4_

- [x] 6. Update `FavoritesDao` with new queries
  - [x] 6.1 Rewrite `data/room/FavoritesDao.kt`
    - Add `@Query("SELECT EXISTS(...WHERE surat=:surat AND ayat=:ayat)") suspend fun isFavorited(...)` 
    - Add `@Query("SELECT * FROM favorites WHERE surat=:surat AND ayat=:ayat LIMIT 1") suspend fun findBySuratAyat(...)`
    - Update `insert` to accept the new entity (no signature change, entity fields changed)
    - _Requirements: 8.4_

- [x] 7. Bump Room database version to 5
  - [x] 7.1 Update `data/room/AppDatabase.kt`
    - Change `version = 4` → `version = 5`
    - Keep `fallbackToDestructiveMigration()` — existing favorite rows are dropped (acceptable per project convention)
    - Add version 5 entry to version-history KDoc comment
    - _Requirements: 8.5_

- [x] 8. Update `FavoritesRepositoryImpl` for surat+ayat
  - [x] 8.1 Rewrite `data/FavoritesRepositoryImpl.kt`
    - Change `add(page, name)` → `add(surat, ayat, name)`: validate `surat in 1..114 && ayat >= 1`, return `InvalidAyat` otherwise
    - Update default name from `"Page $page"` → `"Surat $surat, Ayat $ayat"`
    - Update `rename` default name fallback to `"Surat $surat, Ayat $ayat"` (requires fetching surat+ayat from entity)
    - Implement `isFavorited(surat, ayat)`: delegate to `dao.isFavorited(surat, ayat)`
    - Implement `findBySuratAyat(surat, ayat)`: delegate to `dao.findBySuratAyat(...)?.toDomain()`
    - _Requirements: 8.2, 8.3, 9.1, 9.2, 9.3, 9.4_

  - [ ]* 8.2 Write unit tests for `FavoritesRepositoryImpl`
    - Test `add(surat, ayat, null)` stores default name `"Surat X, Ayat Y"` (Property 6)
    - Test `add` with surat=0 returns `InvalidAyat`; surat=115 returns `InvalidAyat`; ayat=0 returns `InvalidAyat`
    - Test `isFavorited` returns correct boolean after add/delete
    - Test `rename` with >50-char name returns `TooLong` and leaves name unchanged (Property 7)
    - _Requirements: 8.3, 9.1, 9.4_

- [x] 9. Update `FavoritesViewModel` for surat+ayat
  - [x] 9.1 Rewrite `viewmodel/FavoritesViewModel.kt`
    - Replace `isPageFavorited(page: Int): Boolean` → `isAyatFavorited(surat: Int, ayat: Int): Boolean` (checks `_uiState.value.favorites.any { it.surat == surat && it.ayat == ayat }`)
    - Replace `addFavorite(page: Int, name?)` → `addFavorite(surat: Int, ayat: Int, name?)`; update success message to `"Surat $surat, Ayat $ayat added to favorites"`
    - Replace `navigateToPage: StateFlow<Int?>` → `navigateToAyat: StateFlow<AyatRef?>` — emit `AyatRef(surat, ayat)` instead of page
    - Update `navigateToFavorite(entry)` to emit `AyatRef(entry.surat, entry.ayat)`; remove the `entry.page in 1..604` guard (page lookup moves to `QurankulApp`)
    - Update `onNavigationHandled()` to reset `_navigateToAyat`
    - _Requirements: 8.7, 8.9_

- [x] 10. Update `FavoritesScreen` to show surat+ayat labels
  - [x] 10.1 Update `ui/screens/FavoritesScreen.kt`
    - In `FavoriteListRow.supportingContent`: change `"Page ${entry.page}"` → `"Surat ${entry.surat}, Ayat ${entry.ayat}"`
    - In `FavoriteListRow.leadingContent`: change `contentDescription` from `"Favorite at page ${entry.page}"` → `"Favorite: Surat ${entry.surat}, Ayat ${entry.ayat}"`
    - _Requirements: 8.8_

- [x] 11. Create `BboxRepository` interface
  - [x] 11.1 Create `domain/repository/BboxRepository.kt`
    - Define `interface BboxRepository` with `fun bboxesForPage(page: Int): List<AyatBbox>`
    - _Requirements: 2.3, 2.4_

- [x] 12. Create `BboxRepositoryImpl`
  - [x] 12.1 Create `data/BboxRepositoryImpl.kt`
    - Implement `BboxRepository` with a `@Synchronized ensureLoaded()` that reads `assets/files/bbox.json` once and caches result in `Map<Int, List<AyatBbox>>`
    - Parse top-level object keys `"pageN"` → integer page number; parse each array element into `AyatBbox`; use `org.json.JSONObject` (built-in Android)
    - On any exception during open/parse: set `index = emptyMap()` — no unhandled exception (Requirement 1.2)
    - `bboxesForPage`: return `emptyList()` for page outside 1–604; call `ensureLoaded()`; return `index[page] ?: emptyList()`
    - _Requirements: 1.1, 1.2, 1.3, 2.3, 2.4_

  - [ ]* 12.2 Write unit tests for `BboxRepositoryImpl`
    - Test parse of a minimal valid JSON fixture: verify `bboxesForPage(1)` returns correct list
    - Test `bboxesForPage(0)` and `bboxesForPage(605)` return empty list (out-of-range)
    - Test graceful empty return on malformed JSON (Requirement 1.2)
    - _Requirements: 1.2, 2.3, 2.4_

- [ ] 13. Checkpoint — Ensure domain, data, and Room layers compile and tests pass
  - Ensure all tests pass, ask the user if questions arise.

- [x] 14. Create `LongPressAyatViewModel`
  - [x] 14.1 Create `viewmodel/LongPressAyatViewModel.kt`
    - Define `sealed interface AyatContextMenuState` with `Hidden` and `Visible(ayatRef, screenPosition, isFavorited, suratDisplayName)` variants
    - Define `sealed interface FavoriteActionResult` with `Added`, `Removed`, `Error` variants
    - Implement `class LongPressAyatViewModel(bboxRepository, favoritesRepository)` extending `ViewModel`
    - Expose `val menuState: StateFlow<AyatContextMenuState>`
    - Implement `onLongPress(page, touchOffset, renderedImageSize, renderedImageOffset)`:
      - Call `mapToOriginalImageSpace(touchOffset, renderedImageSize, renderedImageOffset)` using scale/letterbox logic from design (constants: `ORIGINAL_IMAGE_WIDTH = 1200`, `ORIGINAL_IMAGE_HEIGHT = 1754`)
      - Hit-test via `bboxRepository.bboxesForPage(page).firstOrNull { bbox contains mappedPoint }`
      - If no hit: emit `Hidden`
      - If hit: suspend-launch to call `favoritesRepository.isFavorited(surat, ayat)`, then emit `Visible`
    - Implement `onTranslationAction(onLoadTranslation)`: emit `Hidden`, call `onLoadTranslation(surat, ayat)`
    - Implement `onFavoriteAction(onResult)`: emit `Hidden`; if favorited call `findBySuratAyat` then `delete`; else call `add`; fire callback with result
    - Implement `onDismiss()`: emit `Hidden`
    - _Requirements: 3.1, 3.2, 3.3, 4.1–4.6, 6.1–6.4, 7.1–7.7, 10.1–10.5_

  - [ ]* 14.2 Write unit tests for `LongPressAyatViewModel` hit-test logic
    - Mock `BboxRepository` returning known bboxes; verify `menuState` is `Visible` with correct `AyatRef` when touch is inside a bbox (Property 1)
    - Verify `menuState` is `Hidden` when touch is outside all bboxes (Property 2)
    - Verify `menuState` is `Hidden` when page has no bbox entries (Requirement 4.6)
    - _Requirements: 4.3, 4.4, 4.5, 4.6_

  - [ ]* 14.3 Write property test for coordinate mapping round-trip
    - **Property 3: Coordinate mapping round-trip**
    - Generate random `(renderedWidth, renderedHeight)` and `(origX, origY)` within original-image bounds; map to screen space and back; assert within 1 pixel
    - **Validates: Requirements 4.1, 4.2**

- [x] 15. Create `AyatContextMenu` composable
  - [x] 15.1 Create `ui/screens/AyatContextMenu.kt`
    - Define `@Composable fun AyatContextMenu(state: AyatContextMenuState.Visible, starFilledBitmap, starHollowBitmap, onTranslation, onFavorite, onDismiss)`
    - Render as `Popup(focusable = true, onDismissRequest = onDismiss, alignment = TopStart, offset = clampedOffset)`
    - Clamp popup position: `clampedX = state.screenPosition.x.dp.coerceIn(0.dp, screenWidth - popupWidth)`, same for Y; use `LocalConfiguration` for screen size
    - Content: `Card(elevation = 8.dp)` containing a `Text` label (`"${state.suratDisplayName} ${state.ayatRef.surat}:${state.ayatRef.ayat}"`) and a `Row` of two `IconButton`s — Translation (`Icons.Outlined.Language`) and Favorite (`starFilledBitmap`/`starHollowBitmap`)
    - Add `BackHandler { onDismiss() }` inside the composable
    - _Requirements: 5.1, 5.2, 5.3, 5.4, 5.5, 5.6, 5.7_

- [x] 16. Update `ReaderScreen` with long-press support
  - [x] 16.1 Update `ui/screens/ReaderScreen.kt`
    - Add parameters: `longPressAyatViewModel: LongPressAyatViewModel` and `onAyatTranslationRequest: (surat: Int, ayat: Int) -> Unit`
    - Add `var imageLayoutCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }` and attach `onGloballyPositioned` to the page `Image` composable
    - Add a second `.pointerInput(Unit) { detectTapGestures(onLongPress = { ... }) }` block on the outer `Box`; in the callback compute `touchRelativeToImage` from `imageLayoutCoords`, set `longPressConsumed = true`, call `longPressAyatViewModel.onLongPress(...)`
    - Guard the existing tap/swipe handler: skip tap action when `longPressConsumed` is true; reset the flag on each `awaitFirstDown`
    - Collect `menuState` via `collectAsStateWithLifecycle()`; render `AyatContextMenu` when state is `Visible`
    - Load `starFilledBitmap` and `starHollowBitmap` from assets in this composable (pattern already exists in the codebase)
    - Wire `onTranslation` to call `longPressAyatViewModel.onTranslationAction { s, a -> onAyatTranslationRequest(s, a) }`
    - Wire `onFavorite` to call `longPressAyatViewModel.onFavoriteAction { result -> /* snackbar via scope */ }`; show snackbar for Added/Removed/Error results
    - _Requirements: 3.1, 3.2, 3.3, 3.4, 5.1–5.7, 6.1–6.4, 7.4, 7.5, 7.6, 10.4_

- [x] 17. Update `ViewModelFactory`
  - [x] 17.1 Update `viewmodel/ViewModelFactory.kt`
    - Add `modelClass.isAssignableFrom(LongPressAyatViewModel::class.java)` branch
    - Construct with `LongPressAyatViewModel(bboxRepository = app.bboxRepository, favoritesRepository = app.favoritesRepository)`
    - _Requirements: 10.3_

- [x] 18. Update `QurankulApplication` — add `bboxRepository` singleton
  - [x] 18.1 Update `QurankulApplication.kt`
    - Add `val bboxRepository: BboxRepository by lazy { BboxRepositoryImpl(context = this) }`
    - No eager pre-loading; the bbox cache is populated lazily on first long-press
    - Add necessary imports for `BboxRepository` and `BboxRepositoryImpl`
    - _Requirements: 1.3_

- [x] 19. Wire everything together in `QurankulApp`
  - [x] 19.1 Update `QurankulApp.kt`
    - Instantiate `val longPressVm: LongPressAyatViewModel = viewModel(factory = factory)`
    - Add `LaunchedEffect(readerState.currentPage) { longPressVm.onDismiss() }` to dismiss menu on page change (Requirement 10.5)
    - Replace `favoritesNavPage by favoritesVm.navigateToPage` with `favoritesNavAyat by favoritesVm.navigateToAyat`; update `LaunchedEffect` to resolve page via `app.quranIndexRepository.pageForAyat(ref.surat, ref.ayat).getOrNull()` then call `readerVm.requestPage(page)` and `currentScreen = Screen.READER`
    - Update the `Screen.READER` branch: replace `favoritesVm.isPageFavorited(readerState.currentPage)` with the appropriate ayat-level check (or remove the star-button favorited indicator from top bar if it now becomes ayat-only via long-press)
    - Remove the `showAddFavoriteDialog` `AlertDialog` (page-level add flow is superseded by long-press); update the `onStarButtonClick` lambda accordingly (navigate to FavoritesScreen unconditionally)
    - Pass `longPressAyatViewModel = longPressVm` and `onAyatTranslationRequest = { s, a -> translationVm.loadSingleAyat(s, a); showSingleAyatSheet = true }` to `ReaderScreen`
    - _Requirements: 7.4, 7.5, 7.6, 8.9, 10.3, 10.5_

- [ ] 20. Final checkpoint — Ensure all tests pass and feature integrates end-to-end
  - Ensure all tests pass, ask the user if questions arise.

---

## Notes

- Tasks marked with `*` are optional and can be skipped for faster MVP
- Property tests require a JVM property-based test library (e.g. `kotest-property` or `junit-quickcheck`); check whether one is already on the classpath before adding a dependency
- `fallbackToDestructiveMigration()` is already present in `QurankulApplication.database` — bumping to version 5 is sufficient; no SQL migration scripts are needed
- The coordinate mapping logic (portrait letterbox vs. landscape fill-width) lives inside `LongPressAyatViewModel.mapToOriginalImageSpace` as a pure function, making it straightforwardly unit-testable
- The `FavoritesViewModel.navigateToAyat` rename is a breaking change for `QurankulApp`; task 19.1 must be done after task 9.1

## Task Dependency Graph

```json
{
  "waves": [
    { "id": 0, "tasks": ["2.1", "1"] },
    { "id": 1, "tasks": ["3.1", "11.1"] },
    { "id": 2, "tasks": ["4.1", "5.1"] },
    { "id": 3, "tasks": ["6.1", "8.1"] },
    { "id": 4, "tasks": ["7.1", "8.2", "9.1", "12.1"] },
    { "id": 5, "tasks": ["10.1", "12.2", "14.1"] },
    { "id": 6, "tasks": ["14.2", "14.3", "15.1"] },
    { "id": 7, "tasks": ["16.1"] },
    { "id": 8, "tasks": ["17.1", "18.1"] },
    { "id": 9, "tasks": ["19.1"] }
  ]
}
```
