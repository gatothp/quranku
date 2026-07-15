# Design Document: Long-Press Ayat

## Overview

This feature adds long-press gesture detection to the Quran reader screen so users can press and hold on any ayat to reveal a floating context menu with two actions: view the Indonesian translation for that ayat, or toggle it as a favorite. Resolving the pressed position to an ayat relies on bounding-box data bundled in `assets/files/bbox.json`, which maps every ayat on every page to its pixel rectangle in the original Mushaf PNG coordinate space.

The feature also migrates the Favorites system from page-based storage (`page: Int`) to surat+ayat-based storage (`surat: Int`, `ayat: Int`), aligning favorites semantics with the new ayat-level context menu. The existing FavoritesScreen, FavoritesViewModel, FavoritesRepository, FavoriteEntity, and related classes are all updated accordingly.

New components introduced: `AyatBbox` / `AyatRef` domain models, `BboxRepository`, `LongPressAyatViewModel`, `AyatContextMenuState`, and `AyatContextMenu` composable.

---

## File Locations

### New Files

| File | Purpose |
|------|---------|
| `domain/model/AyatBbox.kt` | `AyatBbox`, `AyatRef` data classes |
| `domain/repository/BboxRepository.kt` | `BboxRepository` interface |
| `data/BboxRepositoryImpl.kt` | Loads and caches `bbox.json` from assets |
| `viewmodel/LongPressAyatViewModel.kt` | Hit-test, state, favorites toggle, translation trigger |
| `ui/screens/AyatContextMenu.kt` | Floating overlay composable |

### Modified Files

| File | Changes |
|------|---------|
| `domain/model/Favorite.kt` | `FavoriteEntry`: replace `page` with `surat`+`ayat`; add `FavoriteAddResult.InvalidAyat` |
| `domain/repository/FavoritesRepository.kt` | `add(surat, ayat, name)` replaces `add(page, name)`; add `isFavorited(surat,ayat)` |
| `data/FavoritesRepositoryImpl.kt` | Implement updated interface; update name-default rule |
| `data/room/FavoriteEntity.kt` | Replace `page` column with `surat`+`ayat` columns; update `toDomain()` |
| `data/room/FavoritesDao.kt` | Add `isFavorited(surat,ayat)` query; update `getById` return |
| `data/room/AppDatabase.kt` | Bump version to 5; keep `fallbackToDestructiveMigration()` |
| `viewmodel/FavoritesViewModel.kt` | Replace `isPageFavorited(page)` with `isAyatFavorited(surat,ayat)`; update `navigateToFavorite` |
| `viewmodel/ViewModelFactory.kt` | Add `LongPressAyatViewModel` case |
| `ui/screens/FavoritesScreen.kt` | Display "Surat X, Ayat Y" instead of "Page N" |
| `ui/screens/ReaderScreen.kt` | Add long-press `pointerInput`, `onGloballyPositioned`, `LongPressAyatViewModel` param |
| `QurankulApplication.kt` | Expose `bboxRepository` singleton |
| `QurankulApp.kt` | Instantiate `longPressAyatVm`; wire snackbar and translation sheet |


---

## Domain Models

### `AyatBbox` and `AyatRef`

**File:** `app/src/main/java/com/quranku/app/domain/model/AyatBbox.kt`

```kotlin
package com.quranku.app.domain.model

/**
 * One bounding-box record from bbox.json.
 * All coordinates are in original PNG pixel space (1200 × 1754 px).
 */
data class AyatBbox(
    val id: Int,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val surat: Int,
    val ayat: Int
)

/**
 * A (surat, ayat) pair that uniquely identifies one verse.
 * Used as the canonical reference throughout the long-press flow.
 */
data class AyatRef(val surat: Int, val ayat: Int)
```

### Updated `FavoriteEntry`

**File:** `app/src/main/java/com/quranku/app/domain/model/Favorite.kt`

```kotlin
data class FavoriteEntry(
    val id: Long,
    val surat: Int,   // was: page: Int
    val ayat: Int,    // NEW
    val name: String,
    val createdAt: Long
)

// New result variant for out-of-range surat/ayat
sealed interface FavoriteAddResult {
    data class Added(val entry: FavoriteEntry) : FavoriteAddResult
    data object InvalidAyat : FavoriteAddResult      // replaces InvalidPage
    data object DatabaseError : FavoriteAddResult
}
```

`FavoriteDeleteResult` and `FavoriteRenameResult` remain unchanged.

---

## Repository Interfaces

### `BboxRepository`

**File:** `app/src/main/java/com/quranku/app/domain/repository/BboxRepository.kt`

```kotlin
interface BboxRepository {
    /** Returns all AyatBbox records for [page] (1-based). Empty list if page unknown. */
    fun bboxesForPage(page: Int): List<AyatBbox>
}
```

Loading is eager (on first access) and the result is cached in memory for the process lifetime.

