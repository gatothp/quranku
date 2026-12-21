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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.quranku.app.R
import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.BookmarkType
import com.quranku.app.viewmodel.BookmarkUiState
import com.quranku.app.viewmodel.BookmarkViewModel
import kotlinx.coroutines.launch

// ── Constants ─────────────────────────────────────────────────────────────────

private const val MAX_BOOKMARK_NAME_LENGTH = 50

// ── Bookmark sheet action ─────────────────────────────────────────────────────

/**
 * Identifies which action triggered the bottom sheet.
 */
sealed interface BookmarkSheetAction {
    /** Set/advance the Tilawah bookmark to this page. */
    data class SetTilawah(val page: Int) : BookmarkSheetAction
    /** Add a new User bookmark for this page. */
    data class AddUser(val page: Int) : BookmarkSheetAction
    /** Rename an existing bookmark entry. */
    data class Rename(val entry: BookmarkEntry) : BookmarkSheetAction
    /** Show checklist to set bookmarks for the current page. */
    data class SetBookmarksForPage(val page: Int) : BookmarkSheetAction
}

// ── Top bar actions ───────────────────────────────────────────────────────────

/**
 * Two bookmark action buttons for the reader top app bar.
 *
 * 1. **Tilawah** (AutoStories icon) — always enabled; sets current recitation position.
 * 2. **Add User Bookmark** (Star icon) — disabled when 4 User bookmarks exist.
 *
 * @param currentPage       The page currently shown in the reader.
 * @param userLimitReached  True when 4 User bookmarks already exist.
 * @param onSetTilawah      Called when the Tilawah icon is tapped.
 * @param onAddUser         Called when the star icon is tapped.
 */
@Composable
fun BookmarkTopBarActions(
    currentPage: Int,
    userLimitReached: Boolean,
    onSetTilawah: (page: Int) -> Unit,
    onAddUser: (page: Int) -> Unit,
) {
    // Tilawah — always available
    IconButton(onClick = { onSetTilawah(currentPage) }) {
        Icon(
            imageVector = Icons.Filled.AutoStories,
            contentDescription = stringResource(R.string.bookmark_set_tilawah_progress_desc, currentPage)
        )
    }

    // User bookmark — disabled at limit
    IconButton(
        onClick = { onAddUser(currentPage) },
        enabled = !userLimitReached
    ) {
        Icon(
            imageVector = if (userLimitReached) Icons.Outlined.BookmarkBorder else Icons.Outlined.BookmarkBorder,
            contentDescription = if (userLimitReached)
                stringResource(R.string.bookmark_limit_reached_desc)
            else
                stringResource(R.string.bookmark_add_for_page_desc, currentPage),
            tint = if (userLimitReached)
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            else
                MaterialTheme.colorScheme.onSurface
        )
    }
}

// ── Add / Rename ModalBottomSheet ─────────────────────────────────────────────

