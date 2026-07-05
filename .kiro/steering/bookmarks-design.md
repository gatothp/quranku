# Bookmark Feature Implementation Guide

## Overview

The Quran app implements a bookmark system that allows users to mark and track their reading progress. The system uses a single mandatory "Tilawah" bookmark for tracking daily recitation, plus up to 4 user-defined bookmarks for saving important reading positions.

**Key Principles:**
- One required "Tilawah" bookmark for reading statistics tracking
- Up to 4 additional user-defined bookmarks for important pages
- Type-safe implementation using discriminated unions
- Reactive updates via Kotlin Flows
- Atomic operations to maintain data integrity

---

## System Architecture

### Three-Tier Bookmark Model

#### 1. **Tilawah Bookmark** (Required, Singular)
- **Purpose:** Mandatory bookmark to track daily recitation and reading progress
- **Lifecycle:** Always exists; can be moved to any page or renamed
- **Page Movement:** Mutable; can advance forward or move backward
- **Reading Statistics:** Forward-only advances record reading events (backward moves do not)
- **Deletion:** Cannot be permanently deleted; manages reading statistics
- **Name:** Customizable but defaults to "Tilawah"

#### 2. **User-Defined Bookmarks** (Optional, Up to 4)
- **Purpose:** User-created bookmarks for marking important pages
- **Lifecycle:** Create → Rename → Delete as needed
- **Page Binding:** Page can be changed after creation (movable bookmarks)
- **Limit:** Maximum 4 concurrent user bookmarks
- **Use Cases:** Mark favorite Surahs, important ayahs, study notes

#### 3. **Reading Position Tracking** (Optional, Singular)
- **Purpose:** Tracks current reading position for resume functionality
- **Lifecycle:** Automatically set when reading; atomically replaces previous
- **Implementation:** Optional; uses the Tilawah bookmark or separate tracking

---

## Data Model

### Bookmark Entity Structure

```kotlin
data class BookmarkEntry(
    val id: Long,                   // Unique identifier
    val page: Int,                  // 1..604 (Quran page number)
    val name: String,               // 1..50 chars after applying naming rules
    val type: BookmarkType,         // TILAWAH or USER
    val createdAt: Long?            // Optional creation timestamp
)

enum class BookmarkType { 
    TILAWAH,  // Required single bookmark for statistics tracking
    USER      // User-defined bookmarks (up to 4)
}
```

### Database Entities

**Tilawah Bookmark Table:**
```
tilawah_bookmark:
  - id (PRIMARY KEY, auto-generated)
  - page (1..604, mutable)
  - name (1..50 chars, default: "Tilawah")
  - created_at (timestamp)
```

**User Bookmarks Table:**
```
user_bookmarks:
  - id (PRIMARY KEY, auto-generated)
  - page (1..604, mutable)
  - name (1..50 chars)
  - created_at (timestamp)
  - INDEX on created_at for ordering
```

---

## Repository Interface

### BookmarkRepository Operations

#### Query Operations

**List all bookmarks (reactive):**
```kotlin
fun list(): Flow<List<BookmarkEntry>>
```
- Returns reactive stream of all bookmarks in display order
- Order: Tilawah first, then user bookmarks by creation time (oldest first)
- Emits updated list whenever any bookmark changes

**Get Tilawah bookmark:**
```kotlin
suspend fun getTilawah(): BookmarkEntry?
```
- Returns the current Tilawah bookmark or null

**Check if page is bookmarked:**
```kotlin
suspend fun isPageBookmarked(page: Int): Boolean
```
- Returns true if page has any bookmark

---

#### Tilawah Bookmark Operations

**Set Tilawah bookmark position:**
```kotlin
suspend fun setTilawah(page: Int, name: String? = null): BookmarkEntry
```
- Moves Tilawah bookmark to specified page
- If page > previous page: records Reading Event via ReadingStatsRepository
- If page ≤ previous page: moves bookmark but does NOT record event
- Applies naming rules to name parameter
- Returns updated BookmarkEntry

**Rename Tilawah bookmark:**
```kotlin
suspend fun renameTilawah(name: String?): RenameResult
```
- Renames the Tilawah bookmark
- Applies naming rules
- Returns RenameResult.Renamed on success
- Returns RenameResult.TooLong if name > 50 chars

---

#### User Bookmark Operations

**Add user bookmark:**
```kotlin
suspend fun addUserBookmark(page: Int, name: String? = null): AddResult
```
- Creates new user bookmark at specified page
- Returns AddResult.Added if fewer than 4 bookmarks exist
- Returns AddResult.LimitReached if 4 bookmarks already exist
- Naming rules applied
- Returns the new bookmark on success

**Delete user bookmark:**
```kotlin
suspend fun deleteUserBookmark(id: Long): Unit
```
- Removes user bookmark by ID
- No-op if bookmark doesn't exist

