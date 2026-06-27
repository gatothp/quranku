package com.quranku.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.BookmarkType
import com.quranku.app.viewmodel.BookmarkUiState
import com.quranku.app.viewmodel.BookmarkViewModel
import kotlinx.coroutines.launch

// ── Constants ─────────────────────────────────────────────────────────────────

private const val MAX_BOOKMARK_NAME_LENGTH = 50
private const val MAX_STATIC_BOOKMARKS = 5

// ── Bookmark action type ──────────────────────────────────────────────────────

/**
 * Identifies which action button triggered the Add/Rename bottom sheet.
 *
 * - [AddStatic]: the star/pin icon → calls [BookmarkViewModel.addStaticBookmark]
 * - [SetDynamic]: the ribbon icon → calls [BookmarkViewModel.setDynamicBookmark]
 * - [SetTilawah]: the reading-progress icon → calls [BookmarkViewModel.setTilawahBookmark]
 * - [Rename]: the overflow "Rename" action on an existing entry → calls
 *             [BookmarkViewModel.renameBookmark]
 */
sealed interface BookmarkSheetAction {
    data class AddStatic(val page: Int) : BookmarkSheetAction
    data class SetDynamic(val page: Int) : BookmarkSheetAction
    data class SetTilawah(val page: Int) : BookmarkSheetAction
    data class Rename(val entry: BookmarkEntry) : BookmarkSheetAction
}

// ── Top app bar actions (three entry-point icons) ─────────────────────────────

/**
 * Three bookmark entry-point action buttons for placement in a top app bar.
 *
 * Subtask: "Three action buttons in top app bar"
 * - [Icons.Outlined.Star]        → Add a Static_Bookmark; disabled/dimmed when 5 already exist
 *                                  (Requirement 3.2).
 * - [Icons.Outlined.Bookmark]    → Set the Dynamic_Bookmark; never disabled (Requirement 3.4).
 * - [Icons.Outlined.AutoStories] → Set/advance the Tilawah_Bookmark; never disabled (Req 3.6).
 *
 * @param currentPage    The page the reader is currently viewing.
 * @param limitReached   true when 5 Static_Bookmarks already exist; disables the star button.
 * @param onAddStatic    Called when the star icon is tapped.
 * @param onSetDynamic   Called when the ribbon icon is tapped.
 * @param onSetTilawah   Called when the reading-progress icon is tapped.
 *
 * Requirements: 3.1, 3.2, 3.4, 3.5, 3.6, 3.7
 */
@Composable
fun BookmarkTopBarActions(
    currentPage: Int,
    limitReached: Boolean,
    onAddStatic: (page: Int) -> Unit,
    onSetDynamic: (page: Int) -> Unit,
    onSetTilawah: (page: Int) -> Unit,
) {
    // Static bookmark — disabled/dimmed when 5 already exist (Requirement 3.2)
    IconButton(
        onClick = { onAddStatic(currentPage) },
        enabled = !limitReached
    ) {
        Icon(
            imageVector = Icons.Outlined.Star,
            contentDescription = "Add static bookmark for page $currentPage",
            tint = if (limitReached)
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            else
                MaterialTheme.colorScheme.onSurface
        )
    }

    // Dynamic bookmark — never disabled (Requirement 3.4, 3.5)
    IconButton(onClick = { onSetDynamic(currentPage) }) {
        Icon(
            imageVector = Icons.Outlined.Bookmark,
            contentDescription = "Set reading position bookmark for page $currentPage"
        )
    }

    // Tilawah bookmark — never disabled (Requirement 3.6, 3.7)
    IconButton(onClick = { onSetTilawah(currentPage) }) {
        Icon(
            imageVector = Icons.Outlined.AutoStories,
            contentDescription = "Set tilawah progress bookmark for page $currentPage"
        )
    }
}

// ── Add / Rename ModalBottomSheet ─────────────────────────────────────────────