/**
 * Shared Add/Rename [ModalBottomSheet] for both bookmark types.
 *
 * - Pre-filled with a sensible default name.
 * - Shows a 0/50 character counter.
 * - Disables Save and shows an inline error when name > 50 chars.
 * - Sending empty/whitespace applies the default "Page N" name at the repository layer.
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

    val pageNameTemplate = stringResource(R.string.bookmark_page_name_default)
    val defaultName = when (action) {
        is BookmarkSheetAction.SetTilawah -> pageNameTemplate.format(action.page)
        is BookmarkSheetAction.AddUser    -> pageNameTemplate.format(action.page)
        is BookmarkSheetAction.Rename     -> action.entry.name
        is BookmarkSheetAction.SetBookmarksForPage -> ""  // Not used for this action type
    }

    var nameText by rememberSaveable { mutableStateOf(defaultName) }
    val isNameTooLong = nameText.length > MAX_BOOKMARK_NAME_LENGTH

    val title = when (action) {
        is BookmarkSheetAction.SetTilawah -> stringResource(R.string.bookmark_sheet_title_set_tilawah)
        is BookmarkSheetAction.AddUser    -> stringResource(R.string.bookmark_sheet_title_add)
        is BookmarkSheetAction.Rename     -> stringResource(R.string.bookmark_sheet_title_rename)
        is BookmarkSheetAction.SetBookmarksForPage -> ""  // Not used
    }

    // Don't render for SetBookmarksForPage action
    if (action is BookmarkSheetAction.SetBookmarksForPage) {
        onDismiss()
        return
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

            OutlinedTextField(
                value = nameText,
                onValueChange = { nameText = it },
                label = { Text(stringResource(R.string.bookmark_name_label)) },
                singleLine = true,
                isError = isNameTooLong,
                supportingText = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        if (isNameTooLong) {
                            Text(
                                text = stringResource(R.string.bookmark_name_too_long, MAX_BOOKMARK_NAME_LENGTH),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        Text(
                            text = stringResource(R.string.bookmark_name_char_count, nameText.length, MAX_BOOKMARK_NAME_LENGTH),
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { dismiss() }) { Text(stringResource(R.string.bookmark_action_cancel)) }
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = { save() },
                    enabled = !isNameTooLong
                ) { Text(stringResource(R.string.bookmark_action_save)) }
            }
        }
    }
}

// ── Bookmark checklist sheet ──────────────────────────────────────────────────

/**
 * Modal bottom sheet showing a checklist of all bookmarks.
 * Users can check/uncheck to set bookmarks for the current page.
 *
 * When a bookmark checkbox is toggled:
 * - Tilawah: always moves to current page (always checked for current page)
 * - User: if checked → move to current page; if unchecked → move to another page (or keep as is)
 *
 * For this implementation, we move bookmarks to the current page when checked.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarkChecklistSheet(
    page: Int,
    bookmarks: List<BookmarkEntry>,
    onSetTilawah: (page: Int) -> Unit,
    onUndoTilawah: (currentPage: Int, originalPage: Int) -> Unit,
    onUpdateUserPage: (bookmarkId: Long, page: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)

    // Green color matching Help/Settings screens
    val greenColor = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color(0xFF1B5E20) // Dark Green for light mode
    } else {
        Color(0xFF81C784) // Light Green for dark mode
    }

    // Capture each bookmark's original page when the sheet first opens.
    // Used to restore the page when the user undoes a selection.
    val initialPages = remember { bookmarks.associate { it.id to it.page } }

    fun toggleBookmark(entry: BookmarkEntry) {
        if (entry.page == page) {
            // Bookmark is already on this page — undo: restore original page if it was different
            val originalPage = initialPages[entry.id]
            if (originalPage != null && originalPage != page) {
                when (entry.type) {
                    BookmarkType.TILAWAH -> onUndoTilawah(page, originalPage)
                    BookmarkType.USER    -> onUpdateUserPage(entry.id, originalPage)
                }
            }
        } else {
            // Move bookmark to the current page
            when (entry.type) {
                BookmarkType.TILAWAH -> onSetTilawah(page)
                BookmarkType.USER    -> onUpdateUserPage(entry.id, page)
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { onDismiss() },
        sheetState = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = stringResource(R.string.bookmark_checklist_title, page),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = 16.dp, start = 8.dp)
            )

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(
                    items = bookmarks,
                    key = { "${it.type}_${it.id}" }
                ) { entry ->
                    val isOnPage = entry.page == page
                    val icon = when (entry.type) {
                        BookmarkType.TILAWAH -> Icons.Filled.AutoStories
                        BookmarkType.USER    -> Icons.Filled.Bookmark
                    }
                    val iconDesc = when (entry.type) {
                        BookmarkType.TILAWAH -> stringResource(R.string.bookmark_tilawah_desc)
                        BookmarkType.USER    -> stringResource(R.string.bookmark_user_desc)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { toggleBookmark(entry) }
                            .padding(vertical = 8.dp, horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Checkbox(
                            checked = isOnPage,
                            onCheckedChange = { toggleBookmark(entry) },
                            colors = androidx.compose.material3.CheckboxDefaults.colors(
                                checkedColor = greenColor,
                                uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                checkmarkColor = MaterialTheme.colorScheme.surface,
                            ),
                        )
                        Icon(
                            imageVector = icon,
                            contentDescription = iconDesc,
                            modifier = Modifier.size(24.dp),
                            tint = greenColor
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = entry.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                            )
                            Text(
                                text = stringResource(R.string.bookmark_page_label, entry.page),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

// ── Bookmarks list screen ─────────────────────────────────────────────────────

/**
 * Full-screen bookmarks management screen.
 *
 * Display order:
 * 1. Tilawah bookmark section (always at top, cannot be deleted, with add bookmark button)
 * 2. User bookmarks (by creation time, oldest first)
 *
 * Tapping a row navigates to that page.
 * Overflow menu: Rename (both types) and Delete (User only — Tilawah shows no Delete).
 * Snackbar shown when [BookmarkUiState.limitReached] is true.
 *
 * @param onAddUser Called when the add bookmark button in the Tilawah section is tapped.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookmarksListScreen(
    uiState: BookmarkUiState,
    onNavigate: (BookmarkEntry) -> Unit,
    onRename: (BookmarkEntry) -> Unit,
    onDeleteUser: (Long) -> Unit,
    onAddUser: () -> Unit,
    onDismiss: () -> Unit,
    onLimitShown: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val limitReachedMessage = stringResource(
        R.string.bookmark_limit_reached_message,
        BookmarkViewModel.MAX_USER_BOOKMARKS,
    )

    LaunchedEffect(uiState.limitReached) {
        if (uiState.limitReached) {
            snackbarHostState.showSnackbar(limitReachedMessage)
            onLimitShown()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.bookmarks_title)) },
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Filled.Bookmark,
                            contentDescription = stringResource(R.string.bookmarks_close_desc)
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        // Alternating band colours
        val bandEven = MaterialTheme.colorScheme.surface
        val bandOdd  = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)

        if (uiState.isEmpty) {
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
                // Tilawah row — always index 0 → light grey band
                item {
                    uiState.tilawah?.let { tilawah ->
                        // Green color matching Help/Settings screens
                        val greenColor = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
                            Color(0xFF1B5E20) // Dark Green for light mode
                        } else {
                            Color(0xFF81C784) // Light Green for dark mode
                        }
                        
                        Column(modifier = Modifier.fillMaxWidth()) {
                            BookmarkListRow(
                                entry = tilawah,
                                bandColor = bandOdd,
                                onClick = {
                                    onNavigate(tilawah)
                                    onDismiss()
                                },
                                onRename = { onRename(tilawah) },
                                onDelete = null
                            )
                            // Add bookmark button below Tilawah
                            if (!uiState.userLimitReached) {
                                TextButton(
                                    onClick = onAddUser,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.BookmarkAdd,
                                        contentDescription = null,
                                        modifier = Modifier.padding(end = 8.dp),
                                        tint = greenColor
                                    )
                                    Text(
                                        text = stringResource(R.string.bookmark_add_button),
                                        color = greenColor
                                    )
                                }
                            }
                        }
                    }
                }

                // User bookmarks — continue alternating from index 1
                itemsIndexed(
                    items = uiState.userBookmarks,
                    key = { _, entry -> "user_${entry.id}" }
                ) { index, entry ->
                    // index 0 here = overall list position 1 → white band
                    BookmarkListRow(
                        entry = entry,
                        bandColor = if (index % 2 == 0) bandEven else bandOdd,
                        onClick = {
                            onNavigate(entry)
                            onDismiss()
                        },
                        onRename = { onRename(entry) },
                        onDelete = { onDeleteUser(entry.id) }
                    )
                }
            }
        }
    }
}

// ── Individual bookmark row ───────────────────────────────────────────────────

/**
 * A single list row for one [BookmarkEntry].
 *
 * - TILAWAH: AutoStories icon, "Tilawah progress · Page N" subtitle, no Delete
 * - USER:    Star icon, "Page N" subtitle, Delete option available
 *
 * @param onDelete  Null for Tilawah bookmarks (deletion not allowed).
 */
