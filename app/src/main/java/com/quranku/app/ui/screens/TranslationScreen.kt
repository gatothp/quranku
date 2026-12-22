package com.quranku.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quranku.app.R
import com.quranku.app.viewmodel.PageAyatItem
import com.quranku.app.viewmodel.PageTranslationUiState
import com.quranku.app.viewmodel.SingleAyatUiState
import com.quranku.app.viewmodel.TranslationViewModel

// ── Per-ayat ModalBottomSheet ─────────────────────────────────────────────────

/**
 * A full-screen [ModalBottomSheet] displaying the Indonesian Kemenag translation for a single ayat.
 *
 * **Header** (Requirement 8.3): Arabic surat name and ayat number, with a copy icon
 * in the upper-right corner to copy the Arabic text and translation to the clipboard.
 * Also includes a back arrow to dismiss the sheet.
 *
 * **Body**: the translation paragraph rendered in `bodyMedium`, with full scrolling support
 * to accommodate long translations.
 *
 * **Unavailable state** (Requirement 8.5): when the translation file is missing, an
 * inline "Translation unavailable for this ayat." message is shown.
 *
 * Requirements: 8.1, 8.2, 8.3, 8.5
 *
 * @param translationViewModel The [TranslationViewModel] driving this sheet.
 * @param onDismiss            Called when the sheet should be dismissed.
 * @param sheetState           Optional externally-managed [SheetState].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SingleAyatTranslationSheet(
    translationViewModel: TranslationViewModel,
    onOpenPage: (page: Int) -> Unit = {},
    onDismiss: () -> Unit,
    arabicFontSize: Float = 18f,
    translationFontSize: Float = 14f,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
) {
    val uiState by translationViewModel.singleAyatState.collectAsStateWithLifecycle()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = modifier,
    ) {
        SingleAyatSheetFullScreen(
            uiState = uiState,
            arabicFontSize = arabicFontSize,
            translationFontSize = translationFontSize,
            onNavigatePrevious = { translationViewModel.navigatePreviousAyat() },
            onNavigateNext = { translationViewModel.navigateNextAyat() },
            onDismiss = onDismiss,
        )
    }
}

/**
 * Inner content of the per-ayat translation sheet, extracted so it can be used in
 * Compose Previews and tested independently of the [ModalBottomSheet] scaffold.
 *
 * Requirements: 8.1, 8.2, 8.3, 8.5
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SingleAyatSheetFullScreen(
    uiState: SingleAyatUiState,
    arabicFontSize: Float = 18f,
    translationFontSize: Float = 14f,
    onNavigatePrevious: () -> Unit = {},
    onNavigateNext: () -> Unit = {},
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboardManager = LocalClipboardManager.current
    val toastState = rememberCopyToastState()
    val scrollState = rememberScrollState()
    val titleFallback = stringResource(R.string.translation_screen_title_fallback)
    val backDesc = stringResource(R.string.action_back)
    val copyAyatDesc = stringResource(R.string.translation_copy_ayat_desc)
    val ayatCopiedTemplate = stringResource(R.string.translation_ayat_copied_toast)
    val previousAyatDesc = stringResource(R.string.translation_navigate_previous_ayat_desc)
    val nextAyatDesc = stringResource(R.string.translation_navigate_next_ayat_desc)

    // Extract navigation capability from state
    val canNavigatePrevious = when (uiState) {
        is SingleAyatUiState.Success     -> uiState.canNavigatePrevious
        is SingleAyatUiState.Unavailable -> uiState.canNavigatePrevious
        else                             -> false
    }
    val canNavigateNext = when (uiState) {
        is SingleAyatUiState.Success     -> uiState.canNavigateNext
        is SingleAyatUiState.Unavailable -> uiState.canNavigateNext
        else                             -> false
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            // Top app bar with back button, title, navigation arrows, and copy
            TopAppBar(
                title = {
                    Text(
                        text = when (uiState) {
                            is SingleAyatUiState.Success -> "${uiState.arabicSuratName} ${uiState.ayat}"
                            is SingleAyatUiState.Unavailable -> "${uiState.arabicSuratName} ${uiState.ayat}"
                            else -> titleFallback
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = backDesc,
                        )
                    }
                },
                actions = {
                    // ← Left arrow: navigate to next ayat (Quran RTL convention)
                    IconButton(
                        onClick = onNavigateNext,
                        enabled = canNavigateNext,
                        modifier = Modifier.semantics { contentDescription = nextAyatDesc },
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChevronLeft,
                            contentDescription = null,
                        )
                    }
                    // → Right arrow: navigate to previous ayat (Quran RTL convention)
                    IconButton(
                        onClick = onNavigatePrevious,
                        enabled = canNavigatePrevious,
                        modifier = Modifier.semantics { contentDescription = previousAyatDesc },
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ChevronRight,
                            contentDescription = null,
                        )
                    }
                    // Copy button — only shown when translation is available
                    if (uiState is SingleAyatUiState.Success) {
                        IconButton(
                            onClick = {
                                val header = "${uiState.arabicSuratName} ${uiState.ayat}\n"
                                val arabic = uiState.arabicText?.let { "$it\n" } ?: ""
                                clipboardManager.setText(
                                    AnnotatedString("$header$arabic${uiState.translationText}")
                                )
                                toastState.show(
                                    ayatCopiedTemplate.format(uiState.arabicSuratName, uiState.ayat)
                                )
                            },
                            modifier = Modifier.semantics { contentDescription = copyAyatDesc },
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ContentCopy,
                                contentDescription = null,
                            )
                        }
                    }
                },
            )

            // Scrollable content area
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .weight(1f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = 24.dp, vertical = 24.dp)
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
                                    .height(200.dp),
                            ) {
                                val loadingDesc = stringResource(R.string.translation_loading_single_desc)
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .semantics { contentDescription = loadingDesc },
                                )
                            }
                        }

                        is SingleAyatUiState.Success -> {
                            // Arabic Uthmani text (right-to-left, shown before translation)
                            if (uiState.arabicText != null) {
                                Text(
                                    text = uiState.arabicText,
                                    style = MaterialTheme.typography.headlineSmall.copy(
                                        fontSize = arabicFontSize.sp,
                                        textDirection = TextDirection.Rtl,
                                        textAlign = TextAlign.Right
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            // Divider
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant,
                                modifier = Modifier.padding(vertical = 8.dp),
                            )

                            // Translation text (bodyMedium per design spec)
                            Text(
                                text = uiState.translationText,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontSize = translationFontSize.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface,
                                lineHeight = (translationFontSize + 4).sp,
                            )
                        }

                        is SingleAyatUiState.Unavailable -> {
                            // Inline unavailable message (Requirement 8.5)
                            Text(
                                text = stringResource(R.string.translation_unavailable),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        }

        CopyToast(state = toastState)
    }
}

/**
 * Inner content of the per-ayat translation sheet (legacy), extracted so it can be used in
 * Compose Previews and tested independently of the [ModalBottomSheet] scaffold.
 *
 * Requirements: 8.1, 8.2, 8.3, 8.5
 */