### Updated `FavoritesRepository`

```kotlin
interface FavoritesRepository {
    fun list(): Flow<List<FavoriteEntry>>
    suspend fun add(surat: Int, ayat: Int, name: String?): FavoriteAddResult
    suspend fun delete(id: Long): FavoriteDeleteResult
    suspend fun rename(id: Long, name: String?): FavoriteRenameResult
    // NEW — cheap synchronous check against the in-memory Flow snapshot
    suspend fun isFavorited(surat: Int, ayat: Int): Boolean
}
```

`add(page, name)` is removed. All callers (FavoritesViewModel, LongPressAyatViewModel) migrate to `add(surat, ayat, name)`.


---

## Data Layer

### `BboxRepositoryImpl`

**File:** `app/src/main/java/com/quranku/app/data/BboxRepositoryImpl.kt`

```kotlin
class BboxRepositoryImpl(private val context: Context) : BboxRepository {

    // Loaded once; null until first call
    private var index: Map<Int, List<AyatBbox>>? = null

    @Synchronized
    private fun ensureLoaded() {
        if (index != null) return
        index = try {
            val json = context.assets.open("files/bbox.json")
                .bufferedReader().use { it.readText() }
            parseBboxJson(json)        // returns Map<Int, List<AyatBbox>>
        } catch (_: Exception) {
            emptyMap()                 // Requirement 1.2: no unhandled exception
        }
    }

    override fun bboxesForPage(page: Int): List<AyatBbox> {
        if (page < 1 || page > 604) return emptyList()
        ensureLoaded()
        return index?.get(page) ?: emptyList()
    }
}
```

**JSON parsing:** The top-level object has keys `"pageN"` (e.g. `"page1"`). Each value is an array of objects with fields `id`, `x`, `y`, `width`, `height`, `surat`, `ayat`. Use `org.json.JSONObject` (already on Android) or Gson/kotlinx.serialization matching the existing project convention.

### Updated `FavoriteEntity`

**File:** `app/src/main/java/com/quranku/app/data/room/FavoriteEntity.kt`

```kotlin
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "surat")      val surat: Int,      // replaces "page"
    @ColumnInfo(name = "ayat")       val ayat: Int,       // NEW
    @ColumnInfo(name = "name")       val name: String,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

fun FavoriteEntity.toDomain() = FavoriteEntry(
    id = id, surat = surat, ayat = ayat, name = name, createdAt = createdAt
)
```

### Updated `FavoritesDao`

```kotlin
@Dao
interface FavoritesDao {
    @Query("SELECT * FROM favorites ORDER BY created_at ASC")
    fun observeAll(): Flow<List<FavoriteEntity>>

    @Insert
    suspend fun insert(entity: FavoriteEntity): Long

    @Query("SELECT * FROM favorites WHERE id = :id")
    suspend fun getById(id: Long): FavoriteEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE surat = :surat AND ayat = :ayat)")
    suspend fun isFavorited(surat: Int, ayat: Int): Boolean   // NEW

    @Query("SELECT * FROM favorites WHERE surat = :surat AND ayat = :ayat LIMIT 1")
    suspend fun findBySuratAyat(surat: Int, ayat: Int): FavoriteEntity?  // NEW

    @Query("DELETE FROM favorites WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE favorites SET name = :name WHERE id = :id")
    suspend fun updateName(id: Long, name: String)
}
```

### Updated `FavoritesRepositoryImpl`

Key changes:
- `add(surat, ayat, name)`: validate `surat in 1..114 && ayat >= 1`; default name becomes `"Surat {surat}, Ayat {ayat}"` instead of `"Page {page}"`.
- `rename`: default name becomes `"Surat {surat}, Ayat {ayat}"`.
- `isFavorited(surat, ayat)`: delegates to `dao.isFavorited(surat, ayat)`.
- Remove all references to `page`.

### Room Migration — `AppDatabase`

```kotlin
@Database(
    entities = [ReadingEventEntity::class, TilawahBookmarkEntity::class,
                UserBookmarkEntity::class, FavoriteEntity::class],
    version = 5,          // bumped from 4
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() { /* DAOs unchanged */ }
```

`fallbackToDestructiveMigration()` is already present in `QurankulApplication.database` and is the accepted strategy for this project. The `favorites` table is rebuilt from scratch; existing data is dropped.


---

## `LongPressAyatViewModel`

**File:** `app/src/main/java/com/quranku/app/viewmodel/LongPressAyatViewModel.kt`

### State

```kotlin
sealed interface AyatContextMenuState {
    data object Hidden : AyatContextMenuState
    data class Visible(
        val ayatRef: AyatRef,
        val screenPosition: Offset,   // in dp relative to the full screen
        val isFavorited: Boolean,
        val suratDisplayName: String  // e.g. "Al-Fatiha" or "Surat 1"
    ) : AyatContextMenuState
}
```

