# Design Document

## Overview

The Quranku is a native Android application that displays the 604-page Mushaf as PNG page images and layers navigation and reading aids on top of it: page swiping, dark (color-inverted) reading mode, bookmarks, surat/juz browsing, "go to ayat", full-text ayat search over the Indonesian Kemenag translation, per-ayat and per-page translation viewing, and Mushaf edition selection. It runs on phones and tablets in both portrait and landscape orientations, where portrait fits the whole page to the screen and landscape scales the page to the full screen width with vertical scrolling.

All Quran content ships with the app as bundled assets:

- **Page images**: `files/mushaf/{edition}/juz-NN/{pageNumber}.png` — one PNG per page, grouped into 30 juz folders per edition.
- **Reference spreadsheet**: `files/quran.xlsx` with a "Quran Pages" sheet (surat name, start ayat, end ayat, page number per row) and a "Juz Pages" sheet (juz number → first page number).
- **Translations**: `files/terjemahan/kemenag/{surat}/{ayat}.txt` (one ayat per file) and `files/terjemahan/kemenag/{surat}/name.txt` (Indonesian surat name).

The design separates three concerns that the requirements repeatedly distinguish: (1) **reference data** — deriving the surat/ayat/juz/page indices from the spreadsheet and translation folders; (2) **content loading** — resolving and rendering page images and translation text from assets; and (3) **reader state** — the current page, dark mode, active edition, and bookmarks, persisted across restarts.

### Key Design Decisions

- **Language & UI**: Kotlin with Jetpack Compose. Compose gives a single declarative model that adapts to phone/tablet sizes and orientation changes (Requirement 10), and integrates cleanly with `ViewModel` + Kotlin `Flow` for reactive reader state.
- **Architecture**: MVVM with a thin domain layer. UI (Composables) → `ViewModel`s (state holders) → repositories (data access) → asset/preferences data sources. This keeps the testable logic (index building, ayat resolution, search, validation) free of Android UI dependencies so it can be exercised by property-based tests on the JVM.
- **Spreadsheet handling**: `quran.xlsx` is parsed **once at build time** into a bundled JSON asset (`quran_index.json`) via a Gradle pre-processing task, rather than parsing XLSX at runtime. Runtime XLSX parsing on Android requires a heavyweight library (Apache POI is large and slow to initialize on Dalvik/ART) and the spreadsheet is static release data. Parsing to JSON at build time keeps startup fast (Requirement 1.2, the 1-second page-display budget) and keeps the runtime dependency surface small. The same parsing logic is unit/property tested against the spreadsheet's row schema. (If the team prefers no build step, the fallback is to read the workbook once on first launch with a streaming reader and cache the derived JSON in app storage; the index-building logic is identical either way.)
- **Persistence**: Jetpack **DataStore (Preferences)** for scalar reader settings (last page, dark mode, active edition) and **Room** for bookmarks (a small bounded list with names, needing ordered queries and atomic updates). Both persist across restarts (Requirements 1.5, 3.11, 9.5, 11.4).
- **Image rendering**: A Compose image surface backed by Coil for asset image loading. The page image is displayed per the orientation-specific display rule — fit-to-screen in portrait, full screen width with vertical scrolling in landscape — and horizontal-swipe page navigation is handled by a gesture layer using a 20% swipe threshold with boundary handling (Requirement 2). Coil's `ColorMatrix`/`ColorFilter` performs color inversion for dark mode without needing separate inverted image assets (Requirement 11).
- **Search**: Linear in-memory substring search over the loaded translation corpus is sufficient for 604 pages (~6,236 ayats). The corpus is loaded lazily and cached. Results are capped and ordered (Requirement 6). A precomputed lowercase index avoids repeated normalization.

## Architecture

```mermaid
graph TD
    subgraph UI[UI Layer - Jetpack Compose]
        PV[PageViewerScreen]
        BM[BookmarksScreen]
        SI[SuratJuzScreen]
        GT[GoToScreen]
        AS[SearchScreen]
        TV[TranslationScreen]
        ES[EditionScreen]
        ST[StatisticsScreen]
    end

    subgraph VM[ViewModel Layer]
        RVM[ReaderViewModel]
        BVM[BookmarkViewModel]
        NVM[NavigationViewModel]
        SVM[SearchViewModel]
        TVM[TranslationViewModel]
        STVM[StatisticsViewModel]
    end

    subgraph DOM[Domain / Repositories]
        QIR[QuranIndexRepository]
        PIR[PageImageRepository]
        TXR[TranslationRepository]
        BKR[BookmarkRepository]
        RSR[ReadingStatsRepository]
        STR[SettingsRepository]
    end

    subgraph DATA[Data Sources]
        IDX[(quran_index.json asset)]
        IMG[(mushaf PNG assets)]
        TXT[(kemenag txt assets)]
        ROOM[(Room DB - bookmarks)]
        REV[(Room DB - reading events)]
        DS[(DataStore - settings)]
    end

    PV --> RVM
    BM --> BVM
    SI --> NVM
    GT --> NVM
    AS --> SVM
    TV --> TVM
    ES --> RVM
    ST --> STVM

    RVM --> PIR
    RVM --> STR
    BVM --> BKR
    BVM --> RVM
    NVM --> QIR
    NVM --> RVM
    SVM --> TXR
    SVM --> QIR
    TVM --> TXR
    TVM --> QIR
    STVM --> RSR

    QIR --> IDX
    PIR --> IMG
    TXR --> TXT
    BKR --> ROOM
    BKR --> RSR
    RSR --> REV
    STR --> DS
```

The `BookmarkRepository` (Bookmark_Manager) owns all three bookmark types and, on a forward advance of the Tilawah_Bookmark, calls `ReadingStatsRepository.recordReadingEvent` to persist the pages-read delta. `ReadingStatsRepository` is a dedicated repository backed by its own Room table for Reading_Events; it both records events (driven by the bookmark layer) and aggregates them into day/week/month totals for the `StatisticsViewModel`. Keeping statistics aggregation in a separate repository isolates the pure `aggregate` function so it can be property-tested independently of bookmark CRUD.

### Layer responsibilities

- **UI Layer**: Stateless Composables that render state and emit user intents (swipe, tap, text input). Adapts layout to screen size and orientation.
- **ViewModel Layer**: Holds observable UI state, applies validation rules, and orchestrates repositories. No Android view dependencies in the logic paths, enabling JVM testing.
- **Domain / Repositories**: Encapsulate data access and the pure transformations (index building, ayat→page resolution, search, path resolution). This is where most testable logic lives.
- **Data Sources**: Asset readers (JSON, PNG, TXT), Room DAO, and DataStore.

### Reading flow (page request)

```mermaid
sequenceDiagram
    participant U as Reader
    participant RVM as ReaderViewModel
    participant QIR as QuranIndexRepository
    participant PIR as PageImageRepository
    participant DS as SettingsRepository

    U->>RVM: requestPage(n)
    RVM->>RVM: validate 1..604
    alt out of range
        RVM-->>U: reject, keep current page (boundary indication)
    else valid
        RVM->>QIR: resolveJuzFolder(n)
        QIR-->>RVM: juzFolder
        RVM->>PIR: loadPage(edition, juzFolder, n)
        alt load fails
            PIR-->>RVM: error
            RVM-->>U: keep current page + error(n)
        else success
            PIR-->>RVM: image
            RVM->>RVM: apply darkMode
            RVM->>DS: persist lastPage = n
            RVM-->>U: display page n
        end
    end
```

## Components and Interfaces

### QuranIndexRepository

Owns the derived reference data parsed from `quran_index.json` (built from `quran.xlsx`). Exposes the `Surat_Page_Index`, `Ayat_Index`, `Page_Ayat_Index`, `Juz_Index`, and surat metadata.