@Composable
internal fun SingleAyatSheetContent(
    uiState: SingleAyatUiState,
    arabicFontSize: Float = 18f,
    translationFontSize: Float = 14f,
    modifier: Modifier = Modifier,
) {
    val clipboardManager = LocalClipboardManager.current
    val toastState = rememberCopyToastState()

    Box(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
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
                    val loadingDesc = stringResource(R.string.translation_loading_single_desc)
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(48.dp)
                            .semantics { contentDescription = loadingDesc },
                    )
                }
            }

            is SingleAyatUiState.Success -> {
                // Header with copy icon (Req 8.3)
                val ayatCopiedTemplate = stringResource(R.string.translation_ayat_copied_toast)
                AyatHeader(
                    surat = uiState.surat,
                    arabicSuratName = uiState.arabicSuratName,
                    ayat = uiState.ayat,
                    page = uiState.page,
                    onCopy = {
                        val header = "${uiState.arabicSuratName} ${uiState.ayat}\n"
                        val arabic = uiState.arabicText?.let { "$it\n" } ?: ""
                        clipboardManager.setText(
                            AnnotatedString("$header$arabic${uiState.translationText}")
                        )
                        toastState.show(
                            ayatCopiedTemplate.format(uiState.arabicSuratName, uiState.ayat)
                        )
                    },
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
                    text = stringResource(R.string.translation_unavailable),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        } // Column
        CopyToast(state = toastState)
    } // Box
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
                val loadingDesc = stringResource(R.string.translation_loading_desc)
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { contentDescription = loadingDesc },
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
                    text = stringResource(R.string.translation_no_ayats_for_page, uiState.page),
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
 * The copy-all icon is rendered inside the first ayat row's header, aligned to the
 * right of the surat/ayat name — the same row the user sees at the top of the sheet.
 *
 * Requirements: 8.5, 8.6, 8.7
 */