### Public API

```kotlin
class LongPressAyatViewModel(
    private val bboxRepository: BboxRepository,
    private val favoritesRepository: FavoritesRepository
) : ViewModel() {

    val menuState: StateFlow<AyatContextMenuState>

    /**
     * Called by ReaderScreen when a long-press fires.
     *
     * @param page             Current Quran page number (1-604).
     * @param touchOffset      Touch position relative to the top-left of the rendered image
     *                         composable in px (already offset-corrected by the caller).
     * @param renderedImageSize  Actual rendered pixel size of the Image composable.
     * @param renderedImageOffset  Top-left offset of the Image composable within its parent
     *                             Box, in px (for letterboxing correction).
     */
    fun onLongPress(
        page: Int,
        touchOffset: Offset,
        renderedImageSize: IntSize,
        renderedImageOffset: IntOffset
    )

    /** Dismisses the menu and calls TranslationViewModel.loadSingleAyat via callback. */
    fun onTranslationAction(onLoadTranslation: (surat: Int, ayat: Int) -> Unit)

    /** Dismisses the menu and toggles favorite for the current ayatRef. */
    fun onFavoriteAction(onResult: (FavoriteActionResult) -> Unit)

    /** Dismiss without action (tap-outside, back press, page change). */
    fun onDismiss()
}

sealed interface FavoriteActionResult {
    data object Added : FavoriteActionResult
    data object Removed : FavoriteActionResult
    data object Error : FavoriteActionResult
}
```

### `onLongPress` Implementation Detail

```kotlin
fun onLongPress(page, touchOffset, renderedImageSize, renderedImageOffset) {
    // 1. Map touch → original image coordinates (see Coordinate Mapping section)
    val originalPx = mapToOriginalImageSpace(
        touchOffset, renderedImageSize, renderedImageOffset
    )

    // 2. Hit-test against bbox list
    val bboxes = bboxRepository.bboxesForPage(page)
    val hit = bboxes.firstOrNull { bbox ->
        originalPx.x >= bbox.x && originalPx.x < bbox.x + bbox.width &&
        originalPx.y >= bbox.y && originalPx.y < bbox.y + bbox.height
    }

    if (hit == null) {
        _menuState.value = AyatContextMenuState.Hidden
        return
    }

    viewModelScope.launch {
        val favorited = favoritesRepository.isFavorited(hit.surat, hit.ayat)
        _menuState.value = AyatContextMenuState.Visible(
            ayatRef = AyatRef(hit.surat, hit.ayat),
            screenPosition = touchOffset,      // caller provides screen-space position
            isFavorited = favorited,
            suratDisplayName = "Surat ${hit.surat}"   // enhanced with index name in wiring layer
        )
    }
}
```


---

## Coordinate Mapping Algorithm

The Mushaf PNGs were generated at a fixed resolution. The bbox coordinates reference that same pixel space.

**Constants:**
```kotlin
const val ORIGINAL_IMAGE_WIDTH  = 1200
const val ORIGINAL_IMAGE_HEIGHT = 1754
```

### Portrait Mode (`ContentScale.Fit`)

The image is scaled uniformly to fit inside the available area. If the aspect ratio differs from the screen, letterboxing (empty space) appears at the top and/or bottom. The `Image` composable fills the available `fillMaxSize()` box but the actual pixels are inset.

`onGloballyPositioned` on the `Image` composable provides:
- `layoutCoordinates.size` → rendered pixel dimensions of the composable slot
- `layoutCoordinates.positionInRoot()` → top-left in root coordinates

Because `ContentScale.Fit` keeps the entire image visible:
```
renderedWidth  = layoutCoordinates.size.width
renderedHeight = layoutCoordinates.size.height

// The actual image pixels are centered within the slot.
// Compute how much of the slot is image vs padding:
val scaleX = ORIGINAL_IMAGE_WIDTH.toFloat()  / renderedWidth
val scaleY = ORIGINAL_IMAGE_HEIGHT.toFloat() / renderedHeight
val scale  = minOf(scaleX, scaleY)   // ContentScale.Fit uses the smaller scale

val actualImageWidth  = ORIGINAL_IMAGE_WIDTH  / scale   // px in rendered space
val actualImageHeight = ORIGINAL_IMAGE_HEIGHT / scale

// Letterbox offsets (how far the image is inset from the composable slot top-left)
val offsetX = (renderedWidth  - actualImageWidth)  / 2f
val offsetY = (renderedHeight - actualImageHeight) / 2f
```

Mapping a touch at `(touchX, touchY)` relative to the **composable slot top-left**:
```
originalX = (touchX - offsetX) * scale
originalY = (touchY - offsetY) * scale
```

### Landscape Mode (`ContentScale.FillWidth` + vertical scroll)