```kotlin
interface QuranIndexRepository {
    suspend fun load(): QuranIndex            // parse + build indices once, cached

    // Ayat_Index: surat+ayat -> page where the ayat begins
    fun pageForAyat(surat: Int, ayat: Int): Result<Int>

    // Page_Ayat_Index: page -> ordered ayats on that page
    fun ayatsOnPage(page: Int): List<AyatRef>

    // first page of a surat (page where its first ayat begins)
    fun pageForSurat(surat: Int): Result<Int>

    // Juz_Index: juz -> first page
    fun pageForJuz(juz: Int): Result<Int>

    // juz folder (1..30) that contains a given page
    fun juzFolderForPage(page: Int): Result<Int>

    fun surats(): List<SuratInfo>             // 114, ordered by number
    fun juzList(): List<JuzInfo>              // 30, ordered by number

    /**
     * The unified Surat/Juz browser model (Requirement 4): a single ordered list that
     * interleaves juz section headers with the surat rows that begin within each juz, in
     * reading order — Juz' 1 header, the surats starting in juz 1, Juz' 2 header, the surats
     * starting in juz 2, … through Juz' 30. Each surat is grouped under the juz whose page
     * range contains the surat's first page (the highest juz whose first page ≤ the surat's
     * starting page), derived from the Ayat_Index and Juz_Index. Used directly by the
     * NavigationViewModel to render the browser without further computation.
     */
    fun suratJuzBrowse(): List<SuratJuzListItem>

    fun ayatExists(surat: Int, ayat: Int): Boolean
    fun maxAyat(surat: Int): Int
}
```

### PageImageRepository

Resolves the asset path for a page under the active edition and loads the PNG. Path resolution is pure and testable; loading is an I/O boundary.

```kotlin
interface PageImageRepository {
    // pure: build the asset path, or fail if page out of range
    fun resolvePath(edition: String, page: Int): Result<String>

    // I/O: load the PNG bytes/bitmap for a page in the active edition
    suspend fun loadPage(edition: String, page: Int): Result<PageImage>

    // available editions = subfolders under files/mushaf/
    suspend fun availableEditions(): List<String>
}
```

Path format: `files/mushaf/{edition}/juz-{NN}/{page}.png`, where `NN` is the zero-padded juz folder containing `page` (from `QuranIndexRepository.juzFolderForPage`).

### TranslationRepository

Loads per-ayat Kemenag text and surat names, and provides the searchable corpus.

```kotlin
interface TranslationRepository {
    suspend fun ayatText(surat: Int, ayat: Int): Result<String>
    suspend fun indonesianSuratName(surat: Int): Result<String>
    suspend fun corpus(): List<AyatEntry>          // all ayats with text, cached
    fun search(query: String, corpus: List<AyatEntry>): SearchResult
}
```

`search` is a pure function over a supplied corpus so it can be property-tested without I/O.

### BookmarkRepository

CRUD over static bookmarks (max 5), the single dynamic bookmark, and the single tilawah bookmark, with name validation, backed by Room. On a forward advance of the Tilawah_Bookmark it records a Reading_Event via the `ReadingStatsRepository`.

```kotlin
interface BookmarkRepository {
    /**
     * Returns a unified, ordered list of all stored bookmarks (all three types).
     * Static_Bookmarks are ordered by creation time; the Dynamic_Bookmark and the
     * Tilawah_Bookmark (if present) appear with type = DYNAMIC / TILAWAH so callers
     * can render a visual distinction.
     */
    suspend fun list(): List<BookmarkEntry>

    // ── Static bookmark operations ────────────────────────────────────────────

    /**
     * Creates a new Static_Bookmark tied permanently to [page].
     * Enforces the max-5 limit; returns [AddStaticResult.LimitReached] when 5 already exist.
     */
    suspend fun addStatic(page: Int, name: String?): AddStaticResult

    /**
     * Deletes the Static_Bookmark with the given [id].
     */
    suspend fun deleteStatic(id: Long)

    // ── Dynamic bookmark operations ───────────────────────────────────────────

    /**
     * Atomically replaces any existing Dynamic_Bookmark with a new one at [page].
     * Never returns a limit error — the old bookmark is silently removed first.
     * Returns the newly created Dynamic_Bookmark.
     */
    suspend fun setDynamic(page: Int, name: String?): Dynamic_Bookmark

    /**
     * Deletes the Dynamic_Bookmark (no-op if none exists).
     */
    suspend fun deleteDynamic()

    // ── Tilawah bookmark operations ───────────────────────────────────────────

    /**
     * Advances the single Tilawah_Bookmark to [page], atomically replacing any
     * previously existing Tilawah_Bookmark, and returns the new Tilawah_Bookmark.
     * Never returns a limit error.
     *
     * If [page] is strictly greater than the previous Tilawah_Bookmark page,
     * a Reading_Event with pagesRead = ([page] − previousPage) dated to the current
     * device-local calendar day is recorded via [ReadingStatsRepository.recordReadingEvent].
     * If [page] is less than or equal to the previous page (or no previous Tilawah_Bookmark
     * existed), the bookmark still advances but NO Reading_Event is recorded and no pages
     * are ever subtracted.
     */
    suspend fun setTilawah(page: Int, name: String?): Tilawah_Bookmark

    /**
     * Deletes the Tilawah_Bookmark (no-op if none exists). Previously recorded
     * Reading_Events are left unchanged.
     */
    suspend fun deleteTilawah()

    // ── Shared operations (apply to all three types) ──────────────────────────

    /**
     * Renames the bookmark identified by [id] and [type].
     * Applies the same name rules as add: empty/whitespace → default name;
     * length 1..50 → stored; length > 50 → [RenameResult.TooLong], old name kept.
     */
    suspend fun rename(id: Long, type: BookmarkType, name: String?): RenameResult
}

sealed interface AddStaticResult {
    data class Added(val bookmark: Static_Bookmark) : AddStaticResult
    data object LimitReached : AddStaticResult          // 5 Static_Bookmarks already exist
}

sealed interface RenameResult {
    data class Renamed(val entry: BookmarkEntry) : RenameResult
    data object TooLong : RenameResult                  // > 50 chars; old name kept
}
```

Name rules (Requirement 3, criteria 10–12): trim the input; empty/whitespace → default name containing the page number; length 1..50 → stored verbatim; length > 50 → rejected, previous name retained. These rules apply identically to Static_Bookmarks, the Dynamic_Bookmark, and the Tilawah_Bookmark.

The Tilawah_Bookmark advance logic is the only place that produces Reading_Events. Because `setTilawah` records the page delta only on strictly-forward moves and never subtracts on equal/lower moves, recorded reading progress is monotonically non-negative regardless of how the reader moves the bookmark.

### ReadingStatsRepository

Records Reading_Events (driven by the bookmark layer on forward tilawah advances) and aggregates them into day/week/month pages-read totals for the Statistics feature, backed by its own Room table. The aggregation is a pure function so it can be property-tested without I/O.

```kotlin
interface ReadingStatsRepository {
    /**
     * Persists a Reading_Event. [pagesRead] is a positive page-delta and [date] is the
     * device-local calendar date on which the forward advance occurred. Called by the
     * BookmarkRepository when the Tilawah_Bookmark advances forward.
     */
    suspend fun recordReadingEvent(pagesRead: Int, date: LocalDate)

    /**
     * Returns the day/week/month pages-read totals as of [now], using device-local
     * calendar boundaries (the local time zone determines the current day, week, and month).
     */
    suspend fun statsFor(now: LocalDate): ReadingStats

    /**
     * Returns all recorded Reading_Events (exposed for testing and for the pure aggregator).
     */
    suspend fun allEvents(): List<ReadingEvent>

    companion object {
        /**
         * Pure aggregation: sums the pagesRead of the [events] that fall on the same
         * device-local day, week, and month as [referenceDate], producing the three totals.
         * An empty period yields 0. This is the property-tested core of the Statistics feature.
         */
        fun aggregate(events: List<ReadingEvent>, referenceDate: LocalDate): ReadingStats
    }
}
```

`statsFor` is implemented as `aggregate(allEvents(), now)`, keeping the calendar-bucketing logic pure and independent of Room. Week and month boundaries are computed from the device-local calendar (e.g. `WeekFields` of the default locale for week start, and the calendar month of `referenceDate`).

### SettingsRepository

Scalar persisted reader settings via DataStore.

```kotlin
interface SettingsRepository {
    val lastPage: Flow<Int>          // default 1
    val darkMode: Flow<Boolean>      // default false
    val activeEdition: Flow<String>  // default "madinah"
    suspend fun setLastPage(page: Int)
    suspend fun setDarkMode(enabled: Boolean)
    suspend fun setActiveEdition(edition: String)
}
```

### BookmarkViewModel

`BookmarkViewModel` holds `BookmarkUiState` and orchestrates `BookmarkRepository` for all three bookmark types. It:

- Exposes a unified `bookmarks: List<BookmarkEntry>` flow sorted for display (the reading-progress entries first — Tilawah_Bookmark then Dynamic_Bookmark — followed by static bookmarks ordered by creation time).
- Exposes an `isEmpty: Boolean` derived state for the empty-state screen.
- Handles **Add static bookmark**: calls `addStatic(currentPage, name)` and maps `AddStaticResult.LimitReached` to a UI message "You've reached the maximum of 5 static bookmarks."
- Handles **Set dynamic bookmark**: calls `setDynamic(currentPage, name)` — never surfaces a limit error; the replacement is silent and automatic.
- Handles **Set tilawah bookmark**: calls `setTilawah(currentPage, name)` — never surfaces a limit error; the bookmark advances and, on forward progress, a Reading_Event is recorded by the repository layer.
- Handles **Rename**: delegates to `rename(id, type, name)` and maps `RenameResult.TooLong` to an inline field error.
- Handles **Delete static** (`deleteStatic(id)`), **Delete dynamic** (`deleteDynamic()`), and **Delete tilawah** (`deleteTilawah()` — recorded Reading_Events are left intact).
- Handles **Navigate**: on bookmark selection, passes the `BookmarkEntry.page` to `ReaderViewModel` to display the referenced page.

```kotlin
data class BookmarkUiState(
    val bookmarks: List<BookmarkEntry>,    // unified list (all three types), display-ordered
    val limitReached: Boolean,             // true when 5 static bookmarks already exist
    val nameTooLong: Boolean               // transient; true while rename/add is rejected
)
```

### StatisticsViewModel

`StatisticsViewModel` holds `StatisticsUiState` and orchestrates `ReadingStatsRepository`. When the Statistics screen is shown it calls `statsFor(today)` — where `today` is the current device-local date — and exposes the resulting day/week/month totals. The totals are derived purely from persisted Reading_Events, so they reflect all reading progress recorded across restarts (Requirement 12.7). When no Reading_Events fall in a period, the corresponding total is 0 (Requirement 12.5).

```kotlin
data class StatisticsUiState(
    val daily: Int,      // pages read in the current device-local day
    val weekly: Int,     // pages read in the current device-local week
    val monthly: Int     // pages read in the current device-local month
)
```

### NavigationViewModel

`NavigationViewModel` backs the Surat/Juz browser and the Go-to feature. For the browser it exposes the unified, display-ordered list straight from `QuranIndexRepository.suratJuzBrowse()` — a single interleaved sequence of `SuratJuzListItem.JuzHeader` and `SuratJuzListItem.SuratRow` entries (Requirement 4) — so the UI renders one `LazyColumn` with sticky juz headers and needs no grouping logic of its own. On selection it routes to `ReaderViewModel`: a `SuratRow` navigates to `pageForSurat(number)` (the surat's first-ayat page, Requirement 4.4) and a `JuzHeader` navigates to `pageForJuz(juzNumber)` (the juz's first page, Requirement 4.5). Programmatic/edge selections with an out-of-range surat (not 1..114) or juz (not 1..30) are rejected with an explanatory message and the current page is preserved (Requirements 4.6, 4.7). For Go-to it validates the surat/ayat input and resolves the target via `pageForAyat` (Requirement 5).

```kotlin
data class SuratJuzBrowseUiState(
    val items: List<SuratJuzListItem>   // interleaved juz headers + surat rows, reading order
)
```



`ReaderViewModel` holds `ReaderUiState` and applies navigation/dark-mode rules. The gesture layer maps:

- Horizontal swipe ≥ 20% of viewer width → page change (right-to-left = next, left-to-right = previous).
- Swipe < 20% of width → no change.
- At page 604 a next-swipe and at page 1 a previous-swipe keep the current page and emit a boundary hint.

```kotlin
data class ReaderUiState(
    val currentPage: Int,
    val edition: String,
    val darkMode: Boolean,
    val boundaryHit: BoundaryHint?,   // FIRST_PAGE / LAST_PAGE for swipe-at-edge
    val loadError: PageLoadError?
)
```

## Data Models

```kotlin
// Reference data derived from quran.xlsx ("Quran Pages" + "Juz Pages")

data class SuratPageRow(          // one row of the "Quran Pages" sheet
    val suratName: String,        // transliterated name
    val startAyat: Int,
    val endAyat: Int,
    val page: Int                 // 1..604
)

data class SuratInfo(
    val number: Int,              // 1..114, from canonical row order
    val transliteratedName: String,
    val firstPage: Int            // page where ayat 1 begins
)

data class JuzInfo(
    val number: Int,              // 1..30
    val firstPage: Int            // from "Juz Pages" sheet
)

/**
 * One row of the unified Surat/Juz browser list (Requirement 4). The list interleaves
 * juz section headers with the surat rows that begin within each juz, in reading order.
 * The two variants carry exactly the fields the rows display — no revelation type
 * (Makki/Madani) and no verse/ayat count are included.
 */
sealed interface SuratJuzListItem {
    /** A sticky juz section header: its juz number and the page its first page sits on. */
    data class JuzHeader(
        val juzNumber: Int,       // 1..30
        val firstPage: Int        // Juz_Index first page, shown trailing
    ) : SuratJuzListItem

    /** A surat row grouped under the juz it begins in. */
    data class SuratRow(
        val number: Int,          // 1..114, shown leading
        val name: String,         // surat name, primary text
        val startPage: Int        // page where the surat's first ayat begins, shown trailing
    ) : SuratJuzListItem
}

data class AyatRef(
    val surat: Int,               // 1..114
    val ayat: Int                 // >= 1
)

data class QuranIndex(
    val surats: List<SuratInfo>,              // size 114, ascending
    val juz: List<JuzInfo>,                   // size 30, ascending
    val ayatToPage: Map<AyatRef, Int>,        // Ayat_Index
    val pageToAyats: Map<Int, List<AyatRef>>, // Page_Ayat_Index, ordered
    val juzFolderForPage: Map<Int, Int>       // page -> juz folder 1..30
)

// Translation

data class AyatEntry(             // one searchable ayat
    val surat: Int,
    val ayat: Int,
    val page: Int,
    val text: String              // Indonesian Kemenag translation
)

data class SearchMatch(
    val surat: Int,
    val ayat: Int,
    val page: Int,
    val snippet: String
)

data class SearchResult(
    val matches: List<SearchMatch>,   // <= 50, ordered by surat then ayat
    val truncated: Boolean            // true if total matches > 50
)

// Bookmarks (Room entities)

enum class BookmarkType { STATIC, DYNAMIC, TILAWAH }

/**
 * Unified list entry returned by BookmarkRepository.list().
 * The [type] discriminator distinguishes Static_Bookmarks, the Dynamic_Bookmark,
 * and the Tilawah_Bookmark.
 */
data class BookmarkEntry(
    val id: Long,
    val page: Int,                // 1..604
    val name: String,             // 1..50 chars after applying naming rules
    val type: BookmarkType        // STATIC, DYNAMIC, or TILAWAH
)

/**
 * A permanently page-tied bookmark. Up to 5 may exist simultaneously.
 * Once created, [page] cannot be changed; the bookmark can only be renamed or deleted.
 */
data class Static_Bookmark(
    val id: Long,
    val page: Int,                // 1..604; immutable after creation
    val name: String              // 1..50 chars
)

/**
 * The single reading-progress bookmark. At most one exists at a time.
 * Setting a new one atomically replaces any previous Dynamic_Bookmark.
 */
data class Dynamic_Bookmark(
    val id: Long,
    val page: Int,                // 1..604
    val name: String              // 1..50 chars
)

/**
 * The single tilawah bookmark. At most one exists at a time. Setting it advances it
 * to a new page, replacing any previous Tilawah_Bookmark. A strictly-forward advance
 * records a Reading_Event for the page delta; an equal/lower advance records nothing.
 */
data class Tilawah_Bookmark(
    val id: Long,
    val page: Int,                // 1..604
    val name: String              // 1..50 chars
)

// Reading statistics

/**
 * A persisted record of forward reading progress derived from the Tilawah_Bookmark.
 * [pagesRead] is always a positive integer (a forward page delta); [date] is the
 * device-local calendar date on which the advance occurred.
 */
data class ReadingEvent(
    val pagesRead: Int,           // > 0
    val date: LocalDate           // device-local calendar date of the advance
)

/**
 * Aggregated pages-read totals for the current device-local day, week, and month.
 * Each total is 0 when no Reading_Event falls within that period.
 */
data class ReadingStats(
    val daily: Int,
    val weekly: Int,
    val monthly: Int
)

// Page content

data class PageImage(
    val page: Int,
    val bitmap: ImageBitmap
)

enum class BoundaryHint { FIRST_PAGE, LAST_PAGE }

data class PageLoadError(val page: Int, val message: String)
```

