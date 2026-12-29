package com.quranku.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.quranku.app.R

/**
 * A [ModalBottomSheet] providing a unified "Go to" navigation with synced Page / Surat / Ayat
 * fields and a single Go button.
 *
 * Field sync behavior:
 * - Entering a page number auto-fills surat and ayat (first ayat on that page).
 * - Entering surat + ayat auto-fills the page number.
 * - Validates ayat does not exceed the maximum for the given surat.
 *
 * @param pageForAyat       Resolves (surat, ayat) → page number, or null if invalid.
 * @param firstAyatOnPage   Resolves page → Triple(surat, ayat, page) for the first ayat on that page, or null.
 * @param maxAyatForSurat   Returns the max ayat number for a surat (1..114), or 0 if invalid.
 * @param onGoToPage        Called with the resolved page number when Go is tapped.
 * @param onDismissRequest  Called when the sheet should close.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoToAyatSheet(
    pageForAyat: (surat: Int, ayat: Int) -> Int?,
    firstAyatOnPage: (page: Int) -> Triple<Int, Int, Int>?,
    maxAyatForSurat: (surat: Int) -> Int,
    surahNames: Map<Int, String>,
    onGoToPage: (page: Int) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    val focusManager = LocalFocusManager.current

    // Green color matching Help/Settings/Bookmarks screens
    val greenColor = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        androidx.compose.ui.graphics.Color(0xFF1B5E20) // Dark Green for light mode
    } else {
        androidx.compose.ui.graphics.Color(0xFF81C784) // Light Green for dark mode
    }

    // ── Localized strings resolved up-front for use inside non-@Composable
    // lambdas (onValueChange, KeyboardActions, onClick) ───────────────────
    val unknownSuratLabel = stringResource(R.string.goto_unknown_surat)
    val ayatExceedsMaxTemplate = stringResource(R.string.goto_error_ayat_exceeds_max)
    val pageNotResolvedTemplate = stringResource(R.string.goto_error_page_not_resolved)
    val invalidInputMsg = stringResource(R.string.goto_error_invalid_input)

    var pageInput  by rememberSaveable { mutableStateOf("") }
    var suratInput by rememberSaveable { mutableStateOf("") }
    var ayatInput  by rememberSaveable { mutableStateOf("") }
    var suratDisplayText by rememberSaveable { mutableStateOf("") }  // Display: "1: Al Fatihah"
    var errorMsg   by rememberSaveable { mutableStateOf<String?>(null) }
    var showSuratSuggestions by rememberSaveable { mutableStateOf(false) }

    // Track which field group the user is editing to avoid circular updates
    var editSource by remember { mutableStateOf("") } // "page" or "ayat"

    // Build filtered suggestions based on display text.
    // surahNames is included in the key so suggestions update if names arrive after
    // the sheet first opens (e.g. translation pack becomes accessible post-setup).
    val suratSuggestions = remember(suratDisplayText, surahNames) {
        if (suratDisplayText.isEmpty()) {
            emptyList()
        } else {
            (1..114).mapNotNull { surat ->
                val name = surahNames[surat] ?: return@mapNotNull null
                val displayOption = "$surat: $name"
                if (displayOption.contains(suratDisplayText, ignoreCase = true)) {
                    surat to displayOption
                } else null
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState       = sheetState,
        modifier         = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(top = 8.dp, bottom = 16.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // ── Title ─────────────────────────────────────────────────────
            Text(
                text  = stringResource(R.string.goto_title),
                style = MaterialTheme.typography.titleLarge,
            )

            // ── Page field ────────────────────────────────────────────────
            OutlinedTextField(
                value             = pageInput,
                onValueChange     = { raw ->
                    val filtered = raw.filter { it.isDigit() }
                    pageInput = filtered
                    errorMsg = null
                    editSource = "page"
                    // Sync: page → surat + ayat
                    val page = filtered.toIntOrNull()
                    if (page != null && page in 1..604) {
                        val result = firstAyatOnPage(page)
                        if (result != null) {
                            suratInput = result.first.toString()
                            ayatInput = result.second.toString()
                            suratDisplayText = "${result.first}: ${surahNames[result.first] ?: unknownSuratLabel}"
                        }
                    }
                },
                label             = { Text(stringResource(R.string.goto_page_label)) },
                placeholder       = { Text(stringResource(R.string.goto_page_placeholder)) },
                isError           = errorMsg != null && editSource == "page",
                keyboardOptions   = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction    = ImeAction.Next,
                ),
                singleLine        = true,
                modifier          = Modifier.fillMaxWidth(),
            )

            // ── Surat + Ayat fields side-by-side ──────────────────────────
            Row(
                modifier            = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment   = Alignment.Top,
            ) {
                // Surat field with autocomplete (70%)
                Column(modifier = Modifier.weight(0.7f)) {
                    OutlinedTextField(
                        value             = suratDisplayText,
                        onValueChange     = { input ->
                            suratDisplayText = input
                            errorMsg = null
                            editSource = "ayat"
                            showSuratSuggestions = true
                            // Try to parse surat number if user enters a number
                            val number = input.takeWhile { it.isDigit() }.toIntOrNull()
                            if (number != null && number in 1..114) {
                                suratInput = number.toString()
                            }
                        },
                        label             = { Text(stringResource(R.string.goto_surat_label)) },
                        placeholder       = { Text(stringResource(R.string.goto_surat_placeholder)) },
                        isError           = errorMsg != null && editSource == "ayat",
                        keyboardOptions   = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction    = ImeAction.Next,
                        ),
                        singleLine        = true,
                        modifier          = Modifier.fillMaxWidth(),
                    )
                    
                    // Inline suggestions list — avoids DropdownMenu stealing focus/keyboard
                    if (showSuratSuggestions && suratSuggestions.isNotEmpty()) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                        ) {
                            Column(
                                modifier = Modifier.verticalScroll(rememberScrollState())
                            ) {
                                suratSuggestions.take(10).forEach { (suratNum, displayOption) ->
                                    Text(
                                        text = displayOption,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                suratDisplayText = displayOption
                                                suratInput = suratNum.toString()
                                                showSuratSuggestions = false
                                                // Sync: surat → page with current ayat
                                                val ayat = ayatInput.toIntOrNull() ?: 1
                                                val page = pageForAyat(suratNum, ayat)
                                                if (page != null) {
                                                    pageInput = page.toString()
                                                }
                                            }
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                        }
                    }
                }

                // Ayat field (30%)
                OutlinedTextField(
                    value             = ayatInput,
                    onValueChange     = { raw ->
                        val filtered = raw.filter { it.isDigit() }
                        ayatInput = filtered
                        errorMsg = null
                        editSource = "ayat"
                        // Sync: surat + ayat → page
                        val surat = suratInput.toIntOrNull()
                        val ayat = filtered.toIntOrNull()
                        if (surat != null && ayat != null) {
                            val page = pageForAyat(surat, ayat)
                            if (page != null) {
                                pageInput = page.toString()
                            }
                        }
                    },
                    label             = { Text(stringResource(R.string.goto_ayat_label)) },
                    placeholder       = { Text(stringResource(R.string.goto_ayat_placeholder)) },
                    isError           = errorMsg != null && editSource == "ayat",
                    keyboardOptions   = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction    = ImeAction.Done,
                    ),
                    keyboardActions   = KeyboardActions(onDone = {
                        focusManager.clearFocus()
                        val surat = suratInput.toIntOrNull()
                        val ayat = ayatInput.toIntOrNull()
                        if (surat != null && surat in 1..114 && ayat != null && ayat >= 1) {
                            val max = maxAyatForSurat(surat)
                            if (ayat > max) {
                                errorMsg = ayatExceedsMaxTemplate.format(surat, max)
                            } else {
                                val page = pageInput.toIntOrNull()
                                if (page != null && page in 1..604) {
                                    onGoToPage(page)
                                } else {
                                    errorMsg = pageNotResolvedTemplate.format(surat, ayat)
                                }
                            }
                        } else {
                            val page = pageInput.toIntOrNull()
                            if (page != null && page in 1..604) {
                                onGoToPage(page)
                            } else {
                                errorMsg = invalidInputMsg
                            }
                        }
                    }),
                    singleLine        = true,
                    modifier          = Modifier.weight(0.3f),
                )
            }

            // ── Error message ─────────────────────────────────────────────
            if (errorMsg != null) {
                Text(
                    text  = errorMsg!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            // ── Action buttons ────────────────────────────────────────────
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment     = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDismissRequest,
                    colors = androidx.compose.material3.ButtonDefaults.textButtonColors(
                        contentColor = greenColor
                    )
                ) {
                    Text(stringResource(R.string.bookmark_action_cancel))
                }

                Spacer(modifier = Modifier.width(8.dp))

                Button(
                    onClick = {
                        focusManager.clearFocus()
                        val surat = suratInput.toIntOrNull()
                        val ayat = ayatInput.toIntOrNull()
                        // Validate ayat doesn't exceed max for this surat
                        if (surat != null && surat in 1..114 && ayat != null && ayat >= 1) {
                            val max = maxAyatForSurat(surat)
                            if (ayat > max) {
                                errorMsg = ayatExceedsMaxTemplate.format(surat, max)
                                return@Button
                            }
                        }
                        val page = pageInput.toIntOrNull()
                        if (page != null && page in 1..604) {
                            onGoToPage(page)
                        } else {
                            errorMsg = invalidInputMsg
                        }
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = greenColor,
                        contentColor = androidx.compose.ui.graphics.Color.White
                    )
                ) {
                    Text(stringResource(R.string.goto_action_go))
                }
            }
        }
    }
}