The image width is stretched to fill the screen width, and the user scrolls vertically. There is no horizontal letterboxing; vertical overflow is handled by the scroll container.

```
val scale = ORIGINAL_IMAGE_WIDTH.toFloat() / renderedWidth
// No offsetX; no offsetY letterbox (image top is scroll origin)

// However, the image is inside a verticalScroll container.
// The touch offset passed to the ViewModel is relative to the Image composable
// top-left (accounting for scroll state), so no additional adjustment is needed
// as long as the caller subtracts the composable's positionInRoot.

originalX = touchX * scale
originalY = touchY * scale
```

### Passing Rendered Bounds to the ViewModel

`ReaderScreen` tracks rendered bounds via `onGloballyPositioned` on the `Image` composable. It stores the resulting `LayoutCoordinates` (or extracted size/offset) in a `remember`-d `var`. When the long-press fires, it converts the global touch position to image-local coordinates and passes them to `LongPressAyatViewModel.onLongPress`.

```kotlin
var imageLayoutCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

Image(
    ...
    modifier = Modifier
        .fillMaxSize()
        .onGloballyPositioned { coords -> imageLayoutCoords = coords }
)
```

On long-press callback:
```kotlin
onLongPress = { touchPositionInRoot ->
    val coords = imageLayoutCoords ?: return@detectTapGestures
    val imageTopLeft = coords.positionInRoot()
    val touchRelativeToImage = touchPositionInRoot - imageTopLeft
    longPressVm.onLongPress(
        page = currentPage,
        touchOffset = touchRelativeToImage,
        renderedImageSize = coords.size,
        renderedImageOffset = IntOffset(imageTopLeft.x.roundToInt(), imageTopLeft.y.roundToInt())
    )
}
```


---

## Gesture Integration in `ReaderScreen`

### Approach

Add a **second `pointerInput` block** using `detectTapGestures(onLongPress = ...)` on the same outer `Box` that already hosts the tap/swipe `pointerInput`. Compose chains multiple pointer input handlers; both receive all events independently.

Long-press fires after 500 ms (Compose default). At that point the existing `awaitEachGesture` block is still running and will eventually observe `changedToUp`. A flag prevents it from also triggering the tap action:

```kotlin
// Inside the Box modifier chain — SECOND pointerInput block
var longPressConsumed by remember { mutableStateOf(false) }

// Second block: long-press detection
.pointerInput(Unit) {
    detectTapGestures(
        onLongPress = { offsetInBox ->
            longPressConsumed = true
            val coords = imageLayoutCoords ?: return@detectTapGestures
            val imageTopLeft = coords.positionInRoot()
            val touchRelativeToImage = Offset(
                offsetInBox.x - imageTopLeft.x,
                offsetInBox.y - imageTopLeft.y
            )
            longPressVm.onLongPress(
                page = currentPage,
                touchOffset = touchRelativeToImage,
                renderedImageSize = coords.size,
                renderedImageOffset = IntOffset(
                    imageTopLeft.x.roundToInt(),
                    imageTopLeft.y.roundToInt()
                )
            )
        }
    )
}

// Existing block: tap/swipe — add guard at the tap branch
awaitEachGesture {
    awaitFirstDown(requireUnconsumed = false)
    longPressConsumed = false       // reset for this gesture
    var totalX = 0f; var totalY = 0f
    while (true) {
        val event = awaitPointerEvent(pass = PointerEventPass.Final)
        val change = event.changes.firstOrNull() ?: break
        totalX += ...; totalY += ...
        if (change.changedToUp()) {
            if (!longPressConsumed) {    // ← guard: skip tap if long-press already fired
                when {
                    absX < tapMaxPx && absY < tapMaxPx -> topBarVisible = !topBarVisible
                    absX >= swipeMinPx && absX > absY  -> readerViewModel.onSwipe(...)
                }
            }
            longPressConsumed = false
            break
        }
    }
}
```

### Page-Change Dismissal

`ReaderScreen` (or `QurankulApp`) calls `longPressVm.onDismiss()` inside the `LaunchedEffect(page)` block that fires when the page changes.

### New Parameters on `ReaderScreen`

```kotlin
@Composable
fun ReaderScreen(
    ...
    longPressAyatViewModel: LongPressAyatViewModel,       // NEW
    onAyatTranslationRequest: (surat: Int, ayat: Int) -> Unit,  // NEW
    ...
)
```

The translation callback is provided by `QurankulApp` and calls `translationVm.loadSingleAyat(surat, ayat)` followed by `showSingleAyatSheet = true`.


---

## `AyatContextMenu` Composable

**File:** `app/src/main/java/com/quranku/app/ui/screens/AyatContextMenu.kt`

```kotlin
@Composable
fun AyatContextMenu(
    state: AyatContextMenuState.Visible,
    starFilledBitmap: ImageBitmap?,
    starHollowBitmap: ImageBitmap?,
    onTranslation: () -> Unit,
    onFavorite: () -> Unit,
    onDismiss: () -> Unit,
)
```