### Index construction rules

- **Surat numbers** are assigned by the canonical order of distinct surat names as they first appear in the "Quran Pages" sheet (1..114).
- **Ayat_Index**: for a row `(surat, startAyat..endAyat, page)`, every ayat in `[startAyat, endAyat]` maps to `page`. When ayat ranges for the same surat span multiple rows/pages, an ayat maps to the page of the row whose range contains it (the page on which it begins).
- **Page_Ayat_Index**: the inverse — each page maps to the set of ayats whose resolved page equals it, ordered by surat then ayat.
- **juzFolderForPage**: derived from the `Juz_Index` first-page boundaries — page `p` belongs to the highest juz whose first page ≤ `p`.
- **Surat/Juz browse list** (`suratJuzBrowse`): built by grouping each `SuratInfo` under the juz whose page range contains its `firstPage` — the highest juz whose `JuzInfo.firstPage` ≤ the surat's `firstPage` (the same boundary rule as `juzFolderForPage`). The list is then emitted in reading order: for each juz number 1..30 a `JuzHeader`, immediately followed by that juz's surats ordered ascending by surat number. Since juz boundaries partition the 604 pages and surats are in canonical page order, every surat falls under exactly one juz, so the emitted list contains exactly 30 headers and 114 surat rows, with surat rows ascending 1..114 and juz headers ascending 1..30 across the whole list.

## User Interface Design

The reader is built around a single guiding idea: **the page is the product**. Every Quran page image fills the screen edge to edge, and all controls stay out of the way until the reader asks for them. The aesthetic is calm, uncluttered, and modern — minimal chrome, generous spacing, soft motion, and typography that recedes so the Mushaf can lead. This section specifies the visual language, screen layouts, navigation model, gestures, adaptive behavior, and accessibility for the UI implemented with Jetpack Compose.

### Visual Design Language

- **Design system**: Material 3 (Material You). The app uses Compose `MaterialTheme` with a Material 3 color scheme, dynamic color on Android 12+ (`dynamicLightColorScheme` / `dynamicDarkColorScheme`) with a curated brand fallback palette on older devices. Components use Material 3 variants (`TopAppBar`, `NavigationBar`, `ModalBottomSheet`, `FilledTonalButton`, `ListItem`, `SearchBar`).
- **Brand palette (fallback when dynamic color is unavailable)**: a quiet, paper-and-ink scheme — a warm off-white surface (`#FBF8F2`) with deep ink text (`#1B1A17`) and a muted teal-green primary (`#2E6E5E`) used sparingly for active states, selection, and the page indicator. Accents are restrained; color is used to signal, not decorate.
- **Typography**: Material 3 type scale with a single humanist sans (e.g., the platform default / Roboto Flex or Inter). Headlines for surat names, `titleLarge` for the top bar surat title, `titleSmall` for the page/juz subtitle, `titleMedium` for list rows, `bodyMedium` for translation text. Indonesian translation text is rendered at a comfortable reading size and respects the system font scale. Arabic page content is raster (the page image) so no Arabic font is bundled.
- **Spacing & shape**: an 8dp spacing grid; screen padding of 16dp; list rows with 16dp horizontal / 12dp vertical padding. Material 3 rounded shapes — 28dp for bottom sheets and dialogs, 16dp for cards, 12dp for buttons. Dividers are avoided in favor of whitespace; where separation is needed, a hairline `outlineVariant` is used.
- **Elevation & chrome**: the reader surface is flat and borderless. The top app bar uses a slight tonal elevation or a subtle shadow to lift it above the page surface. Elevation appears only on transient surfaces (bottom sheets, dialogs, snackbars).
- **Motion**: short, soft transitions (Material motion, ~200–250ms, standard easing). Page changes animate horizontally; bottom sheets spring up. Motion honors the system "remove animations" / reduced-motion accessibility setting.
- **Reading modes (light & dark)**: two reading modes that are distinct from, but coordinated with, the chrome theme.
  - *Light reading*: original page image (black letters on white) on the warm off-white surface.
  - *Dark reading (Dark_Mode)*: the page image is rendered **color-inverted** via a Compose `ColorFilter`/`ColorMatrix` (white letters on a near-black background `#0E0E0E`), per Requirement 11. The surrounding chrome (bars, sheets, dialogs) simultaneously adopts the Material 3 dark color scheme so the whole experience is dark, not just the page. The Dark_Mode toggle lives in the top app bar overlay and its state persists (Requirement 11.4).

### Information Architecture & Navigation Model

The reader screen is the home and the persistent backdrop. All primary menu features (Bookmarks, Surat/Juz, Go to, Search, Statistics) plus Translation and Edition are reached from a **permanently visible top app bar**, presented as lightweight surfaces layered over the page so the Mushaf content is always visible behind them. There is no bottom navigation bar on the reader screen.

- **Top app bar (always visible)**: the single persistent chrome strip. It contains:
  - *Leading*: a back/up arrow to exit the reader.
  - *Title area*: the current surat name as primary text (e.g., "Surah Yā-Sīn"), with the page and juz as subtitle below (e.g., "Page 440, Juz' 22"). Both are derived from the page's ayats via the index.
  - *Trailing icons* (most-frequent actions, left to right): **bookmark ribbon** (set/move the Dynamic_Bookmark), **translation/globe** (view page translation), **search**, **dark mode toggle**.
  - *Overflow (⋮) menu*: less-frequent actions — **Surat/Juz browser**, **Go to ayat**, **Add static bookmark**, **Set/Advance tilawah bookmark**, **Statistics**, **Edition selector**.
- **No bottom bar**: the bottom navigation bar is removed from the reader. All feature access is through the top bar trailing icons and the overflow menu described above.
- **Surface choice rationale**:
  - *Bottom sheets* (`ModalBottomSheet`) for Go to, Edition selector, Add/Rename bookmark, Statistics, and per-page Translate — fast, dismissible, keep the page partially visible, reinforce "you never left the page".
  - *Full screens* for Search (needs a results list + keyboard), the Surat/Juz browser (a single long interleaved list of juz headers and surat rows), and the Bookmarks list — these benefit from full height and a back affordance.
- A single back press from any surface returns to the reader.

```mermaid
graph TD
    R[Reader page - permanent top app bar]
    R -->|bookmark icon| BM_SHEET[Add/Set bookmark - bottom sheet]
    R -->|translation icon| TR[Translation - bottom sheet/full screen]
    R -->|search icon| SE[Search - full screen]
    R -->|dark mode icon| R
    R -->|overflow: Surat/Juz| SJ[Surat & Juz browser - full screen]
    R -->|overflow: Go to| GT[Go to - bottom sheet]
    R -->|overflow: Add static bookmark| BM_SHEET
    R -->|overflow: Tilawah bookmark| BM_SHEET
    R -->|overflow: Statistics| STt[Statistics - bottom sheet]
    R -->|overflow: Edition| ED[Edition selector - bottom sheet]
    R -->|back arrow| EXIT[Previous screen / back stack]
    BM_SHEET -->|save/dismiss| R
    SJ -->|select| R
    GT -->|submit| R
    SE -->|select result| TR
    TR -->|open page| R
    ED -->|select| R
    STt -->|dismiss| R
    R -->|bookmarks list| BM[Bookmarks list - full screen]
    BM -->|select| R
```

### Main Reader Screen

The default and central experience.

