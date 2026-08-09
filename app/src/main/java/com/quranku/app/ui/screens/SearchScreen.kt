package com.quranku.app.ui.screens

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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quranku.app.R
import com.quranku.app.viewmodel.SearchResultItem
import com.quranku.app.viewmodel.SearchUiState
import com.quranku.app.viewmodel.SearchViewModel

/**
 * Full-screen Search screen (Ayat_Search feature).
 *
 * Layout:
 * - A [SearchBar] is pinned at the top, auto-focused on entry with the keyboard up,
 *   accepting 1..200 characters (Requirement 6.1).
 * - Below the bar, one of four exclusive states is shown based on [SearchUiState]:
 *   - **Idle** (blank query, no prior search): a centered prompt
 *     "Search the Indonesian translation of any ayat."
 *   - **Whitespace query** (query is non-empty but blank): the search bar shows the
 *     helper "Enter some text to search." beneath the field (Requirement 6.7).
 *   - **Loading**: a centered progress indicator while the corpus loads/search runs.
 *   - **Results**: a scrollable list of up to 50 [SearchResultItem] rows ordered by surat
 *     then ayat; each row shows the Indonesian surat name + surat:ayat as primary,
 *     "Page {n}" as trailing, and a one-line snippet with the matched term emphasised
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

    // Capture delegated properties as locals to allow smart casts inside `when`.
    val query = uiState.query
    val queryError = uiState.queryError
    val isLoading = uiState.isLoading
    val results = uiState.results
    val truncated = uiState.truncated
    val noResults = uiState.noResults

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {

            // ── Pinned SearchBar ─────────────────────────────────────────────
            SearchField(
                query = query,
                queryError = queryError,
                onQueryChanged = searchViewModel::onQueryChanged,
                onSearch = { searchViewModel.submitSearch() },
                onBack = onNavigateUp,
            )

            // ── Content area ─────────────────────────────────────────────────
            when {
                isLoading -> SearchLoadingState()
                queryError != null -> SearchErrorState(message = queryError)
                noResults -> SearchNoResultsState(query = query)
                results.isNotEmpty() ->
                    SearchResultsList(
                        results = results,
                        truncated = truncated,
                        query = query,
                        onResultSelected = onResultSelected,
                    )
                else -> SearchIdleState()
            }
        }
    }
}

// ── SearchBar / SearchField ────────────────────────────────────────────────────

/**
 * The pinned search input at the top of the screen.
 *
 * Uses Material 3 [SearchBar] in a non-expanded (always-active) mode: the field is
 * full-width, auto-focused on composition, and immediately submits when the keyboard's
 * search/done action is invoked.
 *
 * The 200-character cap is enforced by [SearchViewModel.onQueryChanged]; the field
 * therefore never grows beyond that limit (Requirement 6.1).
 *
 * When [queryError] is non-null (empty/whitespace-only query rejected), the error
 * message is shown below the field (Requirement 6.7).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchField(
    query: String,
    queryError: String?,
    onQueryChanged: (String) -> Unit,
    onSearch: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focusRequester = remember { FocusRequester() }

    // Auto-focus the search field when this composable first enters composition
    // so the keyboard is up immediately (Requirement 6.1 — pinned, auto-focused).
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }

    Column(modifier = modifier.fillMaxWidth()) {
        SearchBar(
            inputField = {
                SearchBarDefaults.InputField(
                    query = query,
                    onQueryChange = onQueryChanged,
                    onSearch = { onSearch() },
                    expanded = false,
                    onExpandedChange = {},
                    placeholder = { Text(stringResource(R.string.search_placeholder)) },
                    leadingIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.search_navigate_up_desc),
                            )
                        }
                    },
                    trailingIcon = {
                        IconButton(
                            onClick = onSearch,
                            modifier = Modifier.semantics {
                                contentDescription = context.getString(R.string.search_submit_desc)
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Search,
                                contentDescription = null,
                            )
                        }
                    },
                    modifier = Modifier.focusRequester(focusRequester),
                )
            },
            expanded = false,
            onExpandedChange = {},
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) { /* no suggestions panel */ }

        // Inline error message for empty/whitespace query (Requirement 6.7)
        if (queryError != null) {
            val errorText = if (queryError == SearchUiState.MSG_ENTER_TEXT) {
                context.getString(R.string.search_msg_enter_text)
            } else {
                queryError
            }
            Text(
                text = errorText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
        }
    }
}

// ── State composables ─────────────────────────────────────────────────────────

/**
 * Centered idle prompt shown before the reader has submitted any search.
 * Design: "a gentle prompt — 'Search the Indonesian translation of any ayat.'"
 */
@Composable
private fun SearchIdleState(modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.fillMaxSize(),
    ) {
        Text(
            text = stringResource(R.string.search_idle_state),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    val context = LocalContext.current
    val errorText = if (message == SearchUiState.MSG_ENTER_TEXT) {
        context.getString(R.string.search_msg_enter_text)
    } else {
        message
    }
    
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.fillMaxSize(),
    ) {
        Text(
            text = errorText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        modifier = modifier.fillMaxSize(),
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(48.dp),
            color = MaterialTheme.colorScheme.primary,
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
        modifier = modifier.fillMaxSize(),
    ) {
        Text(
            text = stringResource(R.string.search_msg_no_results, query),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp),
    ) {
        items(items = results, key = { "${it.surat}:${it.ayat}" }) { match ->
            SearchResultRow(
                match = match,
                query = query,
                onClick = { onResultSelected(match.surat, match.ayat, match.page) },
            )
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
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
 * Supporting text: one-line snippet with the matched term **emphasised in bold**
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
                text = "${match.indonesianSuratName} \u00B7 ${match.surat}:${match.ayat}",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            SnippetText(
                snippet = match.snippet,
                query = query,
            )
        },
        trailingContent = {
            Text(
                text = stringResource(R.string.search_page_label, match.page),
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
 * Builds a one-line snippet of the translation text with the matched [query] term
 * rendered in **bold** to visually emphasise the hit (Requirement 6.2).
 *
 * The snippet is limited to a single line with ellipsis so the results list stays
 * compact and scannable regardless of translation length.
 *
 * The emphasis is done via [SpanStyle] bold weight — a colour-only emphasis would fail
 * WCAG contrast requirements without also changing weight or decoration.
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
            val lowerSnippet = snippet.lowercase()
            val lowerQuery = query.lowercase()
            var currentIndex = 0

            while (currentIndex < snippet.length) {
                val matchStart = lowerSnippet.indexOf(lowerQuery, currentIndex)
                if (matchStart == -1) {
                    // No more matches — append the remainder as normal text
                    append(snippet.substring(currentIndex))
                    break
                }
                val matchEnd = matchStart + query.length

                // Append text before the match in normal style
                if (matchStart > currentIndex) {
                    append(snippet.substring(currentIndex, matchStart))
                }

                // Append the matched term in bold (emphasis without relying on colour alone)
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(snippet.substring(matchStart, matchEnd))
                }

                currentIndex = matchEnd
            }
        }
    }

    Text(
        text = annotated,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.search_msg_truncated),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