### Layout

- Rendered as a `Popup` with `focusable = true` and `onDismissRequest = onDismiss`.
- Positioned near `state.screenPosition` but clamped to stay within screen bounds (Requirement 5.7).
- Content is a `Card` (elevation 8.dp) containing:
  1. `Text` label: `"${state.suratDisplayName} ${state.ayatRef.surat}:${state.ayatRef.ayat}"`
  2. `Row` of two `IconButton`s:
     - Translation: `Icon(Icons.Outlined.Language, "View translation")`
     - Favorite: `Image(if (state.isFavorited) starFilledBitmap else starHollowBitmap, ...)`
- Back-press is handled by a `BackHandler` inside the composable that calls `onDismiss`.

### Position Clamping

```kotlin
// After measuring the popup's own size, clamp its top-left so it fits on screen
val screenWidth  = LocalConfiguration.current.screenWidthDp.dp
val screenHeight = LocalConfiguration.current.screenHeightDp.dp

val clampedX = state.screenPosition.x.dp.coerceIn(0.dp, screenWidth  - popupWidth)
val clampedY = state.screenPosition.y.dp.coerceIn(0.dp, screenHeight - popupHeight)
```

In practice `Popup` with `alignment = Alignment.TopStart` and `offset = IntOffset(x, y)` is used; the offset is clamped before being passed in.

### Visibility Guard

`AyatContextMenu` is rendered conditionally in `ReaderScreen`:

```kotlin
val menuState by longPressAyatViewModel.menuState.collectAsStateWithLifecycle()

// In the Box content, layered above the page image:
if (menuState is AyatContextMenuState.Visible) {
    AyatContextMenu(
        state = menuState as AyatContextMenuState.Visible,
        starFilledBitmap = starFilledBitmap,
        starHollowBitmap = starHollowBitmap,
        onTranslation = {
            longPressAyatViewModel.onTranslationAction { surat, ayat ->
                onAyatTranslationRequest(surat, ayat)
            }
        },
        onFavorite = {
            longPressAyatViewModel.onFavoriteAction { result ->
                // snackbar shown by ReaderScreen via scope.launch
            }
        },
        onDismiss = { longPressAyatViewModel.onDismiss() }
    )
}
```


---

## Translation Integration

### Existing Flow

`TranslationViewModel.loadSingleAyat(surat, ayat)` already loads the single-ayat state and `QurankulApp` shows `SingleAyatTranslationSheet` when `showSingleAyatSheet == true`.

### Hook-In Point

`QurankulApp` passes a lambda to `ReaderScreen`:

```kotlin
onAyatTranslationRequest = { surat, ayat ->
    translationVm.loadSingleAyat(surat, ayat)
    showSingleAyatSheet = true
}
```

`LongPressAyatViewModel.onTranslationAction(callback)` dismisses the menu and calls the callback:

```kotlin
fun onTranslationAction(onLoadTranslation: (Int, Int) -> Unit) {
    val visible = _menuState.value as? AyatContextMenuState.Visible ?: return
    _menuState.value = AyatContextMenuState.Hidden
    onLoadTranslation(visible.ayatRef.surat, visible.ayatRef.ayat)
}
```

This reuses the existing `SingleAyatTranslationSheet` exactly as-is. Requirement 6.3 is satisfied with zero changes to `TranslationViewModel` or `SingleAyatTranslationSheet`.

---

## Favorite Action Flow

### Toggle Logic in `LongPressAyatViewModel`

```kotlin
fun onFavoriteAction(onResult: (FavoriteActionResult) -> Unit) {
    val visible = _menuState.value as? AyatContextMenuState.Visible ?: return
    _menuState.value = AyatContextMenuState.Hidden
    val ref = visible.ayatRef
    viewModelScope.launch {
        val result = if (visible.isFavorited) {
            // Find and delete existing entry
            val entry = favoritesRepository.findBySuratAyat(ref.surat, ref.ayat)
            if (entry != null) {
                favoritesRepository.delete(entry.id)
                FavoriteActionResult.Removed
            } else FavoriteActionResult.Error
        } else {
            when (favoritesRepository.add(ref.surat, ref.ayat, name = null)) {
                is FavoriteAddResult.Added       -> FavoriteActionResult.Added
                else                             -> FavoriteActionResult.Error
            }
        }
        onResult(result)
    }
}
```

`FavoritesRepository` needs a `findBySuratAyat(surat, ayat): FavoriteEntry?` helper, backed by the new `FavoritesDao.findBySuratAyat` query.

### Snackbar Feedback (in `ReaderScreen` / `QurankulApp`)

