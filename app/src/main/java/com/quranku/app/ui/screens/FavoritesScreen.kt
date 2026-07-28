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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Star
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.quranku.app.domain.model.AyatRef
import com.quranku.app.domain.model.FavoriteEntry
import com.quranku.app.viewmodel.FavoritesViewModel
import kotlinx.coroutines.launch

// ── Constants ─────────────────────────────────────────────────────────────────

private const val MAX_FAVORITE_NAME_LENGTH = 50

// ── Top-level FavoritesScreen composable ──────────────────────────────────────

/**
 * Top-level @Composable function for the Favorites screen.
 *
 * Orchestrates the display of the favorites list, empty state, rename input, and
 * navigation events. Collects state from the provided [FavoritesViewModel] and
 * handles one-shot navigation events.
 *
 * @param viewModel The [FavoritesViewModel] that manages state and CRUD operations.
 * @param onNavigate Callback invoked when the user taps a favorite to navigate to
 *                   that ayat in the reader. Called with an [AyatRef].
 * @param onDismiss Callback invoked when the user dismisses the screen (back button).
 *
 * Requirements: 2.1, 3.1, 3.2, 3.3
 */
@Composable
fun FavoritesScreen(
    viewModel: FavoritesViewModel,
    onNavigate: (ayatRef: AyatRef) -> Unit,
    onDismiss: () -> Unit,
) {
    // Collect state from ViewModel using collectAsState()
    // Requirement: 2.1, 3.1, 3.2, 3.3
    val favoritesUiState by viewModel.uiState.collectAsState()
    val navigateToAyat by viewModel.navigateToAyat.collectAsState()

    // Handle one-shot navigation event (Requirement 3.1, 3.2, 3.3)
    LaunchedEffect(navigateToAyat) {
        navigateToAyat?.let { ref ->
            viewModel.onNavigationHandled()
            onNavigate(ref)
        }
    }

    // Use the internal implementation with collected state
    FavoritesScreenContent(
        uiState = favoritesUiState,
        onNavigate = { entry -> viewModel.navigateToFavorite(entry) },
        onDelete = { id -> viewModel.deleteFavorite(id) },
        onRename = { id, name -> viewModel.renameFavorite(id, name) },
        onDismissError = { viewModel.clearAddError() },
        onDismissDeleteError = { viewModel.clearDeleteError() },
        onDismissNameTooLong = { viewModel.clearNameTooLong() },
        onDismissSuccessMessage = { viewModel.clearSuccessMessage() },
        suratName = { surat -> viewModel.suratName(surat) },
        onDismiss = onDismiss,
    )
}

// ── Internal screen content composable ────────────────────────────────────────

/**
 * Internal implementation of the FavoritesScreen UI.
 *
 * Displays the favorites list, empty state, error/success messages, and rename input.
 *
 * @param uiState The current UI state from [FavoritesViewModel].
 * @param onNavigate Called when a favorite row is tapped.
 * @param onDelete Called when delete action is triggered.
 * @param onRename Called when rename is submitted.
 * @param onDismissError Called when add error snackbar is dismissed.
 * @param onDismissDeleteError Called when delete error snackbar is dismissed.
 * @param onDismissNameTooLong Called when the name too long error is dismissed.
 * @param onDismissSuccessMessage Called when success message snackbar is dismissed.
 * @param onDismiss Called when the screen should close.
 *
 * Requirements: 2.1, 2.4, 2.5, 3.1, 3.2, 3.3, 4.1, 5.1, 5.6
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FavoritesScreenContent(
    uiState: com.quranku.app.viewmodel.FavoritesUiState,
    onNavigate: (FavoriteEntry) -> Unit,
    onDelete: (Long) -> Unit,
    onRename: (Long, String?) -> Unit,
    onDismissError: () -> Unit,
    onDismissDeleteError: () -> Unit,
    onDismissNameTooLong: () -> Unit,
    onDismissSuccessMessage: () -> Unit,
    suratName: (Int) -> String,
    onDismiss: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var renameTargetEntry by remember { mutableStateOf<FavoriteEntry?>(null) }

    // Show add error snackbar when addError flag is true (Requirement 1.8)
    LaunchedEffect(uiState.addError) {
        if (uiState.addError) {
            snackbarHostState.showSnackbar("Could not save favorite. Please try again.")
            onDismissError()
        }
    }

    // Show delete error snackbar when deleteError flag is true (Requirement 4.6)
    LaunchedEffect(uiState.deleteError) {
        if (uiState.deleteError) {
            snackbarHostState.showSnackbar("Could not delete favorite. Please try again.")
            onDismissDeleteError()
        }
    }

    // Show success message snackbar when successMessage is not null (Requirement 7.5)
    LaunchedEffect(uiState.successMessage) {
        uiState.successMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
            onDismissSuccessMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Favorites") },
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Filled.Star,
                            contentDescription = "Close favorites"
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        if (uiState.isEmpty) {
            // Empty state when no favorites exist (Requirement 2.4)
            FavoritesEmptyState(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 32.dp)
            )
        } else {
            // Alternating band colours
            val bandEven = MaterialTheme.colorScheme.surface
            val bandOdd  = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)

            // List of favorites (Requirement 2.3, 2.5)
            LazyColumn(
                contentPadding = innerPadding,
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(
                    items = uiState.favorites,
                    key = { _, entry -> entry.id }
                ) { index, entry ->
                    FavoriteListRow(
                        entry = entry,
                        suratDisplayName = suratName(entry.surat),
                        bandColor = if (index % 2 == 0) bandOdd else bandEven,
                        onClick = { onNavigate(entry) },
                        onRename = { renameTargetEntry = entry },
                        onDelete = { onDelete(entry.id) }
                    )
                }
            }
        }
    }

    // Show rename input sheet when renaming (Requirement 5.1)
    renameTargetEntry?.let { entry ->
        FavoriteRenameSheet(
            entry = entry,
            nameTooLong = uiState.nameTooLong,
            onSave = { newName ->
                onRename(entry.id, newName)
                renameTargetEntry = null
            },
            onDismiss = {
                onDismissNameTooLong()
                renameTargetEntry = null
            }
        )
    }
}

// ── Individual favorite row ───────────────────────────────────────────────────

/**
 * A single [ListItem] row for one [FavoriteEntry].
 *
 * Displays the favorite name and page number concurrently in the same row
 * (Requirement 2.5). Tapping the row navigates to that page (Requirement 3.1, 3.2).
 * Trailing overflow menu provides Rename and Delete actions (Requirement 4.1, 5.1).
 *
 * Requirements: 2.5, 3.1, 3.2, 4.1, 5.1
 */
