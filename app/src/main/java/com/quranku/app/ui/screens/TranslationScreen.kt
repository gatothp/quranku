package com.quranku.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quranku.app.viewmodel.PageAyatItem
import com.quranku.app.viewmodel.PageTranslationUiState
import com.quranku.app.viewmodel.SingleAyatUiState
import com.quranku.app.viewmodel.TranslationViewModel

// ── Per-ayat ModalBottomSheet ─────────────────────────────────────────────────

/**
 * A [ModalBottomSheet] displaying the Indonesian Kemenag translation for a single ayat.
 *
 * **Header** (Requirement 8.3): surat number, Indonesian Surat_Name, ayat number, and
 * the page on which the ayat begins.
 *
 * **Body**: the translation paragraph rendered in `bodyMedium`.
 *
 * **Open page button** (Requirement 8.4): tapping it calls [onOpenPage] with the page
 * number so the host can navigate the reader to that page, then dismisses the sheet.
 *
 * **Unavailable state** (Requirement 8.5): when the translation file is missing, an
 * inline "Translation unavailable for this ayat." message is shown; the "Open page"
 * button remains available so the reader can still navigate.
 *
 * Requirements: 8.1, 8.2, 8.3, 8.4, 8.5
 *
 * @param translationViewModel The [TranslationViewModel] driving this sheet.
 * @param onOpenPage           Called with the page number when the reader taps "Open page".
 * @param onDismiss            Called when the sheet should be dismissed.
 * @param sheetState           Optional externally-managed [SheetState].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SingleAyatTranslationSheet(
    translationViewModel: TranslationViewModel,
    onOpenPage: (page: Int) -> Unit,
    onDismiss: () -> Unit,
    arabicFontSize: Float = 18f,
    translationFontSize: Float = 14f,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    val uiState by translationViewModel.singleAyatState.collectAsStateWithLifecycle()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        SingleAyatSheetContent(
            uiState = uiState,
            arabicFontSize = arabicFontSize,
            translationFontSize = translationFontSize,
            onOpenPage = { page ->
                translationViewModel.onOpenPageHandled()
                onOpenPage(page)
                onDismiss()
            },
        )
    }
}

/**
 * Inner content of the per-ayat translation sheet, extracted so it can be used in
 * Compose Previews and tested independently of the [ModalBottomSheet] scaffold.
 *
 * Requirements: 8.1, 8.2, 8.3, 8.4, 8.5
 */