- **Layout**: a `Scaffold` with a permanently visible `TopAppBar` at the top and the page image filling all remaining screen area below it. The page image is drawn per the orientation-specific display rule (Requirements 1, 10) — in **portrait** the whole Page_Image is fit so it is fully visible within the screen; in **landscape** the Page_Image is scaled to occupy the full screen **width** and is wrapped in a **vertical scroll container** so the reader can scroll to any portion that extends beyond the visible vertical area. There is no bottom navigation bar on the reader screen.
- **Top app bar (always visible)**: the bar is never hidden and does not auto-hide.
  - *Leading*: a back/up arrow (`Icons.AutoMirrored.Filled.ArrowBack`) for exiting the reader.
  - *Title*: the current surat name as `titleLarge` primary text (e.g., "Surah Yā-Sīn"), with "Page {n}, Juz' {m}" as `titleSmall` subtitle immediately beneath — both derived from the page's ayats via the Ayat_Index and Juz_Index.
  - *Trailing actions* (left to right): a **bookmark ribbon icon** (`Icons.Outlined.Bookmark`) to set/move the Dynamic_Bookmark; a **translation/globe icon** (`Icons.Outlined.Translate` or `Icons.Outlined.Language`) to open the per-page Translation sheet; a **search icon** (`Icons.Outlined.Search`) to open the Search screen; a **dark mode toggle icon** (`Icons.Outlined.DarkMode` / `Icons.Outlined.LightMode`) to switch Dark_Mode; and an **overflow (⋮) menu** (`Icons.Default.MoreVert`).
  - *Overflow menu items*: Surat/Juz, Go to ayat, Add static bookmark, Set/Advance tilawah bookmark, Statistics, Edition selector.
- **No bottom bar and no page indicator pill**: the bottom navigation bar is removed entirely. The page/juz context is always visible in the top bar subtitle, so a floating corner pill is unnecessary.
- **Loading & error feedback**:
  - While a page decodes, a subtle centered progress indicator overlays the previous page (kept visible) to honor the "keep current page" rules.
  - On load failure (Requirements 1.4, 7.6, 9.6) the current page stays and a **snackbar** appears: "Couldn't load page {n}." For an edition-specific miss: "Page {n} isn't available in the {edition} edition." with a **Retry** action.

### Bookmarks

The bookmark UI exposes three distinct actions and a unified list that clearly distinguishes the three types.

**Entry points (top app bar)**

Three separate actions are available for the three bookmark types:

- **Set / Move dynamic bookmark** — the **bookmark ribbon icon** in the top app bar trailing area (`Icons.Outlined.Bookmark`). Tapping opens a `ModalBottomSheet` to name and save a Dynamic_Bookmark for the current page. No limit error is ever shown; the previous Dynamic_Bookmark is automatically replaced.
- **Add static bookmark** — available via the overflow (⋮) menu: "Add static bookmark". Tapping opens the same naming bottom sheet but calls `addStatic` rather than `setDynamic`. The overflow item is disabled (dimmed with a tooltip) when 5 Static_Bookmarks already exist.
- **Set / Advance tilawah bookmark** — available via the overflow (⋮) menu: "Set tilawah bookmark". Tapping opens the same naming bottom sheet but calls `setTilawah` for the current page. No limit error is ever shown; the previous Tilawah_Bookmark is replaced and, when the current page is greater than the previous tilawah page, a Reading_Event for the page delta is recorded. A brief confirmation can note "Recorded {n} page(s) read" on a forward advance.

The **Bookmarks list** screen is also accessible via the overflow (⋮) menu: "Bookmarks".

**Add / Rename sheet**

A `ModalBottomSheet` with a single text field (prefilled with a default name containing the page number), a 0–50 character counter, and Save/Cancel. Per Requirement 3 (criteria 10–12):

- Empty/whitespace → default name is applied when Save is pressed.
- 1–50 chars → stored verbatim.
- >50 chars → the field shows an inline error "Name must be 50 characters or fewer" and Save is disabled (the previously stored name is retained on rename).

**Bookmarks list screen**

Full-screen list opened from "Bookmarks" in the top app bar overflow (⋮) menu. It contains all stored bookmarks (all three types) as `ListItem` rows, ordered with the reading-progress entries first (Tilawah_Bookmark then Dynamic_Bookmark, if present) followed by Static_Bookmarks in creation order. Each row shows:

- **Tilawah_Bookmark row**: a reading-progress icon (`Icons.Filled.AutoStories` or `Icons.Filled.MenuBook`) as a leading icon (or a distinct tint), the bookmark name as primary text, "Tilawah progress · Page {n}" as secondary text, and a trailing overflow for Rename / Delete. Deleting it leaves recorded Reading_Events (and therefore the Statistics totals) unchanged.
- **Dynamic_Bookmark row**: a bookmark ribbon icon (`Icons.Filled.Bookmark`) as a leading icon (or a distinct tint), the bookmark name as primary text, "Reading position · Page {n}" as secondary text, and a trailing overflow for Rename / Delete.
- **Static_Bookmark rows**: a pin/star icon (`Icons.Filled.Star` or `Icons.Filled.PushPin`) as a leading icon, the bookmark name as primary text, "Page {n}" as secondary text, and a trailing overflow for Rename / Delete (or swipe-to-delete with undo snackbar).

The leading icon is the visual type discriminator so the reader can tell at a glance which entry is a permanent marker, the reading-position tracker, or the tilawah progress tracker.

Selecting any row navigates the reader to the bookmark's page and closes the list (Requirement 3.15).

**Empty state** (Requirement 3.14): a centered message — a bookmark glyph with "No bookmarks yet. Use the pin icon to save a page permanently, the bookmark icon to mark your reading position, or the tilawah icon to track your reading progress."

**Limit feedback** (Requirement 3.2): attempting to add a 6th Static_Bookmark shows a snackbar: "You've reached the maximum of 5 static bookmarks." Neither the Dynamic_Bookmark nor the Tilawah_Bookmark has a limit; setting either again silently replaces the previous one with no confirmation or error (Requirements 3.5, 3.7).

### Statistics

- **Surface**: a `ModalBottomSheet` titled "Reading statistics", opened from the **Statistics** entry in the top app bar overflow (⋮) menu (Requirement 12.1).
- **Content**: three prominent totals laid out as labelled stat cards/rows — **Today**, **This week**, and **This month** — each showing the pages-read count for that period derived from `StatisticsUiState` (`daily` / `weekly` / `monthly`). The totals come from summing Reading_Events using device-local calendar boundaries (Requirements 12.2–12.4, 12.6).
- **Zero state** (Requirement 12.5): when a period has no Reading_Events, that card shows **0** (e.g., "0 pages") rather than being hidden, so the reader always sees all three periods. When all three are 0, a gentle hint reads "No reading recorded yet. Advance your tilawah bookmark as you read to start tracking progress."
- **Persistence** (Requirement 12.7): the displayed totals reflect all Reading_Events recorded by the Bookmark_Manager, which persist across restarts, so reopening the app preserves accumulated statistics.

### Surat & Juz Browser