/**
 * Shared Add/Rename [ModalBottomSheet] for all three bookmark action types.
 *
 * Subtask: "Shared Add/Rename ModalBottomSheet"
 * - Single text field pre-filled with a default name containing the page number.
 * - 0–50 character counter shown below the field.
 * - Save/Cancel buttons.
 * - Inline error "Name must be 50 characters or fewer" when the entry exceeds 50 chars;
 *   Save is disabled in that state.
 * - Empty/whitespace input applies the default name on Save (Requirement 3.11).
 *
 * @param action      Which action triggered this sheet.
 * @param onSave      Called with the entered name (may be empty → repository applies default).
 * @param onDismiss   Called when the sheet is cancelled.
 *
 * Requirements: 3.10, 3.11, 3.12, 3.16
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarkAddRenameSheet(
    action: BookmarkSheetAction,
    onSave: (name: String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    // Compute a sensible default pre-fill based on the action type
    val defaultName = when (action) {
        is BookmarkSheetAction.AddStatic  -> "Page ${action.page}"
        is BookmarkSheetAction.SetDynamic -> "Page ${action.page}"
        is BookmarkSheetAction.SetTilawah -> "Page ${action.page}"
        is BookmarkSheetAction.Rename     -> action.entry.name
    }

    var nameText by rememberSaveable { mutableStateOf(defaultName) }

    val isNameTooLong = nameText.length > MAX_BOOKMARK_NAME_LENGTH
    val charCount = nameText.length

    val title = when (action) {
        is BookmarkSheetAction.AddStatic  -> "Add static bookmark"
        is BookmarkSheetAction.SetDynamic -> "Set reading position"
        is BookmarkSheetAction.SetTilawah -> "Set tilawah progress"
        is BookmarkSheetAction.Rename     -> "Rename bookmark"
    }

    fun dismiss() {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
    }

    fun save() {
        if (!isNameTooLong) {
            onSave(nameText)
            scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { onDismiss() },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = 4.dp)
            )

            // Name text field with character counter
            OutlinedTextField(
                value = nameText,
                onValueChange = { nameText = it },
                label = { Text("Name") },
                singleLine = true,
                isError = isNameTooLong,
                supportingText = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Inline error message when name exceeds 50 chars (Requirement 3.12)
                        if (isNameTooLong) {
                            Text(
                                text = "Name must be 50 characters or fewer",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        } else {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        // 0–50 character counter
                        Text(
                            text = "$charCount / $MAX_BOOKMARK_NAME_LENGTH",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isNameTooLong)
                                MaterialTheme.colorScheme.error
                            else
                                MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences
                ),
                modifier = Modifier.fillMaxWidth()
            )

            // Save / Cancel buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { dismiss() }) {
                    Text("Cancel")
                }
                Spacer(modifier = Modifier.width(8.dp))
                TextButton(
                    onClick = { save() },
                    enabled = !isNameTooLong
                ) {
                    Text("Save")
                }
            }
        }
    }
}

// ── Bookmarks list screen ─────────────────────────────────────────────────────

/**
 * Full-screen bookmarks list screen.
 *
 * Subtask: "Full-screen bookmarks list"
 *
 * Displays all stored bookmarks in display order:
 * 1. Tilawah_Bookmark (if present) — reading-progress icon, "Tilawah progress · Page {n}"
 * 2. Dynamic_Bookmark (if present) — ribbon icon, "Reading position · Page {n}"
 * 3. Static_Bookmarks (by creation time) — pin/star icon, "Page {n}"
 *
 * Each row has a trailing overflow menu with Rename/Delete.
 * Empty state shown when no bookmarks exist (Requirement 3.14).
 * Tapping a row navigates to the bookmark's page and closes the screen (Req 3.15).
 * Limit snackbar shown when [BookmarkUiState.limitReached] is true (Requirement 3.2).
 *
 * @param uiState         The current [BookmarkUiState] from [BookmarkViewModel].
 * @param onNavigate      Called with a page number when the reader selects a bookmark.
 * @param onAddStatic     Called when the Add Static action is triggered from this screen.
 * @param onRename        Called to rename a bookmark entry.
 * @param onDeleteStatic  Called to delete a Static_Bookmark by id.
 * @param onDeleteDynamic Called to delete the Dynamic_Bookmark.
 * @param onDeleteTilawah Called to delete the Tilawah_Bookmark.
 * @param onDismiss       Called when the screen should close (back button / after navigation).
 * @param onLimitShown    Called after the limit snackbar has been displayed (to clear the flag).
 *
 * Requirements: 3.13, 3.14, 3.15, 3.17, 3.18, 3.19
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksListScreen(
    uiState: BookmarkUiState,
    onNavigate: (BookmarkEntry) -> Unit,
    onAddStatic: () -> Unit,
    onRename: (BookmarkEntry) -> Unit,
    onDeleteStatic: (Long) -> Unit,
    onDeleteDynamic: () -> Unit,
    onDeleteTilawah: () -> Unit,
    onDismiss: () -> Unit,
    onLimitShown: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }

    // Show limit snackbar when limitReached flag is set (Requirement 3.2)
    LaunchedEffect(uiState.limitReached) {
        if (uiState.limitReached) {
            snackbarHostState.showSnackbar(BookmarkViewModel.MSG_LIMIT_REACHED)
            onLimitShown()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Bookmarks") },
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Filled.Bookmark,
                            contentDescription = "Close bookmarks"
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        if (uiState.isEmpty) {
            // Empty state (Requirement 3.14)
            BookmarksEmptyState(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 32.dp)
            )
        } else {
            LazyColumn(
                contentPadding = innerPadding,
                modifier = Modifier.fillMaxSize()
            ) {
                items(
                    items = uiState.bookmarks,
                    key = { "${it.type}_${it.id}" }
                ) { entry ->
                    BookmarkListRow(
                        entry = entry,
                        onClick = {
                            onNavigate(entry)
                            onDismiss()
                        },
                        onRename = { onRename(entry) },
                        onDelete = {
                            when (entry.type) {
                                BookmarkType.STATIC  -> onDeleteStatic(entry.id)
                                BookmarkType.DYNAMIC -> onDeleteDynamic()
                                BookmarkType.TILAWAH -> onDeleteTilawah()
                            }
                        }
                    )
                }
            }
        }
    }
}

// ── Individual bookmark row ───────────────────────────────────────────────────

/**
 * A single [ListItem] row for one [BookmarkEntry].
 *
 * Subtask: "Type-discriminated rows"
 * - TILAWAH:  [Icons.Filled.AutoStories], secondary text "Tilawah progress · Page {n}"
 * - DYNAMIC:  [Icons.Filled.Bookmark],    secondary text "Reading position · Page {n}"
 * - STATIC:   [Icons.Filled.Star],        secondary text "Page {n}"
 *
 * Trailing overflow menu provides Rename and Delete actions.
 *
 * Requirements: 3.13, 3.14, 3.15, 3.17, 3.18, 3.19
 */
