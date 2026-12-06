package com.quranku.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quranku.app.R
import com.quranku.app.data.VoiceSearchController
import com.quranku.app.viewmodel.SearchResultItem
import com.quranku.app.viewmodel.SearchUiState
import com.quranku.app.viewmodel.SearchViewModel
import com.quranku.app.viewmodel.VoiceSearchState

/**
 * Full-screen Search screen (Ayat_Search feature).
 *
 * Layout:
 * - A [SearchBar] is pinned at the top, auto-focused on entry with the keyboard up,
 *   accepting 1..200 characters (Requirement 6.1).
 * - A microphone icon in the search bar trailing area lets the user dictate an
 *   Indonesian (`id-ID`) query instead of typing (Design: 09-search-by-audio.md).
 * - Below the bar, one of four exclusive states is shown based on [SearchUiState]:
 *   - **Idle** (blank query, no prior search): a centered prompt
 *     "Search the Indonesian translation of any ayat."
 *   - **Whitespace query** (query is non-empty but blank): the search bar shows the
 *     helper "Enter some text to search." beneath the field (Requirement 6.7).
 *   - **Loading**: a centered progress indicator while the corpus loads/search runs.
 *   - **Results**: a scrollable list of up to 50 [SearchResultItem] rows ordered by surat
 *     then ayat; each row shows the Indonesian surat name + surat:ayat as primary,
 *     "Page {n}" as trailing, and a one-line snippet with matched terms emphasised
 *     (Requirements 6.2, 6.3). When [SearchUiState.truncated] is true, a footer row
 *     "Showing first 50 of many matches — refine your search." is appended
 *     (Requirement 6.4).
 *   - **No results**: centered "No ayat matched '{query}'. Try different words."
 *     (Requirement 6.5).
 * - Selecting a result calls [onResultSelected] with the surat, ayat, and page numbers
 *   so the host can open the Translation view and/or navigate to the page
 *   (Requirement 6.6).
 *
 * Requirements: 6.1, 6.2, 6.3, 6.4, 6.5, 6.6, 6.7
 * Design: files/designs/09-search-by-audio.md
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    searchViewModel: SearchViewModel,
    /** Called with (surat, ayat, page) when the reader taps a result (Requirement 6.6). */
    onResultSelected: (surat: Int, ayat: Int, page: Int) -> Unit,
    /** Called when the reader presses the back arrow to dismiss this screen. */
    onNavigateUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by searchViewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // ── Voice search controller ───────────────────────────────────────────────
    val voiceController = remember { VoiceSearchController(context) }

    // Release recognizer when this screen leaves composition (back navigation,
    // Activity recreation, etc.) — design §5.4.
    DisposableEffect(Unit) {
        onDispose { voiceController.release() }
    }

    // If the Activity is recreated (non-listed config change), the ViewModel may
    // still hold a stale Listening/Processing state while the controller is new.
    // Reset to Idle to prevent a "stuck" listening indicator.
    LaunchedEffect(Unit) {
        searchViewModel.onVoiceStateChanged(VoiceSearchState.Idle)
    }

    val isVoiceAvailable = remember { voiceController.isAvailable() }

    // Runtime RECORD_AUDIO permission launcher — requested only on mic tap (design §5.3).
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            val voiceLocale = VoiceSearchController.localeForTranslationLanguage(
                uiState.translationLanguage
            )
            voiceController.startListening(
                locale         = voiceLocale,
                onStateChanged = searchViewModel::onVoiceStateChanged,
                onResult       = searchViewModel::onVoiceResult,
            )
        } else {
            searchViewModel.onVoiceStateChanged(
                VoiceSearchState.Error(VoiceSearchController.ERROR_PERMISSION)
            )
        }
    }

    // Handles a mic button tap from [SearchField]. Logic depends on current voice state:
    //   Idle / Error   → start (or retry) a recognition session
    //   Listening / Processing → cancel the active session
    fun handleMicTap() {
        when (uiState.voiceSearchState) {
            is VoiceSearchState.Listening,
            is VoiceSearchState.Processing -> {
                voiceController.cancel()
                searchViewModel.onVoiceStateChanged(VoiceSearchState.Idle)
            }
            else -> {
                // Start listening — request permission if needed.
                val voiceLocale = VoiceSearchController.localeForTranslationLanguage(
                    uiState.translationLanguage
                )
                val hasPermission = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (hasPermission) {
                    voiceController.startListening(
                        locale         = voiceLocale,
                        onStateChanged = searchViewModel::onVoiceStateChanged,
                        onResult       = searchViewModel::onVoiceResult,
                    )
                } else {
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    // Capture delegated properties as locals to allow smart casts inside `when`.
    val query        = uiState.query
    val queryError   = uiState.queryError
    val isLoading    = uiState.isLoading
    val results      = uiState.results
    val truncated    = uiState.truncated
    val noResults    = uiState.noResults
    val voiceState   = uiState.voiceSearchState

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {

            // ── Pinned SearchBar ─────────────────────────────────────────────
            SearchField(
                query             = query,
                queryError        = queryError,
                voiceSearchState  = voiceState,
                isVoiceAvailable  = isVoiceAvailable,
                translationLanguage = uiState.translationLanguage,
                onQueryChanged    = searchViewModel::onQueryChanged,
                onSearch          = { searchViewModel.submitSearch() },
                onBack            = onNavigateUp,
                onVoiceMicTap     = ::handleMicTap,
            )

            // ── Content area ─────────────────────────────────────────────────
            when {
                isLoading -> SearchLoadingState()
                queryError != null && voiceState is VoiceSearchState.Idle ->
                    SearchErrorState(message = queryError)
                noResults -> SearchNoResultsState(query = query)
                results.isNotEmpty() ->
                    SearchResultsList(
                        results          = results,
                        truncated        = truncated,
                        query            = query,
                        onResultSelected = onResultSelected,
                    )
                else -> SearchIdleState(translationLanguage = uiState.translationLanguage)
            }
        }
    }
}

// ── SearchBar / SearchField ────────────────────────────────────────────────────

/**
 * The pinned search input at the top of the screen.
 *
 * Uses Material 3 [SearchBar] in a non-expanded (always-active) mode. The field is
 * full-width, auto-focused on composition, and immediately submits when the keyboard's
 * search/done action is invoked.
 *
 * The trailing area contains two icon buttons:
 * - **Microphone** — starts/cancels Indonesian voice recognition (shown when
 *   [isVoiceAvailable] is true). Icon and color reflect [voiceSearchState].
 * - **Search** — submits the current query.
 *
 * A single status line below the bar shows voice state ("Mendengarkan…", errors) or
 * the text-search query error, whichever is relevant. Voice status takes precedence
 * over the query error while voice is active.
 *
 * Design: files/designs/09-search-by-audio.md §4.1, §4.2
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchField(
    query: String,
    queryError: String?,
    voiceSearchState: VoiceSearchState,
    isVoiceAvailable: Boolean,
    translationLanguage: String,
    onQueryChanged: (String) -> Unit,
    onSearch: () -> Unit,
    onBack: () -> Unit,
    onVoiceMicTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context      = LocalContext.current
    val focusRequester = remember { FocusRequester() }

    // Auto-focus the search field when this composable first enters composition
    // so the keyboard is up immediately (Requirement 6.1 — pinned, auto-focused).
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    val isEnglish = translationLanguage == "en"

    // ── Determine status text shown below the search bar ─────────────────────
    // Voice status takes priority over the text query error while voice is active.
    val voiceStatusText: String? = when (voiceSearchState) {
        is VoiceSearchState.Listening  -> context.getString(
            if (isEnglish) R.string.voice_search_listening_en else R.string.voice_search_listening
        )
        is VoiceSearchState.Processing -> context.getString(
            if (isEnglish) R.string.voice_search_processing_en else R.string.voice_search_processing
        )
        is VoiceSearchState.Error      -> resolveVoiceError(context, voiceSearchState.message, isEnglish)
        is VoiceSearchState.Idle       -> null
    }
    val queryErrorText: String? = queryError?.let {
        if (it == SearchUiState.MSG_ENTER_TEXT) context.getString(R.string.search_msg_enter_text)
        else it
    }
    val statusText: String?  = voiceStatusText ?: queryErrorText
    val statusIsError: Boolean = voiceStatusText == null && queryErrorText != null
            || voiceSearchState is VoiceSearchState.Error

    // ── Voice mic icon and color ──────────────────────────────────────────────
    val micIsActive = voiceSearchState is VoiceSearchState.Listening
            || voiceSearchState is VoiceSearchState.Processing
    val micIcon        = if (micIsActive) Icons.Filled.Mic else Icons.Outlined.Mic
    val micTint        = if (micIsActive) MaterialTheme.colorScheme.primary
                         else            MaterialTheme.colorScheme.onSurfaceVariant
    val micDesc        = stringResource(R.string.voice_search_mic_desc)

    Column(modifier = modifier.fillMaxWidth()) {
        SearchBar(
            inputField = {
                SearchBarDefaults.InputField(
                    query         = query,
                    onQueryChange = onQueryChanged,
                    onSearch      = { onSearch() },
                    expanded      = false,
                    onExpandedChange = {},
                    placeholder   = { Text(stringResource(R.string.search_placeholder)) },
                    leadingIcon   = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector        = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.search_navigate_up_desc),
                            )
                        }
                    },
                    trailingIcon  = {
                        Row {
                            // Microphone button (only when recognition is available)
                            if (isVoiceAvailable) {
                                IconButton(
                                    onClick  = onVoiceMicTap,
                                    modifier = Modifier.semantics {
                                        contentDescription = micDesc
                                    },
                                ) {
                                    Icon(
                                        imageVector        = micIcon,
                                        contentDescription = null,
                                        tint               = micTint,
                                    )
                                }
                            }
                            // Search/submit button
                            IconButton(
                                onClick  = onSearch,
                                modifier = Modifier.semantics {
                                    contentDescription = context.getString(R.string.search_submit_desc)
                                },
                            ) {
                                Icon(
                                    imageVector        = Icons.Outlined.Search,
                                    contentDescription = null,
                                )
                            }
                        }
                    },
                    modifier = Modifier.focusRequester(focusRequester),
                )
            },
            expanded         = false,
            onExpandedChange = {},
            modifier         = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) { /* no suggestions panel */ }

        // Status line: voice state or query error (Requirement 6.7 / design §4.2)
        if (statusText != null) {
            Text(
                text     = statusText,
                style    = MaterialTheme.typography.bodySmall,
                color    = if (statusIsError) MaterialTheme.colorScheme.error
                           else               MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
        }
    }
}