@Composable
internal fun SingleAyatSheetContent(
    uiState: SingleAyatUiState,
    onOpenPage: (page: Int) -> Unit,
    arabicFontSize: Float = 18f,
    translationFontSize: Float = 14f,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .padding(top = 8.dp, bottom = 24.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        when (uiState) {
            is SingleAyatUiState.Loading -> {
                // Centered progress indicator while I/O is running
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(160.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(48.dp)
                            .semantics { contentDescription = "Loading translation" },
                    )
                }
            }

            is SingleAyatUiState.Success -> {
                // Header: Arabic surat name and ayat number (Req 8.3)
                AyatHeader(
                    surat = uiState.surat,
                    arabicSuratName = uiState.arabicSuratName,
                    ayat = uiState.ayat,
                    page = uiState.page,
                )

                // Arabic Uthmani text (right-to-left, shown before translation)
                if (uiState.arabicText != null) {
                    Text(
                        text = uiState.arabicText,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = arabicFontSize.sp,
                            textDirection = TextDirection.Rtl,
                            textAlign = TextAlign.Right
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Translation text (bodyMedium per design spec)
                Text(
                    text = uiState.translationText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = translationFontSize.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                )

                // "Open page" button (Requirement 8.4)
                OpenPageButton(
                    page = uiState.page,
                    onOpenPage = onOpenPage,
                )
            }

            is SingleAyatUiState.Unavailable -> {
                // Header is still shown so the reader knows which ayat this is (Req 8.3)
                AyatHeader(
                    surat = uiState.surat,
                    arabicSuratName = uiState.arabicSuratName,
                    ayat = uiState.ayat,
                    page = uiState.page,
                )

                // Inline unavailable message (Requirement 8.5)
                Text(
                    text = "Translation unavailable for this ayat.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                // "Open page" still available even when translation is missing (Req 8.4)
                OpenPageButton(
                    page = uiState.page,
                    onOpenPage = onOpenPage,
                )
            }

            is SingleAyatUiState.Error -> {
                // General error row (e.g. ayat not in index — should be rare)
                Text(
                    text = uiState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

// ── Per-page scrollable sheet ─────────────────────────────────────────────────

/**
 * A [ModalBottomSheet] listing every ayat on the current page in reading order
 * (ascending surat then ayat), showing each ayat's header and translation text.
 *
 * Activated by the translation/globe icon in the top app bar (Requirement 8.6).
 *
 * **Each entry** (Requirement 8.7): surat number, Indonesian Surat_Name, and ayat number
 * as a header, followed by the translation paragraph.
 *
 * **Inline unavailable** (Requirement 8.5): when a translation file is missing for an
 * ayat, that entry shows "Translation unavailable for this ayat." while the rest of the
 * list remains visible.
 *
 * Requirements: 8.5, 8.6, 8.7
 *
 * @param translationViewModel The [TranslationViewModel] driving this sheet.
 * @param onDismiss            Called when the sheet should be dismissed.
 * @param sheetState           Optional externally-managed [SheetState].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PageTranslationSheet(
    translationViewModel: TranslationViewModel,
    onDismiss: () -> Unit,
    arabicFontSize: Float = 18f,
    translationFontSize: Float = 14f,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
) {
    val uiState by translationViewModel.pageTranslationState.collectAsStateWithLifecycle()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        PageTranslationSheetContent(
            uiState = uiState,
            arabicFontSize = arabicFontSize,
            translationFontSize = translationFontSize,
        )
    }
}

/**
 * Inner content for the per-page translation sheet.
 *
 * Requirements: 8.5, 8.6, 8.7
 */
@Composable
internal fun PageTranslationSheetContent(
    uiState: PageTranslationUiState,
    arabicFontSize: Float = 18f,
    translationFontSize: Float = 14f,
    modifier: Modifier = Modifier,
) {
    when (uiState) {
        is PageTranslationUiState.Loading -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = modifier
                    .fillMaxWidth()
                    .height(200.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { contentDescription = "Loading page translations" },
                )
            }
        }

        is PageTranslationUiState.Success -> {
            PageTranslationList(
                items = uiState.items,
                arabicFontSize = arabicFontSize,
                translationFontSize = translationFontSize,
                modifier = modifier,
            )
        }

        is PageTranslationUiState.Empty -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .padding(horizontal = 32.dp),
            ) {
                Text(
                    text = "No ayats found for page ${uiState.page}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }

        is PageTranslationUiState.Error -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .padding(horizontal = 32.dp),
            ) {
                Text(
                    text = uiState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * Scrollable list of [PageAyatItem] entries for the per-page translation view.
 *
 * Each item is a [PageAyatRow] showing the ayat header and translation text (or
 * "unavailable" for missing files). Items are separated by a hairline divider.
 *
 * Requirements: 8.5, 8.6, 8.7
 */
@Composable
private fun PageTranslationList(
    items: List<PageAyatItem>,
    arabicFontSize: Float = 18f,
    translationFontSize: Float = 14f,
    modifier: Modifier = Modifier,
) {
    // Sheet title
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.MenuBook,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = "Page translation",
            style = MaterialTheme.typography.titleMedium,
        )
    }

    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )

    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        items(
            items = items,
            key = { "${it.surat}:${it.ayat}" },
        ) { item ->
            PageAyatRow(
                item = item,
                arabicFontSize = arabicFontSize,
                translationFontSize = translationFontSize,
            )
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
        }
    }
}

/**
 * A single row in the per-page translation list.
 *
 * Shows:
 * - **Header** (Requirement 8.7): Arabic surat name and ayat number.
 * - **Translation text** (bodyMedium): the translation paragraph, or an inline
 *   "Translation unavailable for this ayat." message when [PageAyatItem.translationText]
 *   is null (Requirement 8.5).
 *
 * Requirements: 8.5, 8.7
 */
@Composable
private fun PageAyatRow(
    item: PageAyatItem,
    arabicFontSize: Float = 18f,
    translationFontSize: Float = 14f,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Header: Arabic surat name and ayat number (Requirement 8.7)
        Text(
            text = "${item.arabicSuratName} ${item.ayat}",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
        )

        // Arabic Uthmani text (right-to-left, shown before translation)
        if (item.arabicText != null) {
            Text(
                text = item.arabicText,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = arabicFontSize.sp,
                    textDirection = TextDirection.Rtl,
                    textAlign = TextAlign.Right
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Translation text or unavailable message (Requirements 8.5, 8.7)
        if (item.translationText != null) {
            Text(
                text = item.translationText,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = translationFontSize.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
        } else {
            Text(
                text = "Translation unavailable for this ayat.",
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = translationFontSize.sp
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

// ── Shared sub-composables ────────────────────────────────────────────────────

/**
 * Ayat header block used in both the per-ayat sheet and the per-page list.
 *
 * Renders the format: "{arabicSuratName} {ayat}"
 * Example: "An-Nisaa 176"
 *
 * Requirement 8.3, 8.7
 */
@Composable
internal fun AyatHeader(
    surat: Int,
    arabicSuratName: String,
    ayat: Int,
    page: Int,
    modifier: Modifier = Modifier,
) {
    Text(
        text = "$arabicSuratName $ayat",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.Bold,
        modifier = modifier.fillMaxWidth(),
    )
}

/**
 * "Open page" button that triggers navigation to the page where the ayat begins.
 *
 * Uses a [Button] with a leading open-in-new icon so the action is clearly distinct
 * from dismissal.
 *
 * Requirement 8.4
 */
@Composable
internal fun OpenPageButton(
    page: Int,
    onOpenPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = { onOpenPage(page) },
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Open page $page" },
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
            contentDescription = null,
            modifier = Modifier
                .size(18.dp)
                .padding(end = 2.dp),
        )
        Spacer(modifier = Modifier.size(6.dp))
        Text("Open page $page")
    }
}

// ── Full-screen Translation screen (for per-ayat view opened from Search) ─────

/**
 * A full-screen translation surface used when the per-ayat Translation_View is opened
 * from a Search result (Requirement 8.2) and there is enough content to merit a full
 * screen (e.g., long translations).
 *
 * Provides the same header, translation text, and "Open page" action as the
 * [SingleAyatTranslationSheet], but inside a scrollable full-screen [Surface] with a
 * back affordance.
 *
 * Requirements: 8.1, 8.2, 8.3, 8.4, 8.5
 *
 * @param translationViewModel The [TranslationViewModel] driving this screen.
 * @param onOpenPage           Called with the page number when the reader taps "Open page".
 * @param onNavigateUp         Called when the reader presses the back arrow.
 */
@Composable
fun SingleAyatTranslationScreen(
    translationViewModel: TranslationViewModel,
    onOpenPage: (page: Int) -> Unit,
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by translationViewModel.singleAyatState.collectAsStateWithLifecycle()

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item {
                SingleAyatSheetContent(
                    uiState = uiState,
                    onOpenPage = { page ->
                        translationViewModel.onOpenPageHandled()
                        onOpenPage(page)
                    },
                )
            }
        }
    }
}