@Composable
private fun FavoriteListRow(
    entry: FavoriteEntry,
    suratDisplayName: String,
    bandColor: Color,
    onClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    var overflowExpanded by remember { mutableStateOf(false) }

    ListItem(
        headlineContent = { Text(entry.name) },
        supportingContent = {
            Text(
                text = "$suratDisplayName ${entry.ayat}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Icon(
                imageVector = Icons.Outlined.Star,
                contentDescription = "Favorite: $suratDisplayName ${entry.ayat}",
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
        colors = ListItemDefaults.colors(containerColor = bandColor),
        modifier = Modifier.clickable { onClick() }
    )
}

// ── Rename ModalBottomSheet ───────────────────────────────────────────────────

/**
 * Modal bottom sheet for renaming a favorite.
 *
 * Displays a text field pre-filled with the current name (Requirement 5.1).
 * Validates that the name does not exceed 50 characters (Requirement 5.6).
 * Shows an inline error message "Name must be 50 characters or fewer" when the
 * name exceeds 50 characters (Requirement 5.6).
 *
 * @param entry The favorite entry being renamed.
 * @param nameTooLong True when the last rename was rejected due to name > 50 chars.
 * @param onSave Called with the new name when Save is tapped.
 * @param onDismiss Called when the sheet is cancelled or dismissed.
 *
 * Requirements: 5.1, 5.6
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FavoriteRenameSheet(
    entry: FavoriteEntry,
    nameTooLong: Boolean,
    onSave: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    var nameText by rememberSaveable { mutableStateOf(entry.name) }

    val isNameTooLong = nameText.length > MAX_FAVORITE_NAME_LENGTH
    val charCount = nameText.length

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
                text = "Rename favorite",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(bottom = 4.dp)
            )

            // Name text field with character counter
            OutlinedTextField(
                value = nameText,
                onValueChange = { 
                    nameText = it
                    // Reset nameTooLong flag when user edits (Requirement 5.7)
                    if (nameTooLong) {
                        onDismiss()
                    }
                },
                label = { Text("Name") },
                singleLine = true,
                isError = isNameTooLong,
                supportingText = {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Inline error message when name exceeds 50 chars (Requirement 5.6)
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
                            text = "$charCount / $MAX_FAVORITE_NAME_LENGTH",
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

// ── Empty state ───────────────────────────────────────────────────────────────

/**
 * Centered empty-state message with star icon and descriptive text.
 *
 * Displayed when the user has no saved favorites yet (Requirement 2.4).
 *
 * Requirements: 2.4
 */
@Composable
private fun FavoritesEmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Outlined.Star,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(64.dp)
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "No favorites yet. Tap the star icon to save your favorite pages.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
