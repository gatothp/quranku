# Implementation Plan: Quranku

## Overview

This plan implements the Quranku Android app (Kotlin + Jetpack Compose, MVVM) in incremental, integrated steps. It starts with the project skeleton and the build-time `quran.xlsx` → `quran_index.json` conversion, then builds the pure/testable domain (reference index, page-path resolution, translation/search, bookmarks, reading statistics, settings), layers the ViewModels (reader/navigation/search/translation/bookmark/statistics) on top, and finally wires the Jetpack Compose UI together. Most universal logic is covered by property-based tests (kotest-property) mapped to the design's Correctness Properties; example-based unit, integration, and snapshot tests cover specific scenarios and rendering.

Property-based tests use [kotest-property](https://kotest.io/docs/proptest/property-based-testing.html), run a minimum of 100 generated cases each, and are tagged with `// Feature: quran-reader, Property {number}: {property_text}`.

## Tasks

- [ ] 1. Set up project structure and build-time reference index
  - [ ] 1.1 Create the Android Compose project skeleton and module layout

    - Set up the Gradle Android application module targeting phones and tablets
    - Add dependencies: Jetpack Compose (Material 3), Lifecycle/ViewModel, Coil, Room, DataStore (Preferences), Kotlin coroutines/Flow, and kotest-property (test)
    - Create the package layout for `ui`, `viewmodel`, `domain`/`repository`, and `data` source layers
    - Configure `enableEdgeToEdge` app theme entry point (placeholder)
    - _Requirements: 1.1, 10.4_
  - [ ] 1.2 Implement the build-time `quran.xlsx` → `quran_index.json` Gradle pre-processing task

    - Parse the "Quran Pages" sheet (surat name, start ayat, end ayat, page) and "Juz Pages" sheet (juz → first page)
    - Assign surat numbers 1..114 from canonical appearance order of distinct surat names
    - Emit a bundled `quran_index.json` asset capturing surat rows, juz first-pages, and the data needed to build the indices
    - _Requirements: 7.3, 7.4_
  - [ ]* 1.3 Write integration test for index generation against the real spreadsheet

    - Verify the generated index covers 114 surat and 30 juz and maps every ayat to a page in 1..604
    - _Requirements: 7.3, 7.4_
- [ ] 2. Define core domain data models
  - [ ] 2.1 Create the domain data models and result types
    - Define `SuratPageRow`, `SuratInfo`, `JuzInfo`, `AyatRef`, `QuranIndex`, `AyatEntry`, `SearchMatch`, `SearchResult`, `PageImage`, `BoundaryHint`, `PageLoadError`
    - Define `SuratJuzListItem` sealed type for the unified browser list: `JuzHeader(juzNumber, firstPage)` and `SuratRow(number, name, startPage)`
    - Define bookmark types: `BookmarkType` enum (STATIC/DYNAMIC/TILAWAH), `BookmarkEntry` (with `type` discriminator), `Static_Bookmark`, `Dynamic_Bookmark`, `Tilawah_Bookmark`
    - Define reading-statistics types: `ReadingEvent(pagesRead, date)` and `ReadingStats(daily, weekly, monthly)`
    - Define typed result types: `AddStaticResult` (Added/LimitReached), `RenameResult` (Renamed/TooLong)
    - _Requirements: 7.3, 3.1, 3.4, 3.6, 6.2, 12.2_
- [ ] 3. Implement the reference index repository
  - [ ] 3.1 Implement `QuranIndexRepository` index construction and queries

    - Load and cache `quran_index.json`; build `ayatToPage` (Ayat_Index), `pageToAyats` (Page_Ayat_Index, ordered by surat then ayat), and `juzFolderForPage` (highest juz whose first page ≤ page)
    - Implement `pageForAyat`, `pageForSurat`, `ayatsOnPage`, `pageForJuz`, `juzFolderForPage`, `surats`, `juzList`, `ayatExists`, `maxAyat`
    - Implement `suratJuzBrowse()` building the single interleaved, grouped list: group each surat under the juz whose page range contains its starting page (highest juz whose first page ≤ the surat's first page), then emit in reading order — for each juz 1..30 a `JuzHeader` followed by that juz's surat rows ascending by surat number (30 headers + 114 surat rows)
    - _Requirements: 4.1, 4.3, 5.2, 7.1, 7.3, 7.4, 8.4, 8.6_
  - [ ]* 3.2 Write property test for ayat-to-page mapping

    - **Property 5: Ayat-to-page mapping is in range and consistent**
    - **Validates: Requirements 4.3, 5.2, 7.3, 8.4**
  - [ ]* 3.3 Write property test for page-ayat inverse consistency

    - **Property 6: Page-ayat index is the consistent inverse of ayat-to-page**
    - **Validates: Requirements 6.6, 8.6**
  - [ ]* 3.4 Write property test for surat/juz list completeness, ordering, and interleaved browse list

    - **Property 7: Surat and juz lists are complete and ordered, and the interleaved browse list is well-formed**
    - Assert `surats()` (114, ascending 1..114) and `juzList()` (30, ascending 1..30), and that `suratJuzBrowse()` has exactly 30 `JuzHeader` + 114 `SuratRow` items with headers ascending 1..30, surat rows ascending 1..114, and each surat row grouped after the correct juz header and before the next
    - **Validates: Requirements 4.1, 7.4**
- [ ] 4. Implement page image resolution and loading
  - [ ] 4.1 Implement `PageImageRepository`

    - Implement pure `resolvePath(edition, page)` producing `files/mushaf/{edition}/juz-{NN}/{page}.png` using `juzFolderForPage`, failing for out-of-range pages
    - Implement `loadPage` (Coil/asset I/O) returning `Result<PageImage>` and `availableEditions()` from subfolders under `files/mushaf/`
    - _Requirements: 1.2, 7.1, 7.2, 7.5, 7.6, 9.1_
  - [ ]* 4.2 Write property test for page path resolution

    - **Property 1: Page path resolution is well-formed**
    - **Validates: Requirements 1.2, 7.1, 7.2**
  - [ ]* 4.3 Write integration test for edition enumeration against bundled assets

    - Verify available editions are derived from subfolders under `files/mushaf/` (e.g. `madinah`)
    - _Requirements: 9.1_
- [ ] 5. Implement persisted reader settings
  - [ ] 5.1 Implement `SettingsRepository` over DataStore (Preferences)

    - Expose `lastPage` (default 1), `darkMode` (default false), `activeEdition` (default `madinah`) as Flows; implement setters
    - _Requirements: 1.5, 9.2, 9.5, 11.4_
  - [ ]* 5.2 Write property test for settings persistence round-trip

    - **Property 17: Reader settings round-trip through persistence**
    - **Validates: Requirements 1.5, 9.5, 11.4**
- [ ] 6. Implement bookmark and reading-statistics storage
  - [ ] 6.1 Implement `ReadingStatsRepository` with a Room table for Reading_Events

    - Define a Room entity/DAO for `Reading_Event` (id, pagesRead, date) backing a dedicated reading-events table
    - Implement `recordReadingEvent(pagesRead, date)` persisting a positive page-delta dated to the supplied device-local calendar date
    - Implement `statsFor(now)` as `aggregate(allEvents(), now)` and `allEvents()` returning all recorded Reading_Events
    - Implement the pure `aggregate(events, referenceDate)` summing `pagesRead` over events falling in the device-local day, week, and month of `referenceDate`, yielding 0 for empty periods (week start from `WeekFields` of the default locale; month from the calendar month)
    - _Requirements: 3.8, 12.2, 12.3, 12.4, 12.5, 12.6, 12.7_
  - [ ]* 6.2 Write property test for statistics aggregation

    - **Property 26: Statistics aggregation sums events within the device-local day, week, and month**
    - **Validates: Requirements 12.2, 12.3, 12.4, 12.5, 12.6**
  - [ ]* 6.3 Write property test for reading events round-trip and survival of tilawah deletion

    - **Property 27: Reading events round-trip through persistence and survive tilawah deletion**
    - **Validates: Requirements 3.19, 3.20, 12.7**
  - [ ] 6.4 Implement `BookmarkRepository` with Room entities/DAO for all three bookmark types

    - Define Room entities for `Static_Bookmark` (id, page, name), `Dynamic_Bookmark` (id, page, name), and `Tilawah_Bookmark` (id, page, name) with a `BookmarkType` discriminator (STATIC/DYNAMIC/TILAWAH) in `BookmarkEntry`
    - Implement `list()` returning a unified ordered list — reading-progress entries first (Tilawah_Bookmark then Dynamic_Bookmark, if present), then Static_Bookmarks by creation time — with the `type` field set correctly for all three types
    - Implement `addStatic(page, name)` enforcing the max-5 limit; return `AddStaticResult.Added` when under the limit or `AddStaticResult.LimitReached` when exactly 5 exist; a Static_Bookmark's `page` is immutable after creation
    - Implement `setDynamic(page, name)` atomically replacing any existing Dynamic_Bookmark without a limit check; always returns the newly created `Dynamic_Bookmark`
    - Implement `setTilawah(page, name)` atomically advancing/replacing any existing Tilawah_Bookmark without a limit check; on a strictly-forward advance (`page` > previous page) record a Reading_Event with `pagesRead = page − previous` dated to the current device-local day via `ReadingStatsRepository.recordReadingEvent`; on an equal/lower advance (or first-ever set) record no Reading_Event and never subtract; returns the new `Tilawah_Bookmark`
    - Implement `deleteStatic(id)`, `deleteDynamic()` (no-op if none), and `deleteTilawah()` (no-op if none; leaves all recorded Reading_Events intact)
    - Implement `rename(id, type, name)` delegating to the correct entity by `BookmarkType`
    - Apply name rules to all three types: trim input; empty/whitespace → default name containing the page number; length 1..50 → store verbatim; > 50 → return `RenameResult.TooLong` and retain previous name
    - _Requirements: 3.1, 3.2, 3.3, 3.4, 3.5, 3.6, 3.7, 3.8, 3.9, 3.10, 3.11, 3.12, 3.13, 3.15, 3.16, 3.17, 3.18, 3.19, 3.20_
  - [ ]* 6.5 Write property test for adding a static bookmark under the limit

    - **Property 10: Adding a static bookmark under the limit references the current page**
    - **Validates: Requirements 3.1**
  - [ ]* 6.6 Write property test for the five-static-bookmark limit

    - **Property 11: The five-static-bookmark limit is enforced**
    - **Validates: Requirements 3.2**
  - [ ]* 6.7 Write property test for setting the dynamic bookmark always replacing the previous

    - **Property 12: Setting the dynamic bookmark always replaces the previous one**
    - **Validates: Requirements 3.4, 3.5**
  - [ ]* 6.8 Write property test for setting the tilawah bookmark yielding exactly one entry with no limit error

    - **Property 24: Setting the tilawah bookmark always yields exactly one entry with no limit error**
    - **Validates: Requirements 3.6, 3.7**
  - [ ]* 6.9 Write property test for tilawah forward advance recording the page delta

    - **Property 25: Tilawah forward advance records the page delta; equal/lower advance records nothing**
    - **Validates: Requirements 3.8, 3.9**
  - [ ]* 6.10 Write property test for bookmark name rules applying to all three types

    - **Property 13: Bookmark name rules apply uniformly to all three types**
    - **Validates: Requirements 3.10, 3.11, 3.12, 3.16**
  - [ ]* 6.11 Write property test for the bookmarks list exposing all entries with correct fields and type

    - **Property 14: Bookmarks list exposes all entries with correct fields and type**
    - **Validates: Requirements 3.13**
  - [ ]* 6.12 Write property test for deleting a bookmark removing it from the list (all three types)

    - **Property 15: Deleting a bookmark removes it from the list**
    - **Validates: Requirements 3.17, 3.18, 3.19**
  - [ ]* 6.13 Write property test for bookmark operations round-tripping through persistence

    - **Property 16: Bookmark operations round-trip through persistence**
    - **Validates: Requirements 3.15, 3.20**
- [ ] 7. Implement translation loading and search
  - [ ] 7.1 Implement `TranslationRepository` text/corpus loading

    - Implement `ayatText(surat, ayat)` and `indonesianSuratName(surat)` reading `files/terjemahan/kemenag/...`, returning `Result` (failure when a file is missing)
    - Implement lazy, cached `corpus()` of `AyatEntry` with a precomputed lowercase index
    - _Requirements: 8.1, 8.5_
  - [ ] 7.2 Implement the pure `search(query, corpus)` function

    - Case-insensitive substring match; order results ascending by surat then ayat; cap at 50 with `truncated` flag when total > 50; each match carries surat, ayat, page, and snippet
    - _Requirements: 6.2, 6.3, 6.4_
  - [ ]* 7.3 Write property test for search matching, ordering, and capping

    - **Property 18: Search results match, are ordered, and are capped**
    - **Validates: Requirements 6.2, 6.3, 6.4**
  - [ ]* 7.4 Write property test for empty/absent query handling

    - **Property 19: Empty queries are rejected and absent queries return no matches**
    - **Validates: Requirements 6.5, 6.7**
- [ ] 8. Checkpoint - data and domain layer
  - Ensure all tests pass, ask the user if questions arise.
- [ ] 9. Implement the reader state and navigation logic
  - [ ] 9.1 Implement `ReaderViewModel` state and page-request handling

    - Hold `ReaderUiState` (currentPage, edition, darkMode, boundaryHit, loadError)
    - Validate requested page against 1..604 before I/O; on rejection keep current page; resolve juz folder, load image, apply dark mode, persist `lastPage`; on load failure keep current page and emit `PageLoadError` (edition-specific message when applicable)
    - Initialize from persisted settings (last page, dark mode, active edition); first launch shows page 1 and `madinah`
    - Implement dark-mode toggle (persisted) and edition switch preserving the current page
    - _Requirements: 1.1, 1.2, 1.3, 1.4, 1.5, 7.5, 7.6, 9.2, 9.4, 9.5, 9.6, 11.1, 11.2, 11.3, 11.4_
  - [ ] 9.2 Implement swipe navigation and boundary handling

    - Map horizontal swipe ≥ 20% width to next (right-to-left) / previous (left-to-right); compute `min(p+1,604)` / `max(p-1,1)`; emit FIRST_PAGE/LAST_PAGE boundary hints at edges; ignore swipes < 20% width
    - _Requirements: 2.1, 2.2, 2.3, 2.4, 2.5_
  - [ ]* 9.3 Write property test for out-of-range page rejection

    - **Property 2: Out-of-range page requests are rejected**
    - **Validates: Requirements 1.3, 7.5**
  - [ ]* 9.4 Write property test for next/previous navigation with boundaries

    - **Property 3: Next/previous navigation with boundaries**
    - **Validates: Requirements 2.1, 2.2, 2.3, 2.4**
  - [ ]* 9.5 Write property test for sub-threshold swipes

    - **Property 4: Sub-threshold swipes do not navigate**
    - **Validates: Requirements 2.5**
  - [ ]* 9.6 Write property test for dark mode preserved across navigation

    - **Property 20: Dark mode is preserved across navigation**
    - **Validates: Requirements 11.3**
  - [ ]* 9.7 Write property test for edition switch preserving the current page

    - **Property 21: Edition switch preserves the current page**
    - **Validates: Requirements 9.4**
  - [ ]* 9.8 Write property test for orientation change preserving the current page

    - **Property 22: Orientation change preserves the current page**
    - **Validates: Requirements 10.3**
  - [ ]* 9.9 Write unit tests for fresh-install defaults and load-failure messages

    - First launch shows page 1 and `madinah` active; page load failure keeps current page with the correct message (incl. edition-unavailable)
    - _Requirements: 1.1, 1.4, 7.6, 9.2, 9.6_
- [ ] 10. Implement surat/juz/go-to navigation
  - [ ] 10.1 Implement `NavigationViewModel`

    - Expose the single interleaved browse list via `SuratJuzBrowseUiState(items: List<SuratJuzListItem>)` straight from `QuranIndexRepository.suratJuzBrowse()` (juz headers + surat rows in reading order), so the UI renders one list with no grouping logic of its own
    - Selecting a `SuratRow` navigates to its first-ayat page (`pageForSurat`); selecting a `JuzHeader` navigates to the juz's first page (`pageForJuz`)
    - Validate Go-to input: surat 1..114, ayat ≥ 1 and existing in surat, whole-number/non-empty; on rejection keep current page and produce the specific message; on success navigate to the ayat's page
    - Reject out-of-range surat (not 1..114) and juz (not 1..30) selections with an explanatory message, keeping the current page
    - _Requirements: 4.1, 4.2, 4.3, 4.4, 4.5, 4.6, 4.7, 5.1, 5.2, 5.3, 5.4, 5.5_
  - [ ]* 10.2 Write property test for surat/juz selection navigation

    - **Property 8: Surat and juz selection navigate correctly**
    - **Validates: Requirements 4.4, 4.5**
  - [ ]* 10.3 Write property test for invalid selections/inputs rejected without navigation

    - **Property 9: Invalid selections and inputs are rejected without navigation**
    - **Validates: Requirements 4.6, 4.7, 5.3, 5.4, 5.5**
- [ ] 11. Implement search and translation view models
  - [ ] 11.1 Implement `SearchViewModel`

    - Accept 1..200 character queries; reject empty/whitespace with a request-text message; run the pure `search` over the cached corpus; expose ordered, capped results with truncation and no-match states
    - _Requirements: 6.1, 6.2, 6.3, 6.4, 6.5, 6.7_
  - [ ]* 11.2 Write unit tests for search input bounds and states

    - 1..200 acceptance bounds; no-results and whitespace-query messages
    - _Requirements: 6.1, 6.5, 6.7_
  - [ ] 11.3 Implement `TranslationViewModel`

    - Single-ayat view data with surat number, Indonesian Surat_Name, ayat number, and the page the ayat begins on, plus open-page action
    - Per-page view listing every ayat on the current page (ordered surat then ayat) with surat number, Indonesian Surat_Name, and ayat number; render "unavailable" per ayat when its file fails to load while keeping the rest
    - _Requirements: 8.1, 8.2, 8.3, 8.4, 8.5, 8.6, 8.7_
  - [ ]* 11.4 Write property test for translation view required fields

    - **Property 23: Translation view exposes required fields**
    - **Validates: Requirements 8.3, 8.7**
  - [ ]* 11.5 Write unit tests for missing translation handling

    - A missing ayat file shows the unavailable message while other ayats still render
    - _Requirements: 8.5_
- [ ] 12. Implement bookmark and statistics view models
  - [ ] 12.1 Implement `BookmarkViewModel` for all three bookmark types

    - Hold `BookmarkUiState` (bookmarks: List<BookmarkEntry>, limitReached: Boolean, nameTooLong: Boolean)
    - Expose a unified `bookmarks` flow display-ordered: reading-progress entries first (Tilawah_Bookmark then Dynamic_Bookmark, if present), then Static_Bookmarks by creation time; expose `isEmpty` derived state
    - Handle **Add static bookmark**: call `addStatic(currentPage, name)`; map `AddStaticResult.LimitReached` to UI message "You've reached the maximum of 5 static bookmarks." and set `limitReached = true`
    - Handle **Set dynamic bookmark**: call `setDynamic(currentPage, name)`; never surface a limit error; replacement is silent and automatic
    - Handle **Set tilawah bookmark**: call `setTilawah(currentPage, name)`; never surface a limit error; advance/replace silently, and on a forward advance the repository records a Reading_Event (optionally surface a brief "Recorded {n} page(s) read" confirmation)
    - Handle **Rename**: delegate to `rename(id, type, name)`; map `RenameResult.TooLong` to `nameTooLong = true` for inline field error
    - Handle **Delete static** (`deleteStatic(id)`), **Delete dynamic** (`deleteDynamic()`), and **Delete tilawah** (`deleteTilawah()` — recorded Reading_Events are left intact)
    - Handle **Navigate**: on bookmark selection pass `BookmarkEntry.page` to `ReaderViewModel` to display the referenced page
    - _Requirements: 3.1, 3.2, 3.4, 3.5, 3.6, 3.7, 3.8, 3.9, 3.10, 3.11, 3.12, 3.13, 3.15, 3.17, 3.18, 3.19_
  - [ ]* 12.2 Write unit tests for bookmark list with type-discriminated rows and empty state

    - Static_Bookmark rows show pin/star icon, name, and "Page {n}"; Dynamic_Bookmark row shows ribbon icon, name, and "Reading position · Page {n}"; Tilawah_Bookmark row shows reading-progress icon, name, and "Tilawah progress · Page {n}"; all three carry the correct `type` discriminator; empty list shows the no-bookmarks message
    - _Requirements: 3.13, 3.14_
  - [ ] 12.3 Implement `StatisticsViewModel` and `StatisticsUiState`

    - Hold `StatisticsUiState` (daily, weekly, monthly)
    - On display, call `ReadingStatsRepository.statsFor(today)` with the current device-local date and expose the resulting day/week/month totals derived purely from persisted Reading_Events
    - _Requirements: 12.1, 12.2, 12.3, 12.4, 12.5, 12.7_
  - [ ]* 12.4 Write unit test for the statistics zero/all-zero state

    - With no Reading_Events, daily/weekly/monthly are each 0; verify the all-zero state surfaces the empty hint
    - _Requirements: 12.5_
- [ ] 13. Checkpoint - view model layer
  - Ensure all tests pass, ask the user if questions arise.
- [ ] 14. Implement the Compose UI
  - [ ] 14.1 Implement the Material 3 theme and reading-mode color schemes

    - Configure `MaterialTheme` with dynamic color + brand fallback palette, light/dark chrome schemes, typography, and shapes; respect system font scale and reduced motion
    - _Requirements: 11.1, 11.2_
  - [ ] 14.2 Implement the main Reader screen

    - Full-bleed page viewer applying the orientation rule (portrait fit-to-screen; landscape full-width with vertical scroll); auto-hiding page indicator; tap-to-toggle overlay chrome (top app bar + bottom bar)
    - Apply dark-mode color inversion via `ColorFilter`/`ColorMatrix`; wire swipe gestures with boundary overscroll feedback; show progress over the previous page and load-error snackbar with retry
    - _Requirements: 1.1, 1.4, 2.1, 2.2, 2.3, 2.4, 2.5, 9.6, 10.1, 10.2, 10.3, 10.4, 11.1, 11.2, 11.3_
  - [ ]* 14.3 Write snapshot tests for orientation rendering and dark-mode inversion

    - Portrait fit vs landscape full-width-with-scroll on phone and tablet; page-image inversion applied/removed
    - _Requirements: 10.1, 10.2, 10.4, 11.1, 11.2_
  - [ ] 14.4 Implement the Bookmarks UI with three entry-point actions and a unified list

    - **Top app bar entry points**: three separate action buttons — a star/pin icon (`Icons.Outlined.Star` or `Icons.Outlined.PushPin`) for adding a Static_Bookmark, a ribbon icon (`Icons.Outlined.Bookmark`) for setting the Dynamic_Bookmark, and a reading-progress icon (`Icons.Outlined.AutoStories` or `Icons.Outlined.MenuBook`) for setting/advancing the Tilawah_Bookmark; the static action is disabled/dimmed when 5 Static_Bookmarks already exist; neither the dynamic nor the tilawah action ever shows a limit error
    - **Add/Rename `ModalBottomSheet`**: shared sheet for all actions — a single text field prefilled with a default name containing the page number, a 0–50 character counter, and Save/Cancel; tapping the static icon calls `addStatic`, the dynamic icon calls `setDynamic`, the tilawah icon calls `setTilawah`; > 50 chars shows inline error "Name must be 50 characters or fewer" and disables Save; empty/whitespace applies the default name on Save; a forward tilawah advance may show a brief "Recorded {n} page(s) read" confirmation
    - **Bookmarks list screen**: full-screen list showing all stored bookmarks (all three types) ordered with the reading-progress entries first (Tilawah_Bookmark then Dynamic_Bookmark, if present) then Static_Bookmarks in creation order; each row is a `ListItem` with a type-discriminated leading icon — reading-progress (`Icons.Filled.AutoStories` or `Icons.Filled.MenuBook`) for Tilawah_Bookmark rows with secondary text "Tilawah progress · Page {n}", ribbon (`Icons.Filled.Bookmark`) for Dynamic_Bookmark rows with secondary text "Reading position · Page {n}", pin/star (`Icons.Filled.Star` or `Icons.Filled.PushPin`) for Static_Bookmark rows with secondary text "Page {n}"; trailing overflow for Rename/Delete on each row
    - **Empty state**: centered message with bookmark glyph and text "No bookmarks yet. Use the pin icon to save a page permanently, the bookmark icon to mark your reading position, or the tilawah icon to track your reading progress."
    - **Limit snackbar**: attempting to add a 6th Static_Bookmark shows "You've reached the maximum of 5 static bookmarks."
    - **Navigation**: selecting any bookmark row navigates to its page and closes the list
    - _Requirements: 3.1, 3.2, 3.3, 3.4, 3.5, 3.6, 3.7, 3.8, 3.9, 3.10, 3.11, 3.12, 3.13, 3.14, 3.15, 3.16, 3.17, 3.18, 3.19_
  - [ ] 14.5 Implement the Surat & Juz browser

    - Single full-screen `LazyColumn` with sticky juz headers (`stickyHeader`), rendering `SuratJuzBrowseUiState.items` (no Surat/Juz tabs)
    - Juz header row: shows the juz label including its juz number and the juz's first page on the trailing side
    - Surat row: leading surat number, surat name as primary text, and the surat's starting page on the trailing side; shows NO Makki/Madani revelation type and NO verse/ayat count
    - Selecting a surat row navigates to its first-ayat page; selecting a juz header navigates to the juz's first page; closes on selection
    - _Requirements: 4.1, 4.2, 4.3, 4.4, 4.5_
  - [ ] 14.6 Implement the Go to ayat sheet

    - `ModalBottomSheet` with numeric Surat/Ayat fields and Go; inline validation messages; success navigates and dismisses
    - _Requirements: 5.1, 5.2, 5.3, 5.4, 5.5_
  - [ ] 14.7 Implement the Search screen

    - Pinned `SearchBar` (1..200 chars), ordered results list with surat/ayat/page and emphasized snippet, truncation footer, idle/no-result/empty states; selecting a result opens translation/page
    - _Requirements: 6.1, 6.2, 6.3, 6.4, 6.5, 6.6, 6.7_
  - [ ] 14.8 Implement the Translation view UI

    - Per-ayat sheet (header with surat number, Indonesian Surat_Name, ayat number, page; translation; Open page) and per-page list; inline unavailable entries
    - _Requirements: 8.1, 8.2, 8.3, 8.4, 8.5, 8.6, 8.7_
  - [ ] 14.9 Implement the Edition selector UI

    - `ModalBottomSheet` listing available editions as single-choice rows with the active one marked; selection re-renders the current page in the new edition; unavailable-page snackbar
    - _Requirements: 9.1, 9.2, 9.3, 9.4, 9.6_
  - [ ] 14.10 Implement the Statistics UI

    - `ModalBottomSheet` titled "Reading statistics", opened from the Statistics overflow entry in the top app bar, showing three labelled stat rows/cards — **Today**, **This week**, **This month** — bound to `StatisticsUiState` (`daily`/`weekly`/`monthly`)
    - **Zero state**: each period shows **0** when it has no Reading_Events; when all three are 0 show the hint "No reading recorded yet. Advance your tilawah bookmark as you read to start tracking progress."
    - _Requirements: 12.1, 12.5_
- [ ] 15. Integration and wiring
  - [ ] 15.1 Wire dependency injection, app entry point, and navigation

    - Provide repositories/data sources (including `ReadingStatsRepository`) and ViewModels (including `StatisticsViewModel`); connect the Reader screen and all overlay surfaces; route search→translation→page and bookmark/surat/juz/go-to→reader; route the Statistics overflow entry → `StatisticsScreen` backed by `StatisticsViewModel`/`ReadingStatsRepository`; ensure the bookmark layer's forward-tilawah Reading_Event recording flows into the statistics totals; restore persisted state on launch
    - _Requirements: 1.1, 1.5, 3.8, 4.3, 4.4, 5.2, 6.6, 8.4, 9.4, 12.1, 12.7_
  - [ ]* 15.2 Write integration tests for Room and DataStore wiring

    - Smoke-level persistence of bookmarks, reader settings, and Reading_Events across a simulated restart, including the Reading_Event Room table backing `ReadingStatsRepository` and verifying the Bookmark_Manager records an event on a forward tilawah advance through the real Room layer; complements Properties 16, 17, and 27
    - _Requirements: 3.15, 3.20, 1.5, 9.5, 11.4, 12.7_
- [ ] 16. Final checkpoint - Ensure all tests pass
  - Ensure all tests pass, ask the user if questions arise.

## Notes

- Tasks marked with `*` are optional test tasks and can be skipped for a faster MVP.
- Each task references specific requirements for traceability; property test tasks reference their property number from the design's Correctness Properties.
- Implementation language is Kotlin with Jetpack Compose, as specified in the design (no pseudocode).
- Property-based tests use kotest-property (min 100 cases each) against in-memory fakes for index, persistence, corpus, and reading-events; the statistics `aggregate` function is tested directly with a supplied reference date so day/week/month bucketing is deterministic. UI rendering and color inversion are covered by snapshot tests.
- Timing budgets (1s page display, 500ms swipe, 2s search) are validated by manual/performance profiling, not automated tests.
- Checkpoints ensure incremental validation at layer boundaries.

## Task Dependency Graph

```json
{
  "waves": [
    { "id": 0, "tasks": ["1.1"] },
    { "id": 1, "tasks": ["1.2", "2.1"] },
    { "id": 2, "tasks": ["3.1", "4.1", "5.1", "6.1", "6.4", "7.1"] },
    { "id": 3, "tasks": ["1.3", "3.2", "3.3", "3.4", "4.2", "4.3", "5.2", "6.2", "6.3", "6.5", "6.6", "6.7", "6.8", "6.9", "6.10", "6.11", "6.12", "6.13", "7.2"] },
    { "id": 4, "tasks": ["7.3", "7.4", "9.1", "10.1", "11.1", "11.3", "12.1", "12.3"] },
    { "id": 5, "tasks": ["9.2", "11.2", "11.4", "11.5", "12.2", "12.4", "10.2", "10.3"] },
    { "id": 6, "tasks": ["9.3", "9.4", "9.5", "9.6", "9.7", "9.8", "9.9"] },
    { "id": 7, "tasks": ["14.1"] },
    { "id": 8, "tasks": ["14.2", "14.4", "14.5", "14.6", "14.7", "14.8", "14.9", "14.10"] },
    { "id": 9, "tasks": ["14.3"] },
    { "id": 10, "tasks": ["15.1"] },
    { "id": 11, "tasks": ["15.2"] }
  ]
}
```