```kotlin
onFavorite = {
    longPressVm.onFavoriteAction { result ->
        scope.launch {
            when (result) {
                FavoriteActionResult.Added   ->
                    snackbarHostState.showSnackbar("Ayat added to favorites.")
                FavoriteActionResult.Removed ->
                    snackbarHostState.showSnackbar("Ayat removed from favorites.")
                FavoriteActionResult.Error   ->
                    snackbarHostState.showSnackbar("Could not save favorite. Please try again.")
            }
        }
    }
}
```


---

## ViewModel Factory Update

**File:** `app/src/main/java/com/quranku/app/viewmodel/ViewModelFactory.kt`

Add one new `when` branch:

```kotlin
modelClass.isAssignableFrom(LongPressAyatViewModel::class.java) ->
    LongPressAyatViewModel(
        bboxRepository     = app.bboxRepository,
        favoritesRepository = app.favoritesRepository
    ) as T
```

## `QurankulApplication` Update

Add the `bboxRepository` singleton:

```kotlin
val bboxRepository: BboxRepository by lazy {
    BboxRepositoryImpl(context = this)
}
```

No startup pre-loading is needed; the bbox cache is populated lazily on first long-press.

## `QurankulApp` Wiring

```kotlin
val longPressVm: LongPressAyatViewModel = viewModel(factory = factory)  // NEW

// Dismiss menu on page change
LaunchedEffect(readerState.currentPage) {
    longPressVm.onDismiss()
}

// Pass to ReaderScreen
ReaderScreen(
    ...
    longPressAyatViewModel     = longPressVm,
    onAyatTranslationRequest   = { surat, ayat ->
        translationVm.loadSingleAyat(surat, ayat)
        showSingleAyatSheet = true
    },
)
```

---

## `FavoritesViewModel` Changes

| Before | After |
|--------|-------|
| `fun isPageFavorited(page: Int): Boolean` | `fun isAyatFavorited(surat: Int, ayat: Int): Boolean` |
| `fun addFavorite(page: Int, name: String?)` | `fun addFavorite(surat: Int, ayat: Int, name: String?)` |
| `fun navigateToFavorite(entry)` uses `entry.page` | Resolves page via `quranIndexRepository.pageForAyat(surat, ayat)` |
| Success message: `"Page X added to favorites"` | `"Surat X, Ayat Y added to favorites"` |

`navigateToFavorite` now needs `quranIndexRepository` to resolve the page for navigation. Two options:
1. Pass `quranIndexRepository` to `FavoritesViewModel` constructor (add to `ViewModelFactory`).
2. Keep page resolution in `QurankulApp` inline (simpler — `app.quranIndexRepository.pageForAyat(surat, ayat)`).

**Recommended:** Option 2 — the `FavoritesScreen.onNavigate` callback already resolves at the app level; `navigateToFavorite` emits a `(surat, ayat)` pair instead of a page, and `QurankulApp` does the lookup.

Update `navigateToPage: StateFlow<Int?>` → emit `navigateToAyat: StateFlow<AyatRef?>` from `FavoritesViewModel`, then resolve in `QurankulApp`:

```kotlin
LaunchedEffect(favoritesNavAyat) {
    val ref = favoritesNavAyat ?: return@LaunchedEffect
    val page = app.quranIndexRepository.pageForAyat(ref.surat, ref.ayat).getOrNull()
    if (page != null) readerVm.requestPage(page)
    currentScreen = Screen.READER
    favoritesVm.onNavigationHandled()
}
```

## `FavoritesScreen` Changes

`FavoriteListRow` supporting text:
```kotlin
// Before
Text("Page ${entry.page}")

// After
Text("Surat ${entry.surat}, Ayat ${entry.ayat}")
```

The star icon content description:
```kotlin
// Before
"Favorite at page ${entry.page}"
// After
"Favorite: Surat ${entry.surat}, Ayat ${entry.ayat}"
```

The add/confirmation dialog in `QurankulApp` that currently says "Add page N to your favorites?" is removed. The top-bar star button now navigates to `FavoritesScreen` unconditionally (or shows a page-level add dialog refactored to use `surat`/`ayat` from the first ayat on the current page).


---

## Data Flow Diagrams

### Long-Press → Context Menu

```mermaid
sequenceDiagram
    participant User
    participant ReaderScreen
    participant LongPressAyatVM
    participant BboxRepo
    participant FavoritesRepo

    User->>ReaderScreen: press and hold (500 ms)
    ReaderScreen->>ReaderScreen: detectTapGestures.onLongPress fires
    ReaderScreen->>ReaderScreen: compute touchRelativeToImage using imageLayoutCoords
    ReaderScreen->>LongPressAyatVM: onLongPress(page, touchOffset, renderedSize, renderedOffset)
    LongPressAyatVM->>LongPressAyatVM: mapToOriginalImageSpace() → (origX, origY)
    LongPressAyatVM->>BboxRepo: bboxesForPage(page)
    BboxRepo-->>LongPressAyatVM: List<AyatBbox>
    LongPressAyatVM->>LongPressAyatVM: firstOrNull { bbox contains (origX,origY) }
    alt hit found
        LongPressAyatVM->>FavoritesRepo: isFavorited(surat, ayat)
        FavoritesRepo-->>LongPressAyatVM: Boolean
        LongPressAyatVM->>LongPressAyatVM: emit AyatContextMenuState.Visible
        LongPressAyatVM-->>ReaderScreen: menuState updated
        ReaderScreen->>User: show AyatContextMenu popup
    else no hit
        LongPressAyatVM->>LongPressAyatVM: emit AyatContextMenuState.Hidden
    end
```