@Composable
private fun PageTranslationList(
    items: List<PageAyatItem>,
    page: Int = 0,
    arabicFontSize: Float = 18f,
    translationFontSize: Float = 14f,
    modifier: Modifier = Modifier,
) {
    val clipboardManager = LocalClipboardManager.current
    val toastState = rememberCopyToastState()
    val translationUnavailableMsg = stringResource(R.string.translation_unavailable)
    val pageCopiedTemplate = stringResource(R.string.translation_page_copied_toast)

    val onCopyAll: () -> Unit = {
        val text = items.joinToString("\n\n") { item ->
            val header = "${item.arabicSuratName} ${item.ayat}"
            val arabic = item.arabicText?.let { "\n$it" } ?: ""
            val translation = item.translationText
                ?: translationUnavailableMsg
            "$header$arabic\n$translation"
        }
        clipboardManager.setText(AnnotatedString(text))
        if (page > 0) toastState.show(pageCopiedTemplate.format(page))
    }

    Box(modifier = modifier.fillMaxWidth()) {
        LazyColumn(
            modifier = Modifier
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
                    onCopyAll = if (item === items.firstOrNull()) onCopyAll else null,
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant,
                )
            }
        }
        CopyToast(state = toastState)
    }
}

/**
 * A single row in the per-page translation list.
 *
 * Shows:
 * - **Header** (Requirement 8.7): Arabic surat name and ayat number, with an optional
 *   copy-all [IconButton] on the right (only shown for the first row).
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
    onCopyAll: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Header row: surat+ayat name on the left, optional copy icon on the right
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "${item.arabicSuratName} ${item.ayat}",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (onCopyAll != null) {
                val copyAllDesc = stringResource(R.string.translation_copy_all_desc)
                IconButton(
                    onClick = onCopyAll,
                    modifier = Modifier.semantics { contentDescription = copyAllDesc },
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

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
                text = stringResource(R.string.translation_unavailable),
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
 * Renders the ayat reference as "{arabicSuratName} {ayat}" on the left, with an
 * optional copy [IconButton] aligned to the right. The copy icon copies the Arabic
 * text and translation to the clipboard when [onCopy] is provided.
 *
 * Requirement 8.3, 8.7
 */
@Composable
internal fun AyatHeader(
    surat: Int,
    arabicSuratName: String,
    ayat: Int,
    page: Int,
    onCopy: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "$arabicSuratName $ayat",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
        )
        if (onCopy != null) {
            val copyAyatDesc = stringResource(R.string.translation_copy_ayat_desc)
            IconButton(
                onClick = onCopy,
                modifier = Modifier.semantics { contentDescription = copyAyatDesc },
            ) {
                Icon(
                    imageVector = Icons.Outlined.ContentCopy,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * "Open page" button kept as a no-op stub; navigation is no longer exposed in the
 * single-ayat sheet. Retained here to avoid breaking any callers that were compiled
 * against the previous API surface.
 *
 * @suppress use direct navigation instead
 */
@Composable
internal fun OpenPageButton(
    page: Int,
    onOpenPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Intentionally empty — button removed from single-ayat sheet per design update.
}

// ── Full-screen Translation screen (for per-ayat view opened from Search) ─────

/**
 * A full-screen translation surface used when the per-ayat Translation_View is opened
 * from a Search result (Requirement 8.2) and there is enough content to merit a full
 * screen (e.g., long translations).
 *
 * Provides the same header (with copy icon), Arabic text, and translation as the
 * [SingleAyatTranslationSheet], but inside a scrollable full-screen [Surface] with a
 * back affordance.
 *
 * Requirements: 8.1, 8.2, 8.3, 8.5
 *
 * @param translationViewModel The [TranslationViewModel] driving this screen.
 * @param onOpenPage           Unused; kept for API compatibility.
 * @param onNavigateUp         Called when the reader presses the back arrow.
 */
@Composable
fun SingleAyatTranslationScreen(
    translationViewModel: TranslationViewModel,
    onOpenPage: (page: Int) -> Unit = {},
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
                )
            }
        }
    }
}