// ── Voice error resolution ────────────────────────────────────────────────────

/**
 * Maps a [VoiceSearchController] error-key constant to a user-facing string in the
 * language matching the active translation ([isEnglish]).
 *
 * Design: files/designs/09-search-by-audio.md §4.2, §8
 */
private fun resolveVoiceError(
    context: android.content.Context,
    key: String,
    isEnglish: Boolean = false,
): String {
    return if (isEnglish) {
        when (key) {
            VoiceSearchController.ERROR_NO_MATCH   -> context.getString(R.string.voice_search_error_no_match_en)
            VoiceSearchController.ERROR_NETWORK    -> context.getString(R.string.voice_search_error_network_en)
            VoiceSearchController.ERROR_PERMISSION -> context.getString(R.string.voice_search_error_permission_en)
            VoiceSearchController.ERROR_LANGUAGE   -> context.getString(R.string.voice_search_error_language_en)
            VoiceSearchController.ERROR_BUSY       -> context.getString(R.string.voice_search_error_busy_en)
            else                                   -> context.getString(R.string.voice_search_error_generic_en)
        }
    } else {
        when (key) {
            VoiceSearchController.ERROR_NO_MATCH   -> context.getString(R.string.voice_search_error_no_match)
            VoiceSearchController.ERROR_NETWORK    -> context.getString(R.string.voice_search_error_network)
            VoiceSearchController.ERROR_PERMISSION -> context.getString(R.string.voice_search_error_permission)
            VoiceSearchController.ERROR_LANGUAGE   -> context.getString(R.string.voice_search_error_language)
            VoiceSearchController.ERROR_BUSY       -> context.getString(R.string.voice_search_error_busy)
            else                                   -> context.getString(R.string.voice_search_error_generic)
        }
    }
}