### Context Menu → Translation Action

```mermaid
sequenceDiagram
    participant User
    participant AyatContextMenu
    participant LongPressAyatVM
    participant QurankulApp
    participant TranslationVM

    User->>AyatContextMenu: tap Language icon
    AyatContextMenu->>LongPressAyatVM: onTranslationAction(callback)
    LongPressAyatVM->>LongPressAyatVM: emit Hidden
    LongPressAyatVM->>QurankulApp: callback(surat, ayat)
    QurankulApp->>TranslationVM: loadSingleAyat(surat, ayat)
    QurankulApp->>QurankulApp: showSingleAyatSheet = true
    QurankulApp-->>User: SingleAyatTranslationSheet appears
```

### Context Menu → Favorite Action

```mermaid
sequenceDiagram
    participant User
    participant AyatContextMenu
    participant LongPressAyatVM
    participant FavoritesRepo
    participant ReaderScreen

    User->>AyatContextMenu: tap Star icon
    AyatContextMenu->>LongPressAyatVM: onFavoriteAction(callback)
    LongPressAyatVM->>LongPressAyatVM: emit Hidden
    alt not favorited
        LongPressAyatVM->>FavoritesRepo: add(surat, ayat, null)
        FavoritesRepo-->>LongPressAyatVM: Added
        LongPressAyatVM-->>ReaderScreen: FavoriteActionResult.Added
        ReaderScreen-->>User: snackbar "Ayat added to favorites."
    else already favorited
        LongPressAyatVM->>FavoritesRepo: findBySuratAyat(surat, ayat) → entry
        LongPressAyatVM->>FavoritesRepo: delete(entry.id)
        FavoritesRepo-->>LongPressAyatVM: Deleted
        LongPressAyatVM-->>ReaderScreen: FavoriteActionResult.Removed
        ReaderScreen-->>User: snackbar "Ayat removed from favorites."
    end
```


---

## Architecture Overview

```mermaid
graph TD
    subgraph UI
        RS[ReaderScreen]
        ACM[AyatContextMenu]
        FS[FavoritesScreen]
    end

    subgraph ViewModels
        LPVM[LongPressAyatViewModel]
        FVM[FavoritesViewModel]
        TVM[TranslationViewModel]
    end

    subgraph Repositories
        BBOX[BboxRepository]
        FAV[FavoritesRepository]
        TRANS[TranslationRepository]
    end

    subgraph Data
        BBOXIMPL[BboxRepositoryImpl\nbbox.json / assets]
        FAVIMPL[FavoritesRepositoryImpl\nRoom: favorites table]
    end

    RS --> LPVM
    RS --> ACM
    ACM -->|onTranslation| LPVM
    ACM -->|onFavorite| LPVM
    LPVM --> BBOX
    LPVM --> FAV
    BBOX --> BBOXIMPL
    FAV --> FAVIMPL
    TVM --> TRANS
    FVM --> FAV
    FS --> FVM
```

---

## Room Migration Strategy

| Version | Change |
|---------|--------|
| 1 | Initial schema |
| 2 | Added bookmark tables |
| 3 | Replaced static/dynamic bookmarks with user_bookmarks; added created_at to tilawah |
| 4 | (current) Minor schema fix |
| **5** | **Replace `page` column with `surat`+`ayat` in `favorites` table** |

`AppDatabase` already uses `fallbackToDestructiveMigration()` — no incremental migration SQL is needed. All existing favorite rows are dropped; this is the accepted approach for this project.

---

## Error Handling

| Scenario | Behavior |
|----------|----------|
| `bbox.json` absent or malformed | `BboxRepositoryImpl` returns empty map; long-press silently produces no menu |
| Long-press outside all bboxes | `LongPressAyatViewModel` emits `Hidden`; no menu shown |
| Page has no bbox entries | Same as above |
| `FavoritesRepository.add` returns `DatabaseError` | `onFavoriteAction` fires `FavoriteActionResult.Error`; snackbar shown |
| `FavoritesRepository.delete` returns `DatabaseError` | Same snackbar path |
| `isFavorited` throws | Wrapped in try/catch; defaults to `false` (menu still shown as non-favorited) |
| Translation unavailable for ayat | Existing `SingleAyatUiState.Unavailable` path shown (no new code needed) |