- **Layout**: a full screen with a **single, unified, scrollable list** that interleaves juz section headers with the surat rows that begin within each juz, in reading order (Requirement 4.1). It is **not** two separate tabs. Implemented as a Compose `LazyColumn` whose juz headers use `stickyHeader` so the current juz label stays pinned to the top while its surats scroll beneath it. The list order is: **Juz' 1 header → the surats whose first ayat begins in juz 1 → Juz' 2 header → the surats beginning in juz 2 → … → Juz' 30 header → the surats beginning in juz 30**. Because juz headers are ordered ascending by juz number (1..30) and surats appear in canonical order, the surat rows read in ascending surat-number order (1..114) across the whole list and the juz headers read in ascending juz-number order.
- **Juz header row** (`stickyHeader`): shows the juz label including its juz number (e.g., "Juz' 1") as the primary text and the Page_Number of the juz's first page (from the Juz_Index) as a trailing label (Requirement 4.3). It is visually distinct from surat rows (e.g., a subtle tonal `surfaceVariant` background and `titleSmall`/overline styling) so it reads as a section divider. Selecting a juz header navigates to that juz's first page (Requirement 4.5).
- **Surat row**: a `ListItem` showing the **leading** surat number (1–114, e.g., a numbered badge), the **surat name** as primary text, and the **Page_Number on which that surat's first ayat begins** as a trailing label (Requirement 4.2). These are the only fields shown — there is explicitly **no revelation type (Makki/Madani)** and **no verse/ayat count**. Selecting a surat row navigates to the page where the surat's first ayat begins (Requirement 4.4).
- **Surat→juz grouping**: a surat is placed under the juz whose page range contains the surat's first page — i.e., the highest juz whose first Page_Number (from the Juz_Index) is ≤ the surat's starting Page_Number (from the Ayat_Index). This grouping is derived data, not stored per surat. (A surat whose first page coincides with a juz's first page is listed under that juz, immediately after its header.)
- **Feedback**: rows give a ripple on tap; on selection the browser closes and the reader shows the target page. If the target page image fails to load, the reader keeps the current page and shows the load-error snackbar (Requirement 4.8). (Surat/juz numbers come from the fixed interleaved list, so out-of-range selection is not user-reachable from the list; the validation messages of Requirements 4.6/4.7 apply to any programmatic/edge input.)

### Go To Ayat

- **Surface**: a compact `ModalBottomSheet` titled "Go to ayat" with two numeric fields — **Surat** (1–114) and **Ayat** (≥ 1) — using number keyboards, plus a **Go** button.
- **Validation feedback** (Requirement 5):
  - Surat out of 1–114 → inline field error "Enter a surat number from 1 to 114."
  - Ayat < 1 or not present in the surat → inline error "Ayat {a} doesn't exist in surat {s}."
  - Empty / non-whole-number → inline error "Enter whole numbers for surat and ayat."
  - On success the sheet dismisses and the reader shows the page where the ayat begins (Requirement 5.2). The current page is preserved on any rejection.

### Search

- **Surface**: a full screen launched from the **search icon** in the top app bar trailing area. A Material 3 `SearchBar`/`SearchField` is pinned at the top (auto-focused with the keyboard up), accepting 1–200 characters (Requirement 6.1).
- **Results list**: below the field, a scrollable list. Each result row shows the **Indonesian surat name + surat:ayat** as primary, **"Page {n}"** as a trailing/secondary label, and a one-line **snippet** of the matching translation with the matched term emphasized (Requirement 6.2). Results are ordered by surat then ayat (Requirement 6.3).
- **Truncation** (Requirement 6.4): when more than 50 matches exist, the list shows the first 50 and a footer chip/row: "Showing first 50 of many matches — refine your search."
- **States**:
  - *Initial/idle*: a gentle prompt — "Search the Indonesian translation of any ayat."
  - *No results* (Requirement 6.5): centered "No ayat matched "{query}". Try different words."
  - *Empty/whitespace query* (Requirement 6.7): the Go/search action is inert and a helper line / snackbar says "Enter some text to search."
- **Selecting a result** (Requirement 6.6): opens the Translation view for that ayat, from which the reader can open the page; selecting can also navigate directly to the page containing the ayat.

### Translation View

Two presentations share one visual style (`bodyMedium` translation text, a clear ayat header):

- **Per-ayat** (from Search or Go-to context): a `ModalBottomSheet` (or full screen on small content) showing a header with **surat number, Indonesian Surat_Name, ayat number, and the page number** the ayat begins on (Requirement 8.3), the translation paragraph, and an **"Open page"** action that navigates the reader to that page (Requirement 8.4).
- **Per-page** (from the **translation/globe icon** in the top app bar while reading): a scrollable sheet listing every ayat on the current page in order (surat then ayat), each entry headed by surat number, Indonesian Surat_Name, and ayat number, followed by its translation (Requirements 8.6, 8.7).
- **Unavailable text** (Requirement 8.5): if an ayat's translation file can't be read, that entry shows an inline "Translation unavailable for this ayat." while the rest of the list still renders.

### Edition Selector

- **Surface**: a `ModalBottomSheet` titled "Mushaf edition" listing available editions discovered under `files/mushaf/` (Requirement 9.1) as single-choice rows (radio/`ListItem` with a trailing check). The active edition is clearly marked (Requirement 9.3); `madinah` is active on first run (Requirement 9.2).
- **Selection** (Requirement 9.4): choosing an edition dismisses the sheet and re-renders the current page from the new edition, preserving the page number. If that page can't be loaded in the chosen edition, the previous page stays and a snackbar reports "Page {n} isn't available in the {edition} edition" (Requirement 9.6).

### Gestures & Feedback

The page surface is gesture-first; the gesture layer handles horizontal swipe page navigation (see ReaderViewModel).

- **Swipe to change page** (Requirement 2): a horizontal swipe flips pages with a horizontal slide animation — right-to-left = next, left-to-right = previous. Swipes traveling < 20% of the viewer width snap back with no change (Requirement 2.5).
- **Boundary indication** (Requirements 2.3, 2.4): at page 604 a next-swipe and at page 1 a previous-swipe produce a visible edge feedback — an overscroll **stretch/glow** at the leading edge plus a brief snackbar/pill "You're on the last page." / "You're on the first page." The page does not change.
- **Tactile/visual feedback**: ripples on controls, overscroll glow at page boundaries, and short haptic ticks on page flip and boundary hit (where the device supports haptics and the user hasn't disabled them).

### Responsive & Adaptive Layout

The UI adapts using Material 3 **window size classes** (`WindowSizeClass`) and orientation, applying the orientation-specific display rule to the available area (Requirement 10).

- **Phone, portrait**: single full-screen page with the whole Page_Image fit within the screen below the top app bar; bottom sheets full-width.
- **Phone, landscape**: the Page_Image is scaled to the full screen width inside a vertical scroll container so the reader can scroll through the taller-than-screen page; the top app bar remains visible; sheets cap their width and center.
- **Tablet (medium/expanded width)**: the orientation-specific rule applies to the larger area — in portrait the page fits centered with comfortable side margins so it doesn't stretch awkwardly; in landscape the page fills the width and scrolls vertically. The Surat/Juz browser and Bookmarks may use a **list-detail / wider two-pane** arrangement on expanded widths (e.g., the surat list beside the reader), and bottom sheets become centered dialogs or side sheets where appropriate.
- **Orientation change** (Requirement 10.3): the current page and reading context are preserved and the display rule for the new orientation is re-applied (portrait fit-to-screen, landscape full-width with vertical scroll). Navigation surfaces re-flow but keep their state.

### Accessibility

- **Touch targets**: all interactive controls meet the ≥ 48dp minimum target size; list rows and icon buttons are sized accordingly with adequate spacing.
- **Content descriptions**: every icon-only control (Dark mode toggle, Add bookmark, navigation icons, page-indicator, Open page) has a meaningful `contentDescription`. The page image carries a description identifying the current page and surat (e.g., "Quran page 3, Surat Al-Baqarah") rather than being silent.
- **Dynamic type**: all text (translation, list rows, dialogs, snackbars) respects the system font scale; layouts use scalable units (`sp`) and avoid fixed text heights so larger fonts reflow without clipping. (The Arabic page content is an image; in landscape its full width fills the screen and it scrolls vertically, while translation text scales via the system font scale.)
- **Color & contrast**: text and chrome meet WCAG AA contrast in both light and dark schemes; selection/active states are not signaled by color alone (they pair color with a check, label, or weight change).
- **Screen readers**: surfaces use proper semantics — the search field is announced as a search field, results and the Surat/Juz browser as lists with item position, and the Surat/Juz browser's sticky juz headers are announced as section headings; focus moves to opened sheets/dialogs and returns to the trigger on dismiss.
- **Reduced motion**: page-flip and overlay transitions fall back to instant/cross-fade when the system animation scale is reduced.
- **Live feedback**: validation errors and snackbars are exposed via accessibility live regions so they're announced when they appear.

> Full WCAG conformance can't be auto-verified; final validation requires manual testing with TalkBack/assistive technologies and accessibility expert review. The points above are design intents that the UI implementation must satisfy.

## Correctness Properties

*A property is a characteristic or behavior that should hold true across all valid executions of a system — essentially, a formal statement about what the system should do. Properties serve as the bridge between human-readable specifications and machine-verifiable correctness guarantees.*

The properties below were derived from the acceptance-criteria prework and consolidated to remove redundancy. They cover the testable logic of the application: index construction, ayat↔page resolution, navigation, bookmark and input validation, tilawah advance and Reading_Event recording, statistics aggregation, search, and persistence round-trips. UI rendering, layout fit, and pixel-level color inversion are validated by unit/snapshot tests (see Testing Strategy) rather than properties.

### Property 1: Page path resolution is well-formed

*For any* Page_Number in 1..604 and any active edition, `resolvePath` returns a path of the form `files/mushaf/{edition}/juz-{NN}/{page}.png` where `NN` is the juz folder whose page range contains the Page_Number and the filename (excluding `.png`) equals the Page_Number.

**Validates: Requirements 1.2, 7.1, 7.2**

### Property 2: Out-of-range page requests are rejected

*For any* integer Page_Number less than 1 or greater than 604, the page request is rejected without changing the currently displayed Page_Number.

**Validates: Requirements 1.3, 7.5**

### Property 3: Next/previous navigation with boundaries

*For any* current Page_Number `p`, a right-to-left swipe yields `min(p+1, 604)` and a left-to-right swipe yields `max(p-1, 1)`; when `p` is 604 a next-swipe keeps 604 and emits a LAST_PAGE boundary hint, and when `p` is 1 a previous-swipe keeps 1 and emits a FIRST_PAGE boundary hint.

**Validates: Requirements 2.1, 2.2, 2.3, 2.4**

### Property 4: Sub-threshold swipes do not navigate

*For any* horizontal swipe whose travel distance is less than 20% of the Page_Viewer width, the current Page_Number is unchanged.

**Validates: Requirements 2.5**

### Property 5: Ayat-to-page mapping is in range and consistent

*For any* valid Ayat (surat 1..114 and an ayat number that exists within that surat), `pageForAyat` returns a Page_Number in 1..604 equal to the Page_Number of the Surat_Page_Index row whose ayat range contains that ayat; in particular `pageForSurat(s)` equals `pageForAyat(s, 1)`.

**Validates: Requirements 4.4, 5.2, 7.3, 8.4**

### Property 6: Page-ayat index is the consistent inverse of ayat-to-page

*For any* valid Ayat `a`, `a` appears in `ayatsOnPage(pageForAyat(a))`, and for any Page_Number the list returned by `ayatsOnPage` is ordered ascending by surat number and, within a surat, ascending by ayat number.

**Validates: Requirements 6.6, 8.6**

### Property 7: Surat and juz lists are complete and ordered, and the interleaved browse list is well-formed

*For any* loaded index, `surats()` contains exactly 114 entries strictly ascending by surat number 1..114 (numbers assigned by canonical appearance order in the Surat_Page_Index), and `juzList()` contains exactly 30 entries strictly ascending by juz number 1..30. Furthermore, `suratJuzBrowse()` contains exactly 30 `JuzHeader` items and 114 `SuratRow` items where, reading the list front to back, the juz headers appear in strictly ascending juz order 1..30 and the surat rows appear in strictly ascending surat order 1..114, and every `SuratRow` is positioned after the `JuzHeader` of the juz whose page range contains that surat's starting page (the highest juz whose first page ≤ the surat's `startPage`) and before the next `JuzHeader`.

**Validates: Requirements 4.1, 7.4**

### Property 8: Surat and juz selection navigate correctly

*For any* surat number 1..114, selecting its row navigates to that surat's first-ayat Page_Number; *for any* juz number 1..30, selecting its header navigates to that juz's first Page_Number from the Juz_Index.

**Validates: Requirements 4.4, 4.5**

### Property 9: Invalid selections and inputs are rejected without navigation

*For any* surat number outside 1..114, juz number outside 1..30, ayat number less than 1 or not existing in the specified surat, or any empty/non-whole-number surat-or-ayat input, the request is rejected, the current Page_Number is preserved, and an explanatory message is produced.

**Validates: Requirements 4.6, 4.7, 5.3, 5.4, 5.5**

### Property 10: Adding a static bookmark under the limit references the current page

*For any* reader state holding fewer than 5 Static_Bookmarks, calling `addStatic(page, name)` returns `AddStaticResult.Added`, increases the Static_Bookmark count by exactly one, and the new entry in `list()` has `type = STATIC` and `page` equal to the supplied page number.

**Validates: Requirements 3.1**

### Property 11: The five-static-bookmark limit is enforced

*For any* reader state holding exactly 5 Static_Bookmarks, an `addStatic` call returns `AddStaticResult.LimitReached`, the stored Static_Bookmark list is unchanged (count remains 5), and a limit-reached message is surfaced.

**Validates: Requirements 3.2**

### Property 12: Setting the dynamic bookmark always replaces the previous one

*For any* page number in 1..604 and any prior state of the Dynamic_Bookmark (absent or present), calling `setDynamic(page, name)` results in exactly one entry with `type = DYNAMIC` in `list()` and that entry's `page` equals the supplied page number. No limit error is ever produced by `setDynamic`.

**Validates: Requirements 3.4, 3.5**

### Property 13: Bookmark name rules apply uniformly to all three types

*For any* bookmark (Static, Dynamic, or Tilawah) and any name input: if the trimmed value is empty or whitespace-only, the stored name is a default name containing the referenced Page_Number; if the trimmed length is 1..50, the stored name equals that trimmed value; if the length exceeds 50, the input is rejected (`RenameResult.TooLong`), any previously stored name is retained unchanged, and a maximum-length message is produced.

**Validates: Requirements 3.10, 3.11, 3.12, 3.16**

### Property 14: Bookmarks list exposes all entries with correct fields and type

*For any* combination of stored Static_Bookmarks (0..5), an optional Dynamic_Bookmark, and an optional Tilawah_Bookmark, `list()` returns exactly those bookmarks — no more, no fewer — each entry carrying its correct `name`, `page`, and `type` discriminator (`STATIC`, `DYNAMIC`, or `TILAWAH`), so the three types are always distinguishable.

**Validates: Requirements 3.13**

### Property 15: Deleting a bookmark removes it from the list

*For any* stored Static_Bookmark, calling `deleteStatic(id)` removes that entry from `list()` (count decreases by one, that `id` is absent); *for any* state where a Dynamic_Bookmark exists, calling `deleteDynamic()` results in no `DYNAMIC` entry in `list()`; *for any* state where a Tilawah_Bookmark exists, calling `deleteTilawah()` results in no `TILAWAH` entry in `list()`.

**Validates: Requirements 3.17, 3.18, 3.19**

### Property 16: Bookmark operations round-trip through persistence

*For any* sequence of valid `addStatic`, `setDynamic`, `setTilawah`, `rename`, `deleteStatic`, `deleteDynamic`, and `deleteTilawah` operations, the bookmark list reloaded after an application restart equals the in-memory list, preserving each entry's referenced Page_Number, name, and type; selecting any stored bookmark entry navigates to its referenced Page_Number.

**Validates: Requirements 3.15, 3.20**

### Property 17: Reader settings round-trip through persistence

*For any* value assigned to last page (1..604), active edition, or dark-mode flag, reloading that setting after an application restart returns the same value.

**Validates: Requirements 1.5, 9.5, 11.4**

### Property 18: Search results match, are ordered, and are capped

*For any* corpus of ayats and any query containing at least one non-whitespace character, every returned match's translation text contains the query (case-insensitive), the results are ordered ascending by surat number then ayat number, the result list has at most 50 entries with the truncated flag set if and only if the total number of matches exceeds 50, and each match carries its surat number, ayat number, Page_Number, and a snippet.

**Validates: Requirements 6.2, 6.3, 6.4**

### Property 19: Empty queries are rejected and absent queries return no matches

*For any* query consisting only of whitespace, the search is rejected with a request-text message; *for any* query that occurs in no ayat of the corpus, the result is empty (a no-match indication).

**Validates: Requirements 6.5, 6.7**

### Property 20: Dark mode is preserved across navigation

*For any* dark-mode state, navigating to a different Page_Number preserves the dark-mode flag so the newly displayed page is rendered with the same mode.

**Validates: Requirements 11.3**

### Property 21: Edition switch preserves the current page

*For any* current Page_Number and any available edition, switching to that edition keeps the current Page_Number unchanged (only the source edition of the displayed image changes).

**Validates: Requirements 9.4**

### Property 22: Orientation change preserves the current page

*For any* current Page_Number, an orientation change between portrait and landscape preserves the current Page_Number and re-applies the per-orientation display rule for the new orientation (portrait fit-to-screen, landscape full-width with vertical scrolling).

**Validates: Requirements 10.3**

### Property 23: Translation view exposes required fields

*For any* Ayat shown in the Translation_View (single ayat or per-page list), the produced view data includes the surat number, the Indonesian Surat_Name, the ayat number, and (for the single-ayat view) the Page_Number on which the ayat begins.

**Validates: Requirements 8.3, 8.7**

### Property 24: Setting the tilawah bookmark always yields exactly one entry with no limit error

*For any* page number in 1..604 and any prior state of the Tilawah_Bookmark (absent or present), calling `setTilawah(page, name)` results in exactly one entry with `type = TILAWAH` in `list()` whose `page` equals the supplied page number, and `setTilawah` never produces a limit error.

**Validates: Requirements 3.6, 3.7**

### Property 25: Tilawah forward advance records the page delta; equal/lower advance records nothing

*For any* previous Tilawah_Bookmark page `prev` and any new page `cur` in 1..604, advancing the Tilawah_Bookmark from `prev` to `cur` records a new Reading_Event with `pagesRead = cur − prev` dated to the current device-local calendar day when `cur > prev`, and records no Reading_Event (leaving the existing Reading_Event set unchanged, never subtracting) when `cur ≤ prev`. Setting the first-ever Tilawah_Bookmark (no previous page) records no Reading_Event.

**Validates: Requirements 3.8, 3.9**

### Property 26: Statistics aggregation sums events within the device-local day, week, and month

*For any* set of Reading_Events and any reference date, `aggregate(events, referenceDate)` returns `daily`, `weekly`, and `monthly` totals each equal to the sum of `pagesRead` over exactly the Reading_Events whose date falls within, respectively, the device-local calendar day, week, and month of the reference date; a period containing no Reading_Events yields 0 for that period.

**Validates: Requirements 12.2, 12.3, 12.4, 12.5, 12.6**

### Property 27: Reading events round-trip through persistence and survive tilawah deletion

*For any* sequence of recorded Reading_Events, the events reloaded after an application restart equal the in-memory events (preserving each `pagesRead` and `date`), and deleting the Tilawah_Bookmark leaves the recorded Reading_Event set unchanged; the day/week/month statistics derived from the reloaded events therefore equal those derived before the restart.

**Validates: Requirements 3.19, 3.20, 12.7**

## Error Handling

The application keeps the reader on a stable, visible page whenever an operation fails, and surfaces a specific, actionable message.

- **Out-of-range page request** (Requirements 1.3, 7.5): `ReaderViewModel` validates the requested Page_Number against 1..604 before any I/O. Invalid requests are dropped and the current page remains; a boundary indication is shown for swipe-at-edge cases (Requirements 2.3, 2.4).
- **Page image fails to load** (Requirements 1.4, 4.8, 7.6, 9.6): `PageImageRepository.loadPage` returns a failure `Result`. The current page stays visible and a `PageLoadError` carrying the offending Page_Number is emitted to the UI. When the failure is specific to the active edition, the message states the page is unavailable in the selected edition.
- **Translation text missing** (Requirement 8.5): `TranslationRepository.ayatText` returns a failure `Result`; the Translation_View shows an "unavailable" message for that ayat and continues to render other ayats on the page.
- **Invalid navigation/search input** (Requirements 4.6, 4.7, 5.3, 5.4, 5.5, 6.7): validated in the corresponding ViewModel before lookup; rejected input yields a descriptive message and leaves the current page unchanged.
- **Bookmark limit / name length** (Requirements 3.2, 3.12): enforced in `BookmarkRepository`; rejections return typed results (`AddStaticResult.LimitReached`, `RenameResult.TooLong`) the UI maps to messages, with existing state retained. Neither the Dynamic_Bookmark nor the Tilawah_Bookmark has a limit; `setDynamic` and `setTilawah` never return a limit error.
- **Tilawah advance / Reading_Event recording** (Requirements 3.8, 3.9, 3.19): a Reading_Event is recorded only on a strictly-forward Tilawah_Bookmark advance, with `pagesRead = current − previous` dated to the current device-local day; equal/lower advances record nothing and never subtract. Deleting the Tilawah_Bookmark removes only the bookmark and leaves all recorded Reading_Events intact. Recording is persisted via `ReadingStatsRepository`; a recording failure surfaces as a non-fatal error and does not roll back the bookmark advance.
- **Statistics aggregation / empty periods** (Requirements 12.5, 12.6, 12.7): `ReadingStatsRepository.statsFor`/`aggregate` computes day/week/month totals from persisted Reading_Events using device-local calendar boundaries; a period with no events deterministically yields 0 rather than an error or missing value. Because totals derive from persisted events, they survive restarts.
- **Index/asset initialization failure**: if `quran_index.json` or the translation corpus cannot be read, repositories surface a load failure; the app shows a non-fatal error state rather than crashing, and page display (which depends only on image assets and the juz-folder map) degrades gracefully where possible.

All repository methods return `Result<T>` (or typed sealed results) rather than throwing across layer boundaries, so ViewModels can translate failures into UI state deterministically.

## Testing Strategy

The strategy combines property-based tests for universal logic, example-based unit tests for specific scenarios and error paths, integration tests for asset I/O, and UI/snapshot tests for rendering.

### Property-based tests

PBT applies to this feature because the core logic (index construction, ayat↔page resolution, navigation arithmetic, validation rules, search, and persistence round-trips) consists of pure functions with large input spaces and clear universal properties.

- **Library**: [kotest-property](https://kotest.io/docs/proptest/property-based-testing.html) (Kotlin) for JVM-side property tests. Property-based testing is NOT implemented from scratch.
- **Iterations**: each property test runs a minimum of 100 generated cases.
- **Tagging**: each property test is annotated with a comment in the form
  `// Feature: quran-reader, Property {number}: {property_text}`
  referencing the matching property in this document.
- **Coverage**: Properties 1–27 above each map to a single property-based test. Generators produce: page numbers (including out-of-range), valid/invalid ayat references built from the real index, swipe distances and gesture sequences, bookmark name strings (empty, whitespace, 1..50, >50), static bookmark operation sequences (0..5 bookmarks), dynamic bookmark replacement sequences, tilawah advance sequences (forward, equal, and lower page moves) and the Reading_Events they produce, synthetic Reading_Event lists with assorted dates plus reference dates (including empty periods) for the statistics aggregator, settings values, and synthetic translation corpora plus query strings (matching, non-matching, whitespace-only).
- **Determinism**: index, persistence, and I/O boundaries are abstracted behind interfaces so property tests run against in-memory fakes (in-memory bookmark store, in-memory reading-events store, in-memory settings, supplied corpus) with no Android dependencies. The statistics aggregator (`aggregate`) is a pure function tested directly with a supplied reference date, so day/week/month bucketing is exercised deterministically without depending on the wall clock.

### Unit tests (example-based)

Used for specific scenarios and error/edge cases not expressed as universal properties:

- Fresh-install defaults: first launch shows page 1 and `madinah` edition active (Requirements 1.1, 9.2).
- Empty bookmark list message (Requirement 3.14); bookmark list rows show name, page, and type discriminator across all three types (Requirement 3.13).
- Statistics surface renders the Today/This week/This month totals from `StatisticsUiState`, including the all-zero hint state (Requirements 12.1, 12.5).
- Page/translation load-failure handling and messages (Requirements 1.4, 4.8, 7.6, 8.5, 9.6).
- Input acceptance bounds for Go to and Search (Requirements 5.1, 6.1).
- Edition selector lists editions and marks the active one (Requirement 9.3).

### Integration tests

- Asset enumeration: available editions are derived from the subfolders under `files/mushaf/` (Requirement 9.1) — 1–3 representative cases against bundled assets.
- Build-time `quran.xlsx` → `quran_index.json` conversion: verify the generated index covers 114 surat, 30 juz, and maps every ayat to a page in 1..604 against the real spreadsheet.
- Room and DataStore persistence wired correctly (smoke-level), complementing the logic-level round-trip Properties 16, 17, and 27. This includes the Reading_Event Room table backing `ReadingStatsRepository` and verifying that the Bookmark_Manager records an event on a forward tilawah advance through the real Room layer (1–2 representative cases).

### UI / snapshot tests

- Orientation-specific rendering: portrait fits the whole page within the screen; landscape scales the page to full screen width with vertical scrolling — on phone and tablet form factors (Requirements 10.1, 10.2, 10.4).
- Dark-mode color inversion applied to the page image and removed when disabled (Requirements 11.1, 11.2) — snapshot comparison of the rendered surface.

### Out of scope for automated assertion

Timing budgets (Requirements 1.2 "within 1 second", 2.1/2.2 "within 500 ms", 6.2 "within 2 seconds") are validated by manual/performance profiling rather than unit or property tests; the corresponding logic correctness is covered by Properties 1, 3, and 15.