// ── State composables ─────────────────────────────────────────────────────────

/**
 * Centered idle prompt shown before the reader has submitted any search.
 * Text is language-aware: shows the active translation language so the prompt
 * is never incorrect when switching between Indonesian and English translations.
 */
@Composable
private fun SearchIdleState(
    translationLanguage: String,
    modifier: Modifier = Modifier,
) {
    val idleText = when (translationLanguage) {
        "en" -> stringResource(R.string.search_idle_state_en)
        else -> stringResource(R.string.search_idle_state)
    }
    Box(
        contentAlignment = Alignment.Center,
        modifier         = modifier.fillMaxSize(),
    ) {
        Text(
            text     = idleText,
            style    = MaterialTheme.typography.bodyMedium,
            color    = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 32.dp),
        )
    }
}

/**
 * Centered error state shown in the body area when the query is rejected.
 * The same message is also shown inline below the search field by [SearchField].
 */
@Composable
private fun SearchErrorState(
    message: String,
    modifier: Modifier = Modifier,
) {
    val context   = LocalContext.current
    val errorText = if (message == SearchUiState.MSG_ENTER_TEXT) {
        context.getString(R.string.search_msg_enter_text)
    } else {
        message
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier         = modifier.fillMaxSize(),
    ) {
        Text(
            text     = errorText,
            style    = MaterialTheme.typography.bodyMedium,
            color    = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 32.dp),
        )
    }
}