---

## Correctness Properties

*A property is a characteristic or behavior that should hold true across all valid executions of a system — essentially, a formal statement about what the system should do.*

### Property 1: Hit-test is within-bounds consistent

*For any* page and any touch position that maps to original-image coordinates `(x, y)` that fall inside `AyatBbox B`, calling `bboxesForPage(page).firstOrNull { it contains (x,y) }` must return a bbox whose `surat` and `ayat` match `B.surat` and `B.ayat`.

**Validates: Requirements 4.3, 4.4**

### Property 2: Hit-test outside all bboxes produces no menu

*For any* touch position that maps to original-image coordinates outside every bbox on the current page, `onLongPress` must result in `menuState == Hidden`.

**Validates: Requirements 4.5, 4.6**

### Property 3: Coordinate mapping round-trip

*For any* rendered image size, *for any* point `(origX, origY)` in original-image space, mapping to screen space and back to original-image space must produce coordinates within 1 pixel of the original point.

**Validates: Requirements 4.1, 4.2**

### Property 4: Favorite toggle is idempotent over two calls

*For any* ayat reference, calling `onFavoriteAction` twice (add then remove, or remove then add) must leave the favorites list in the same state as before both calls.

**Validates: Requirements 7.2, 7.3**

### Property 5: Favorites serialization round-trip

*For any* `FavoriteEntry` with valid `surat` and `ayat`, inserting it into the Room database and reading it back via `FavoritesRepository.list()` must produce an entry with the same `surat`, `ayat`, and `name` fields.

**Validates: Requirements 8.1, 8.4, 8.6**

### Property 6: Default name derivation

*For any* `surat` in 1..114 and any `ayat >= 1`, calling `add(surat, ayat, name = null)` must store a favorite whose `name` equals `"Surat {surat}, Ayat {ayat}"`.

**Validates: Requirements 9.1**

### Property 7: Name too-long rejection preserves previous name

*For any* existing favorite and any name string whose trimmed length exceeds 50 characters, calling `rename(id, name)` must return `FavoriteRenameResult.TooLong` and leave the stored name unchanged.

**Validates: Requirements 9.4**


---

## Testing Strategy

### Unit Testing

- `BboxRepositoryImpl`: parse sample JSON, verify `bboxesForPage` returns correct list; verify empty list for out-of-range page; verify graceful empty return on bad JSON.
- Coordinate mapping pure functions: given known rendered size / offset, verify `mapToOriginalImageSpace` returns expected coordinates for portrait (with letterbox) and landscape (no letterbox).
- `LongPressAyatViewModel.onLongPress`: mock `BboxRepository`; verify `Hidden` when touch is outside all bboxes; verify `Visible` with correct `AyatRef` when touch is inside a bbox.
- `FavoritesRepositoryImpl`: verify `add(surat, ayat, null)` stores default name; verify `add` with out-of-range values returns `InvalidAyat`; verify `isFavorited` returns correct boolean.

### Property-Based Tests

Use a JVM property-based test library (e.g. `kotest-property` or `junit-quickcheck`):

- **Property 3** (coordinate round-trip): generate random `(width, height)` pairs for rendered size and random `(origX, origY)` within `[0, ORIGINAL_IMAGE_WIDTH) × [0, ORIGINAL_IMAGE_HEIGHT)`. Verify round-trip within 1 px.
- **Property 5** (favorites round-trip): generate random `(surat in 1..114, ayat in 1..286, name of 1..50 chars)`. Insert, read back, compare fields.
- **Property 6** (default name): generate random valid `(surat, ayat)` pairs, verify stored name equals `"Surat $surat, Ayat $ayat"`.
- **Property 7** (TooLong rejection): generate random existing favorites, generate name strings of length 51–200. Verify `TooLong` returned and name unchanged.

### Integration Tests

- Long-press gesture: Compose UI test with `longClick()` action; verify `AyatContextMenu` appears.
- Dismiss on tap-outside: verify `AyatContextMenu` disappears when tapping outside the popup bounds.
- Page change dismissal: advance page, verify `menuState == Hidden`.
- Translation sheet appears after tapping Language icon in `AyatContextMenu`.

---

## Dependencies

No new third-party libraries are required. All tools used are already present:

| Concern | Library |
|---------|---------|
| JSON parsing for `bbox.json` | `org.json` (Android built-in) or existing Gson/kotlinx dependency |
| Room (favorites table) | Already present |
| Compose Popup | `androidx.compose.ui:ui` — already present |
| `detectTapGestures` | `androidx.compose.foundation` — already present |
| `onGloballyPositioned` | `androidx.compose.ui` — already present |
| `Icons.Outlined.Language` | `androidx.compose.material.icons:icons-extended` — already used in `ReaderScreen` |