@Composable
private fun BookmarkListRow(
    entry: BookmarkEntry,
    bandColor: Color,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    var overflowExpanded by remember { mutableStateOf(false) }

    // Green color matching Help/Settings screens
    val greenColor = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color(0xFF1B5E20) // Dark Green for light mode
    } else {
        Color(0xFF81C784) // Light Green for dark mode
    }

    val (icon, secondaryText) = when (entry.type) {
        BookmarkType.TILAWAH -> Pair(
            Icons.Filled.AutoStories,
            stringResource(R.string.bookmark_tilawah_progress_page, entry.page)
        )
        BookmarkType.USER -> Pair(
            Icons.Filled.Bookmark,
            stringResource(R.string.bookmark_page_label, entry.page)
        )
    }

    val iconDesc = when (entry.type) {
        BookmarkType.TILAWAH -> stringResource(R.string.bookmark_tilawah_desc)
        BookmarkType.USER    -> stringResource(R.string.bookmark_user_desc)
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
                contentDescription = iconDesc,
                tint = greenColor
            )
        },
        trailingContent = {
            Box {
                IconButton(onClick = { overflowExpanded = true }) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.bookmark_more_options_desc, entry.name)
                    )
                }
                DropdownMenu(
                    expanded = overflowExpanded,
                    onDismissRequest = { overflowExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bookmark_action_rename)) },
                        onClick = {
                            overflowExpanded = false
                            onRename()
                        }
                    )
                    if (onDelete != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.bookmark_action_delete)) },
                            onClick = {
                                overflowExpanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        },
        colors = ListItemDefaults.colors(containerColor = bandColor),
        modifier = Modifier.clickable { onClick() }
    )
}