/**
 * Centered loading indicator shown while the corpus is loading or search is running.
 */
@Composable
private fun SearchLoadingState(modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier         = modifier.fillMaxSize(),
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(48.dp),
            color    = MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * Centered no-results message (Requirement 6.5).
 *
 * Format: "No ayat matched "{query}". Try different words."
 */
@Composable
private fun SearchNoResultsState(
    query: String,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier         = modifier.fillMaxSize(),
    ) {
        Text(
            text     = stringResource(R.string.search_msg_no_results, query),
            style    = MaterialTheme.typography.bodyMedium,
            color    = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 32.dp),
        )
    }
}

// ── Results list ──────────────────────────────────────────────────────────────

/**
 * Scrollable list of up to 50 search results (Requirements 6.2, 6.3).
 *
 * Each row is a [SearchResultRow]. When [truncated] is true, a footer row is appended
 * with the truncation message (Requirement 6.4).
 *
 * The list is ordered by surat then ayat (enforced by the ViewModel / search function).
 */
@Composable
private fun SearchResultsList(
    results: List<SearchResultItem>,
    truncated: Boolean,
    query: String,
    onResultSelected: (surat: Int, ayat: Int, page: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        modifier        = modifier.fillMaxSize(),
        contentPadding  = PaddingValues(bottom = 16.dp),
    ) {
        items(items = results, key = { "${it.surat}:${it.ayat}" }) { match ->
            SearchResultRow(
                match   = match,
                query   = query,
                onClick = { onResultSelected(match.surat, match.ayat, match.page) },
            )
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color    = MaterialTheme.colorScheme.outlineVariant,
            )
        }

        // Truncation footer (Requirement 6.4)
        if (truncated) {
            item(key = "truncation-footer") {
                TruncationFooter()
            }
        }
    }
}

