package com.quranku.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.capitalize
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.dp
import com.quranku.app.R
import kotlinx.coroutines.launch

/**
 * Edition selector [ModalBottomSheet] titled "Mushaf edition".
 *
 * Lists all [availableEditions] as single-choice rows with a trailing checkmark on the
 * [activeEdition]. Tapping a row dismisses the sheet and calls [onEditionSelected] with the
 * chosen edition identifier so the caller can forward it to [ReaderViewModel.switchEdition].
 *
 * If the newly selected edition has no loadable page image for the current page number, the
 * error is surfaced by the existing [ReaderViewModel] / [ReaderScreen] snackbar pipeline:
 * "Page {n} isn't available in the {edition} edition." (Requirement 9.6). This sheet itself
 * only needs to trigger the switch — no additional error handling is required here.
 *
 * On first run [activeEdition] is `"madinah"` (persisted default from [SettingsRepository],
 * Requirement 9.2). That edition is therefore pre-checked when the sheet opens for the
 * first time.
 *
 * Requirements: 9.1, 9.2, 9.3, 9.4, 9.6
 *
 * @param availableEditions  List of edition identifiers discovered under `files/mushaf/`
 *                           (Requirement 9.1). Pass the output of
 *                           [PageImageRepository.availableEditions].
 * @param activeEdition      The identifier of the currently active Mushaf edition
 *                           (Requirement 9.3). Comes from [ReaderUiState.edition].
 * @param onEditionSelected  Called with the selected edition identifier. The host should
 *                           forward this to [ReaderViewModel.switchEdition] (Requirement 9.4).
 * @param onDismissRequest   Called when the sheet should close without a selection change
 *                           (back gesture or scrim tap).
 * @param sheetState         Optional externally-managed [SheetState]; defaults to a new state.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditionSelectorSheet(
    availableEditions: List<String>,
    activeEdition: String,
    onEditionSelected: (edition: String) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    val scope = rememberCoroutineScope()

    /**
     * Dismiss the sheet, then notify the caller of the selected edition.
     * The order (hide first, then callback) mirrors the pattern used in
     * [BookmarkAddRenameSheet] and [GoToAyatSheet].
     */
    fun selectAndDismiss(edition: String) {
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            onEditionSelected(edition)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        EditionSelectorSheetContent(
            availableEditions = availableEditions,
            activeEdition = activeEdition,
            onEditionSelected = { edition -> selectAndDismiss(edition) },
        )
    }
}

/**
 * Stateless content of the edition selector sheet, extracted for testability and
 * Compose Preview support.
 *
 * Renders:
 * 1. A "Mushaf edition" title.
 * 2. A vertically scrollable [Column] of [EditionRow] entries — one per
 *    [availableEditions] entry — with the [activeEdition] row carrying a trailing checkmark.
 *
 * Requirements: 9.1, 9.2, 9.3, 9.4
 */
@Composable
internal fun EditionSelectorSheetContent(
    availableEditions: List<String>,
    activeEdition: String,
    onEditionSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 16.dp),
    ) {
        // ── Sheet title ───────────────────────────────────────────────────
        Text(
            text = stringResource(R.string.edition_selector_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
        )

        // ── Edition rows (scrollable when list is long) ───────────────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            if (availableEditions.isEmpty()) {
                // Graceful fallback when no editions are discoverable (stripped build, etc.)
                Text(
                    text = stringResource(R.string.edition_selector_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                )
            } else {
                availableEditions.forEach { edition ->
                    EditionRow(
                        edition = edition,
                        isActive = edition == activeEdition,
                        onClick = { onEditionSelected(edition) },
                    )
                }
            }
        }
    }
}

/**
 * A single edition list row.
 *
 * Uses a [ListItem] with:
 * - **Headline**: the edition identifier formatted for display (e.g., "madinah" → "Madinah").
 * - **Trailing content**: a checkmark icon ([Icons.Filled.Check]) when [isActive] is true;
 *   nothing otherwise (Requirement 9.3).
 *
 * Accessibility: the row has a `selected` semantic property so TalkBack announces whether
 * the edition is currently active, and its `role` is [Role.RadioButton] to indicate
 * single-selection behavior.
 *
 * Requirements: 9.3, 9.4
 */
@Composable
private fun EditionRow(
    edition: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Format the edition identifier for display:
    // underscores → spaces, then capitalise each word
    // e.g. "madinah" → "Madinah", "madinah_v2" → "Madinah V2"
    val displayName = edition
        .replace('_', ' ')
        .split(' ')
        .joinToString(" ") { it.capitalize(Locale.current) }

    ListItem(
        headlineContent = {
            Text(
                text = displayName,
                style = MaterialTheme.typography.bodyLarge,
            )
        },
        trailingContent = if (isActive) {
            {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = stringResource(R.string.edition_selector_active_desc),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        } else {
            null
        },
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics {
                role = Role.RadioButton
                selected = isActive
                contentDescription = if (isActive) "$displayName, selected" else displayName
            },
    )
}