@Composable
private fun BookmarkListRow(
    entry: BookmarkEntry,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var overflowExpanded by remember { mutableStateOf(false) }

    val (icon, secondaryText) = when (entry.type) {
        BookmarkType.TILAWAH -> Pair(
            Icons.Filled.AutoStories,
            "Tilawah progress · Page ${entry.page}"
        )
        BookmarkType.DYNAMIC -> Pair(
            Icons.Filled.Bookmark,
            "Reading position · Page ${entry.page}"
        )
        BookmarkType.STATIC -> Pair(
            Icons.Filled.Star,
            "Page ${entry.page}"
        )
    }

    val iconContentDescription = when (entry.type) {
        BookmarkType.TILAWAH -> "Tilawah progress bookmark"
        BookmarkType.DYNAMIC -> "Reading position bookmark"
        BookmarkType.STATIC  -> "Static bookmark"
    }

    ListItem(
        headlineContent = { Text(entry.name) },
        supportingContent = {
            Text(
                text = secondaryText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Icon(
                imageVector = icon,
                contentDescription = iconContentDescription,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        trailingContent = {
            Box {
                IconButton(onClick = { overflowExpanded = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = "More options for ${entry.name}"
                    )
                }
                DropdownMenu(
                    expanded = overflowExpanded,
                    onDismissRequest = { overflowExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        onClick = {
                            overflowExpanded = false
                            onRename()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete") },
                        onClick = {
                            overflowExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        },
        modifier = Modifier.clickable { onClick() }
    )
}

// ── Empty state ───────────────────────────────────────────────────────────────

/**
 * Centered empty-state message with bookmark glyph and descriptive text.
 *
 * Subtask: "Empty state"
 * Requirements: 3.14
 */
@Composable
private fun BookmarksEmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Outlined.Bookmark,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(64.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "No bookmarks yet. Use the pin icon to save a page permanently, " +
                    "the bookmark icon to mark your reading position, or the tilawah icon " +
                    "to track your reading progress.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

// ── Bookmark management composable (stateful host) ────────────────────────────

/**
 * Stateful host composable that orchestrates the three bookmark entry-point actions
 * and the shared Add/Rename bottom sheet, wired to [BookmarkViewModel].
 *
 * This composable is intended to be used within a reader screen's top app bar area.
 * It renders [BookmarkTopBarActions] plus the [BookmarkAddRenameSheet] overlay when
 * triggered. The [BookmarksListScreen] is shown separately (e.g., from the overflow menu).
 *
 * @param currentPage     The page the reader is currently viewing.
 * @param uiState         The current [BookmarkUiState] from [BookmarkViewModel].
 * @param onAddStatic     Called with (page, name) to add a Static_Bookmark.
 * @param onSetDynamic    Called with (page, name) to set the Dynamic_Bookmark.
 * @param onSetTilawah    Called with (page, name) to set the Tilawah_Bookmark.
 * @param onRename        Called with (id, type, name) to rename a bookmark.
 *
 * Requirements: 3.1, 3.2, 3.4, 3.5, 3.6, 3.7, 3.10, 3.11, 3.12
 */
@Composable
fun BookmarkActions(
    currentPage: Int,
    uiState: BookmarkUiState,
    onAddStatic: (page: Int, name: String) -> Unit,
    onSetDynamic: (page: Int, name: String) -> Unit,
    onSetTilawah: (page: Int, name: String) -> Unit,
    onRename: (id: Long, type: BookmarkType, name: String) -> Unit,
) {
    // Tracks which action is currently waiting for the sheet, null = sheet hidden
    var pendingAction by remember { mutableStateOf<BookmarkSheetAction?>(null) }

    // The static icon is disabled when 5 bookmarks already exist (Requirement 3.2)
    val staticLimitReached = uiState.bookmarks.count { it.type == BookmarkType.STATIC } >= MAX_STATIC_BOOKMARKS

    BookmarkTopBarActions(
        currentPage = currentPage,
        limitReached = staticLimitReached,
        onAddStatic  = { page -> pendingAction = BookmarkSheetAction.AddStatic(page) },
        onSetDynamic = { page -> pendingAction = BookmarkSheetAction.SetDynamic(page) },
        onSetTilawah = { page -> pendingAction = BookmarkSheetAction.SetTilawah(page) }
    )

    // Show the shared Add/Rename sheet when an action is pending
    pendingAction?.let { action ->
        BookmarkAddRenameSheet(
            action = action,
            onSave = { name ->
                when (action) {
                    is BookmarkSheetAction.AddStatic  -> onAddStatic(action.page, name)
                    is BookmarkSheetAction.SetDynamic -> onSetDynamic(action.page, name)
                    is BookmarkSheetAction.SetTilawah -> onSetTilawah(action.page, name)
                    is BookmarkSheetAction.Rename     ->
                        onRename(action.entry.id, action.entry.type, name)
                }
                pendingAction = null
            },
            onDismiss = { pendingAction = null }
        )
    }
}