**Update user bookmark page:**
```kotlin
suspend fun updateUserBookmarkPage(id: Long, page: Int): UpdateResult
```
- Moves user bookmark to new page
- Returns UpdateResult.Updated on success
- Returns UpdateResult.NotFound if bookmark doesn't exist

**Rename user bookmark:**
```kotlin
suspend fun renameUserBookmark(id: Long, name: String?): RenameResult
```
- Renames user bookmark by ID
- Applies naming rules
- Returns RenameResult.Renamed on success
- Returns RenameResult.TooLong if name > 50 chars
- Returns RenameResult.NotFound if bookmark doesn't exist

---

## Naming Rules

Applied uniformly across all bookmark types (Tilawah and User):

1. **Trim whitespace:** Remove leading/trailing spaces
2. **Empty/whitespace-only → default:** Use "Page [number]" format
3. **Valid length (1-50 chars):** Store verbatim
4. **Too long (>50 chars):** Reject with TooLong error; keep previous name

### Examples:
| Input | Result | Notes |
|-------|--------|-------|
| `null` or `""` | `"Page 42"` | Empty → default |
| `"   "` | `"Page 42"` | Whitespace-only → default |
| `"My Surah"` | `"My Surah"` | 8 chars → stored |
| `"x" * 50` | Stored | Exactly 50 → accepted |
| `"x" * 51` | Rejected | 51 chars → TooLong |

---

## Result Types

### AddResult
Returned by `addUserBookmark()`:
```kotlin
sealed interface AddResult {
    data class Added(val bookmark: BookmarkEntry) : AddResult
    data object LimitReached : AddResult
}
```

### UpdateResult
Returned by `updateUserBookmarkPage()`:
```kotlin
sealed interface UpdateResult {
    data class Updated(val bookmark: BookmarkEntry) : UpdateResult
    data object NotFound : UpdateResult
}
```

### RenameResult
Returned by rename operations:
```kotlin
sealed interface RenameResult {
    data class Renamed(val bookmark: BookmarkEntry) : RenameResult
    data object TooLong : RenameResult
    data object NotFound : RenameResult
}
```

---

## UI Layer Implementation

### Top Bar Actions

**Two action buttons in reading screen top bar:**

1. **Tilawah Progress Button** (auto-read icon)
   - Always available
   - Updates current recitation position
   - Triggers dialog: "Set Tilawah Progress" with page input
   - Moves Tilawah bookmark and records reading event if forward

2. **Bookmarks Checklist Button** (bookmark/ribbon icon)
   - Always available
   - Shows a checklist of all available bookmarks
   - Allows user to check/uncheck bookmarks for the currently viewed page
   - When checked: moves the bookmark to the current page
   - When unchecked: bookmark remains at its previous page
   - Tilawah bookmark is always listed and can be moved to any page
   - User bookmarks can be toggled on/off for the current page

### Bookmark Checklist Sheet

When the bookmark icon is tapped on the reader's top bar, a modal bottom sheet appears showing:

- **Title**: "Set bookmarks for page [N]"
- **List of bookmarks**: 
  - Tilawah bookmark (with AutoStories icon)
  - User bookmarks (with Star icon)
  - Each showing name and current page
- **Checkboxes**: 
  - Checked if bookmark is on the current page
  - Unchecked if bookmark is on a different page
- **Interaction**: 
  - Tap checkbox or row to toggle bookmark position
  - Moving a bookmark to current page: updates bookmark.page immediately
  - If Tilawah moves forward: automatically records reading event
  - If moving backward: no event recorded
- **Done button**: Dismisses the sheet
- **Icon indicators**: Visual distinction between Tilawah (AutoStories) and User bookmarks (Star)

### Bookmarks Management Screen

**Display:**
- Tilawah bookmark shown at top with special styling
- User bookmarks listed below by creation time
- Each entry shows: icon, name, "Page X" subtitle
- Overflow menu on each entry: Rename, Delete, Navigate

**Empty state:**
- Message: "No bookmarks yet. Start by adding a bookmark."
- Shows when only Tilawah exists (or when cleared)

**Interactions:**
- Tap entry → Navigate to bookmark page
- Tap Rename → Edit name dialog
- Tap Delete → Confirmation, then delete (Tilawah only shows warning)
- Star counter → Shows "X of 4 bookmarks"

---

## Display Order

Bookmarks always rendered in this order:

1. **Tilawah Bookmark** (if exists) - always first
2. **User Bookmarks** - by creation time (oldest first)

This ensures reading progress is always visible at the top.

---

## Reading Statistics Integration

### Forward Advance Behavior

When Tilawah bookmark is moved to a page > current page:
1. Calculate delta: `pagesRead = newPage - oldPage`
2. Call `ReadingStatsRepository.recordReadingEvent(pagesRead, date = LocalDate.now())`
3. Event is dated to current device-local day
4. Statistics can track daily/weekly/monthly reading progress