// ── Empty state ───────────────────────────────────────────────────────────────

@Composable
private fun BookmarksEmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Outlined.BookmarkBorder,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.bookmarks_empty_state),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

// ── Stateful host composable ──────────────────────────────────────────────────

/**
 * Stateful composable that hosts the two top-bar bookmark action buttons and manages
 * the Add/Rename bottom sheet. Intended for use in the reader's top app bar area.
 *
 * @param currentPage   Page currently shown in the reader.
 * @param uiState       Current [BookmarkUiState].
 * @param onSetTilawah  Called with (page, name) to advance the Tilawah bookmark.
 * @param onAddUser     Called with (page, name) to add a User bookmark.
 * @param onRename      Called with (id, type, name) to rename a bookmark.
 */
@Composable
fun BookmarkActions(
    currentPage: Int,
    uiState: BookmarkUiState,
    onSetTilawah: (page: Int, name: String) -> Unit,
    onAddUser: (page: Int, name: String) -> Unit,
    onRename: (id: Long, type: BookmarkType, name: String) -> Unit,
) {
    var pendingAction by remember { mutableStateOf<BookmarkSheetAction?>(null) }

    BookmarkTopBarActions(
        currentPage      = currentPage,
        userLimitReached = uiState.userLimitReached,
        onSetTilawah     = { page -> pendingAction = BookmarkSheetAction.SetTilawah(page) },
        onAddUser        = { page -> pendingAction = BookmarkSheetAction.AddUser(page) },
    )

    pendingAction?.let { action ->
        BookmarkAddRenameSheet(
            action    = action,
            onSave    = { name ->
                when (action) {
                    is BookmarkSheetAction.SetTilawah -> onSetTilawah(action.page, name)
                    is BookmarkSheetAction.AddUser    -> onAddUser(action.page, name)
                    is BookmarkSheetAction.Rename     ->
                        onRename(action.entry.id, action.entry.type, name)
                    is BookmarkSheetAction.SetBookmarksForPage -> Unit  // Not used in this context
                }
                pendingAction = null
            },
            onDismiss = { pendingAction = null }
        )
    }
}
