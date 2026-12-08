# Investigation: Swipe-to-Navigate Implementation

## Summary

Swipe navigation is implemented via a **manual low-level pointer-input loop** (`awaitEachGesture` / `awaitPointerEvent`) attached to the full-bleed `Box` in `ReaderScreen.kt`. There is no Pager component (no `HorizontalPager`, `ViewPager`, or `Pager`). Gesture events are classified at finger-lift, and qualifying horizontal swipes call `ReaderViewModel.onSwipe()`. Page state lives in `ReaderViewModel._uiState: MutableStateFlow<ReaderUiState>`.

**A direction-mapping bug exists in the UI layer:** the code maps a left-to-right finger movement to `SwipeDirection.NEXT`, which is the opposite of what the requirements, enum KDoc, and unit tests describe ("right-to-left → next page").

A secondary issue: `ReaderViewModelSwipeTest` and `ReaderViewModelThresholdTest` reference a constant `ReaderViewModel.SWIPE_THRESHOLD` (expected to be `0.20f`) that does not exist in the current source; only `SWIPE_THRESHOLD_DP = 40f` is present. Those tests cannot compile against the current source.

---

## Evidence

### 1. Composable that handles the gesture

**File:** `app/src/main/java/com/quranku/app/ui/screens/ReaderScreen.kt`

The gesture lives on the outermost `Box` inside `Scaffold { innerPadding -> … }`:

```kotlin
Box(
    modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .background(pageBackground)
        // Combined gesture detection: tap, swipe, and long-press
        .pointerInput(page) {
            val swipeMinPx = 40.dp.toPx()
            …
            awaitEachGesture {
                val downEvent = awaitFirstDown(requireUnconsumed = false)
                …
                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: break
                    totalX += change.position.x - lastX
                    totalY += change.position.y - lastY
                    …
                    if (change.changedToUp()) {
                        if (absX >= swipeMinPx && absX > absY) {
                            // Horizontal swipe — change page
                            val direction = if (totalX > 0f) SwipeDirection.NEXT
                                            else SwipeDirection.PREVIOUS
                            readerViewModel.onSwipe(direction, absX, density)
                        } else if (!longPressProcessed && absX < swipeMinPx && absY < swipeMinPx) {
                            // Tap detected (no long-press)
                            topBarVisible = !topBarVisible
                        }
                        break
                    }
                }
            }
        }
)
```

The `Box` fills the entire screen minus top-bar padding, so any touch on the page image is captured here. The same `pointerInput` block also handles taps (toggle top bar) and long-presses (ayat context menu), so all touch events are funnelled through a single gesture handler to avoid consumption conflicts.

---

### 2. Gesture API

The API used is **`androidx.compose.foundation.gestures.awaitEachGesture`** combined with **`awaitFirstDown`** and **`awaitPointerEvent`** — the raw Compose pointer-input DSL.

No higher-level pager is involved:
- No `HorizontalPager` / `VerticalPager` (Compose Foundation Pager)
- No `ViewPager` or `ViewPager2` (View system)
- No `detectHorizontalDragGestures`
- No `Modifier.swipeable`

The import list confirms this:
```kotlin
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
```

Gesture classification happens entirely on **finger lift** (`change.changedToUp()`). It is a point-to-point displacement check: `absX >= swipeMinPx && absX > absY`. There is no velocity tracking; only net displacement is used.

---

### 3. How swiping maps to page changes — RTL awareness

#### What the requirements say

`SwipeDirection` enum KDoc and `ReaderViewModelSwipeTest`:
```
Requirement 2.1: Right-to-left swipe → next page (currentPage + 1)
Requirement 2.2: Left-to-right swipe → previous page (currentPage - 1)
```

The `SwipeDirection` enum comments:
```kotlin
enum class SwipeDirection {
    /** Right-to-left swipe → navigate to the NEXT page (higher page number). */
    NEXT,
    /** Left-to-right swipe → navigate to the PREVIOUS page (lower page number). */
    PREVIOUS
}
```

This is the standard RTL behavior for a Quran reader: swiping the finger to the left (right-to-left) flips to the next page (page+1), mirroring the physical motion of turning a page forward in an Arabic book.

#### What the UI code does

```kotlin
val direction = if (totalX > 0f) SwipeDirection.NEXT
                else SwipeDirection.PREVIOUS
```

`totalX` accumulates `change.position.x - lastX`. When the finger moves **to the right** (left-to-right), `totalX > 0`, so the code routes to `SwipeDirection.NEXT`.

| Finger movement | `totalX` sign | Code routes to | Requirement says |
|-----------------|--------------|----------------|-----------------|
| Left-to-right (→) | positive | `NEXT` (page+1) | `PREVIOUS` (page−1) |
| Right-to-left (←) | negative | `PREVIOUS` (page−1) | `NEXT` (page+1) |

**The UI code direction mapping is inverted** relative to the requirement and the enum's own KDoc. A right swipe (finger moving right) increases the page number instead of decreasing it. For a Quran reader, this means swiping right shows a *higher-numbered* page — the wrong direction.

There is no locale/LayoutDirection check; `LocalLayoutDirection` is not read anywhere in the gesture handler.

---

### 4. Page state: where it lives and how it updates

**File:** `app/src/main/java/com/quranku/app/viewmodel/ReaderViewModel.kt`

Page state is in `ReaderUiState.currentPage`, held in a `MutableStateFlow`:

```kotlin
data class ReaderUiState(
    val currentPage: Int = 1,
    val edition: String = "madinah_v2",
    val darkMode: Boolean = false,
    val boundaryHit: BoundaryHint? = null,
    val loadError: PageLoadError? = null
)

private val _uiState = MutableStateFlow(ReaderUiState())
val uiState: StateFlow<ReaderUiState> = _uiState.asStateFlow()
```