/**
 * A single search result row (Requirement 6.2).
 *
 * Primary text   : "{IndonesianSuratName} · {surat}:{ayat}"  (e.g. "Al-Baqarah · 2:255")
 * Trailing text  : "Page {n}"
 * Supporting text: one-line snippet with each matched word **emphasised in bold**
 *
 * Tapping the row calls [onClick] which routes to [onResultSelected] in the parent
 * (Requirement 6.6).
 *
 * Requirements: 6.2, 6.6
 */
@Composable
private fun SearchResultRow(
    match: SearchResultItem,
    query: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ListItem(
        headlineContent = {
            // Primary: "{IndonesianSuratName} · {surat}:{ayat}"
            Text(
                text     = "${match.indonesianSuratName} \u00B7 ${match.surat}:${match.ayat}",
                style    = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            SnippetText(
                snippet = match.snippet,
                query   = query,
            )
        },
        trailingContent = {
            Text(
                text  = stringResource(R.string.search_page_label, match.page),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription =
                    "${match.indonesianSuratName}, ayat ${match.surat}:${match.ayat}, page ${match.page}"
            },
    )
}

/**
 * Builds a one-line snippet of the translation text with each word from [query] rendered
 * in **bold** to visually emphasise every hit (Requirement 6.2).
 *
 * Since the search engine matches each word independently (AND semantics), words are
 * highlighted individually wherever they appear in the snippet rather than as a phrase.
 * Overlapping or adjacent highlight ranges are merged before rendering.
 *
 * The snippet is limited to a single line with ellipsis so the results list stays
 * compact and scannable regardless of translation length.
 */
@Composable
private fun SnippetText(
    snippet: String,
    query: String,
    modifier: Modifier = Modifier,
) {
    val annotated = buildAnnotatedString {
        if (query.isBlank()) {
            append(snippet)
        } else {
            val words       = query.lowercase().trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            val lowerSnippet = snippet.lowercase()

            // Collect all (startInclusive, endExclusive) ranges to bold.
            val boldRanges = mutableListOf<Pair<Int, Int>>()
            for (word in words) {
                var searchFrom = 0
                while (searchFrom < snippet.length) {
                    val matchStart = lowerSnippet.indexOf(word, searchFrom)
                    if (matchStart == -1) break
                    boldRanges.add(matchStart to matchStart + word.length)
                    searchFrom = matchStart + word.length
                }
            }
            boldRanges.sortBy { it.first }

            // Merge overlapping / adjacent ranges so we don't split spans unnecessarily.
            val merged = mutableListOf<Pair<Int, Int>>()
            for ((start, end) in boldRanges) {
                if (merged.isEmpty() || merged.last().second < start) {
                    merged.add(start to end)
                } else {
                    val last = merged.removeLast()
                    merged.add(last.first to maxOf(last.second, end))
                }
            }

            // Build the annotated string: normal text + bold spans.
            var cursor = 0
            for ((start, end) in merged) {
                if (start > cursor) append(snippet.substring(cursor, start))
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(snippet.substring(start, end))
                }
                cursor = end
            }
            if (cursor < snippet.length) append(snippet.substring(cursor))
        }
    }

    Text(
        text     = annotated,
        style    = MaterialTheme.typography.bodyMedium,
        color    = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * Footer shown at the bottom of the results list when more than 50 matches exist
 * (Requirement 6.4).
 *
 * Text: "Showing first 50 of many matches — refine your search."
 */
@Composable
private fun TruncationFooter(modifier: Modifier = Modifier) {
    Row(
        modifier            = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text  = stringResource(R.string.search_msg_truncated),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