### Backward/Lateral Movement

When Tilawah bookmark is moved to page ≤ current page:
1. Bookmark moves to new page
2. NO reading event is recorded
3. Allows user to review or pause reading without penalty

---

## Key Design Patterns

### 1. Type Discriminator Pattern
The `BookmarkType` enum distinguishes Tilawah from user bookmarks, allowing:
- Different visual rendering (icons, colors, styling)
- Type-specific business logic (Tilawah triggers events)
- Constraint enforcement at repository layer

### 2. Sealed Result Types
Operations return sealed interfaces for exhaustive error handling:
- `AddResult.Added` | `AddResult.LimitReached`
- `UpdateResult.Updated` | `UpdateResult.NotFound`
- `RenameResult.Renamed` | `RenameResult.TooLong` | `RenameResult.NotFound`
- Kotlin enforces exhaustive when statements

### 3. Reactive Flows
`Flow<List<BookmarkEntry>>` from repository provides:
- Automatic UI updates on any change
- Single subscription point in ViewModel
- Decoupling of database and UI layers
- Type safety and nullability handling

### 4. Atomic Page Updates
Moving user bookmarks atomically replaces the page binding:
- No intermediate inconsistent states
- Database transaction ensures consistency
- UI reflects change immediately via Flow

---

## Constraints & Invariants

| Constraint | Enforcement | Impact |
|-----------|-------------|--------|
| Tilawah always exists | Created on first run | Reading stats always trackable |
| User bookmarks: max 4 | Repository layer | UI disables "add" at limit |
| Page range: 1..604 | Repository validation | Prevents invalid pages |
| Name: 1-50 chars | Naming rules + validation | Prevents data bloat |
| Display order | Repository query ORDER BY | Consistent UI rendering |
| Forward-only events | Conditional in setTilawah | Statistics reflect intent |

---

## Implementation Checklist

### Domain Layer
- [ ] Define BookmarkEntry, BookmarkType enums
- [ ] Define result sealed interfaces (AddResult, UpdateResult, RenameResult)
- [ ] Create BookmarkRepository interface

### Data Layer
- [ ] Create Room entities (TilawahBookmarkEntity, UserBookmarkEntity)
- [ ] Create BookmarkDao with queries
- [ ] Implement BookmarkRepositoryImpl with naming rules
- [ ] Integrate with ReadingStatsRepository for event recording

### ViewModel Layer
- [ ] Create BookmarkViewModel with StateFlow<BookmarkUiState>
- [ ] Implement navigation one-shot events
- [ ] Handle error states (limitReached, nameTooLong, etc.)
- [ ] Subscribe to repository.list() Flow

### UI Layer
- [ ] Create BookmarkTopBarActions() with three buttons
- [ ] Create BookmarkAddUpdateSheet() for dialogs
- [ ] Create BookmarkListScreen() with empty state
- [ ] Create BookmarkListRow() with type-specific rendering
- [ ] Add navigation handling

### Testing
- [ ] Unit tests for naming rules (all 4 cases)
- [ ] Tests for limit enforcement (max 4 user bookmarks)
- [ ] Tests for reading event recording (forward/backward)
- [ ] Integration tests for Flow reactivity
- [ ] UI tests for button states and dialogs

---

## Integration Points

### With ReadingStatsRepository
- `setTilawah(newPage)` calls `recordReadingEvent(delta, date)` on forward advance
- Events fuel daily/weekly/monthly reading statistics

### With Reader/Page Navigation
- Bookmark selection triggers `readerViewModel.navigateTo(page)`
- Reader updates current page position
- Tilawah bookmark can follow current position or be independent

### With Preferences/Settings
- Bookmark display preferences (show/hide types)
- Auto-update Tilawah on reader page change (optional setting)
- Default bookmark names customization

---

## Future Enhancements

1. **Bookmark Notes:** Attach text notes/comments to bookmarks
2. **Bookmark Tagging:** Organize by Surah, topic, or custom tag
3. **Sharing:** Export/import bookmarks for backup
4. **Sync:** Cloud sync of bookmarks across devices
5. **Recitation Plans:** Pre-defined daily targets for Tilawah
6. **Analytics Dashboard:** Visualize reading patterns from Tilawah history
7. **Collections:** Group related bookmarks (e.g., "Surah favorites")

---

## File References

**Core Implementation Files:**
- `domain/model/Bookmark.kt` - Domain models and result types
- `domain/repository/BookmarkRepository.kt` - Repository interface
- `data/room/BookmarkEntities.kt` - Room entities and mappers
- `data/room/BookmarkDao.kt` - Database queries
- `data/BookmarkRepositoryImpl.kt` - Repository implementation
- `viewmodel/BookmarkViewModel.kt` - State management
- `ui/screens/BookmarksScreen.kt` - UI components
- `.kiro/steering/bookmarks-design.md` - This implementation guide