On a qualifying swipe, `onSwipe()` calls the pure `computeNavigation()` helper and atomically updates state:

```kotlin
fun onSwipe(direction: SwipeDirection, swipeDistancePx: Float, density: Float = 1f) {
    val swipeDp = if (density > 0f) swipeDistancePx / density else swipeDistancePx
    if (swipeDp < SWIPE_THRESHOLD_DP) return  // sub-threshold: ignored

    val currentPage = _uiState.value.currentPage
    val (nextPage, boundaryHint) = computeNavigation(currentPage, direction)

    _uiState.update { state ->
        state.copy(currentPage = nextPage, boundaryHit = boundaryHint, loadError = null)
    }
    viewModelScope.launch { settingsRepository.setLastPage(nextPage) }
}
```

`computeNavigation` is a `companion object` pure function:

```kotlin
fun computeNavigation(currentPage: Int, direction: SwipeDirection): Pair<Int, BoundaryHint?> {
    return when (direction) {
        SwipeDirection.NEXT -> {
            if (currentPage >= MAX_PAGE) Pair(MAX_PAGE, BoundaryHint.LAST_PAGE)
            else Pair(minOf(currentPage + 1, MAX_PAGE), null)
        }
        SwipeDirection.PREVIOUS -> {
            if (currentPage <= MIN_PAGE) Pair(MIN_PAGE, BoundaryHint.FIRST_PAGE)
            else Pair(maxOf(currentPage - 1, MIN_PAGE), null)
        }
    }
}
```

Boundaries (page 1, page 604) produce a `BoundaryHint` which `ReaderScreen` observes and shows as a `Snackbar`.

Page state is also updated via `requestPage(page)` (direct navigation) and `nextPage()` / `previousPage()` convenience wrappers. All paths write through `_uiState.update { }` and persist to `settingsRepository.setLastPage()`.

The UI collects the state with:
```kotlin
val uiState by readerViewModel.uiState.collectAsState()
```

---

### 5. Swipe threshold

The threshold is defined in the ViewModel companion:

```kotlin
const val SWIPE_THRESHOLD_DP = 40f  // minimum horizontal travel in dp
```

The UI also sets a local guard:
```kotlin
val swipeMinPx = 40.dp.toPx()  // in ReaderScreen, before even calling onSwipe
```

Both are 40 dp. The `ReaderScreen` guard (`absX >= swipeMinPx`) is checked first; if met, `absX` (pixels) is passed to `onSwipe` where it is divided by `density` (the `LocalDensity.current.density` value captured earlier in the composable) and compared against `SWIPE_THRESHOLD_DP`. Because both thresholds convert to the same 40 dp, the ViewModel threshold is effectively a no-op guard: any swipe that passes the UI's local check will also pass `onSwipe`.

---

## Bugs and Recommendations

### Bug 1 (Critical): Swipe direction is inverted in `ReaderScreen.kt`

**Location:** `ReaderScreen.kt`, gesture handler inside `Box.pointerInput(page)`:
```kotlin
val direction = if (totalX > 0f) SwipeDirection.NEXT   // ← wrong
                else SwipeDirection.PREVIOUS
```

Should be:
```kotlin
val direction = if (totalX < 0f) SwipeDirection.NEXT   // right-to-left → NEXT
                else SwipeDirection.PREVIOUS            // left-to-right → PREVIOUS
```

This single character change makes the gesture match Requirements 2.1 / 2.2 and the enum's own KDoc. No ViewModel or test logic changes are needed; `computeNavigation` and all unit tests are already correct.

### Bug 2 (Moderate): Stale `SWIPE_THRESHOLD` constant referenced in tests

`ReaderViewModelSwipeTest` (line ~192) and `ReaderViewModelThresholdTest` reference `ReaderViewModel.SWIPE_THRESHOLD` (expected value `0.20f`). This constant does not exist in the current source; only `SWIPE_THRESHOLD_DP = 40f` is defined. These tests cannot compile against the current source.

**Recommendation:** Either add the constant back as an alias:
```kotlin
const val SWIPE_THRESHOLD = SWIPE_THRESHOLD_DP  // alias for tests
```
or update the tests to use `SWIPE_THRESHOLD_DP` and adjust the passed values to real dp amounts (e.g., `40f`).

### Observation: No `HorizontalPager` — deliberate or oversight?

The raw `awaitEachGesture` approach gives full control (the same handler also dispatches taps and long-presses), but it forgoes built-in pager affordances like animated page-transition, predictive back, and accessibility scroll semantics. If animated swipe-between-pages is ever desired, adopting `HorizontalPager` (Compose Foundation `accompanist-pager` or the stable `foundation-pager` API) would be a natural upgrade path. For now, the absence of a Pager is intentional — the page image loads from disk asynchronously and there is only ever one bitmap in memory at a time.

---

## File / Symbol Reference

| File | Key symbol |
|------|-----------|
| `app/src/main/java/com/quranku/app/ui/screens/ReaderScreen.kt` | `ReaderScreen` composable — `Box.pointerInput(page)` gesture handler |
| `app/src/main/java/com/quranku/app/viewmodel/ReaderViewModel.kt` | `ReaderViewModel.onSwipe()`, `computeNavigation()`, `SWIPE_THRESHOLD_DP`, `SwipeDirection` enum, `ReaderUiState` |
| `app/src/test/java/com/quranku/app/viewmodel/ReaderViewModelSwipeTest.kt` | Unit tests for `computeNavigation` (pure logic) |
| `app/src/test/java/com/quranku/app/viewmodel/ReaderViewModelThresholdTest.kt` | Unit tests for threshold filtering in `onSwipe` |
