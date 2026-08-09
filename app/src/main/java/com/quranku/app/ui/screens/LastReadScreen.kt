package com.quranku.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.quranku.app.R
import com.quranku.app.domain.model.LastReadEntry
import com.quranku.app.viewmodel.LastReadViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ── Top-level screen composable ───────────────────────────────────────────────

/**
 * Screen showing the list of recently visited Quran pages.
 *
 * Rows alternate between the theme's surface colour (white in light mode, dark surface
 * in dark mode) and a subtly tinted surfaceVariant, creating a clean banded look.
 *
 * @param viewModel        The [LastReadViewModel] managing state.
 * @param pageInfoProvider Resolves a page number to [PageInfo] (surah name + ayah range).
 * @param onNavigate       Called with the selected page number to open the reader.
 * @param onDismiss        Called when the user navigates back.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LastReadScreen(
    viewModel: LastReadViewModel,
    pageInfoProvider: (Int) -> PageInfo?,
    onNavigate: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val uiState by viewModel.uiState.collectAsState()
    val navigateToPage by viewModel.navigateToPage.collectAsState()

    // Consume one-shot navigation event
    LaunchedEffect(navigateToPage) {
        navigateToPage?.let { page ->
            viewModel.onNavigationHandled()
            onNavigate(page)
        }
    }

    // Alternating band colours — surface (white/dark) and surfaceVariant at low opacity
    val bandEven = MaterialTheme.colorScheme.surface
    val bandOdd  = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.last_read_title)) },
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Filled.History,
                            contentDescription = stringResource(R.string.last_read_close_desc)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        when {
            uiState.isLoading -> { /* nothing — avoids flicker on first load */ }

            uiState.isEmpty -> {
                LastReadEmptyState(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = 32.dp)
                )
            }

            else -> {
                LazyColumn(
                    contentPadding = innerPadding,
                    modifier = Modifier.fillMaxSize()
                ) {
                    itemsIndexed(
                        items = uiState.entries,
                        key = { _, entry -> entry.id }
                    ) { index, entry ->
                        LastReadRow(
                            entry = entry,
                            bandColor = if (index % 2 == 0) bandOdd else bandEven,
                            pageInfoProvider = pageInfoProvider,
                            onClick = { viewModel.navigateTo(entry) }
                        )
                    }
                }
            }
        }
    }
}

// ── Individual row ────────────────────────────────────────────────────────────

/**
 * A single row displaying a [LastReadEntry] with an alternating band background.
 *
 * The [bandColor] is supplied by the parent so the alternation logic lives in one place.
 */
@Composable
private fun LastReadRow(
    entry: LastReadEntry,
    bandColor: Color,
    pageInfoProvider: (Int) -> PageInfo?,
    onClick: () -> Unit,
) {
    val pageInfo = pageInfoProvider(entry.pageNumber)
    val headline = if (pageInfo != null) {
        "${pageInfo.surahName} ${pageInfo.ayahRange}"
    } else {
        stringResource(R.string.last_read_page_fallback, entry.pageNumber)
    }
    val subtext = stringResource(R.string.last_read_page_fallback, entry.pageNumber) + " · ${formatTimestamp(entry.timestamp)}"

    ListItem(
        headlineContent = {
            Text(
                text = headline,
                style = MaterialTheme.typography.bodyLarge,
            )
        },
        supportingContent = {
            Text(
                text = subtext,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Icon(
                imageVector = Icons.Outlined.History,
                contentDescription = stringResource(R.string.last_read_page_desc, entry.pageNumber),
                tint = MaterialTheme.colorScheme.primary
            )
        },
        colors = ListItemDefaults.colors(containerColor = bandColor),
        modifier = Modifier.clickable { onClick() }
    )
}

// ── Empty state ───────────────────────────────────────────────────────────────

@Composable
private fun LastReadEmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.Outlined.History,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.last_read_empty_state),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

// ── Timestamp formatter ───────────────────────────────────────────────────────

@Composable
private fun formatTimestamp(timestamp: Long): String {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    val diffMs = now - timestamp
    val diffMinutes = diffMs / (60 * 1000)
    val diffHours = diffMs / (60 * 60 * 1000)
    val diffDays = diffMs / (24 * 60 * 60 * 1000)

    return when {
        diffMinutes < 1  -> context.getString(R.string.last_read_time_just_now)
        diffMinutes < 60 -> context.getString(R.string.last_read_time_minutes, diffMinutes)
        diffHours < 24   -> context.getString(R.string.last_read_time_hours, diffHours)
        diffDays < 7     -> context.getString(R.string.last_read_time_days, diffDays)
        else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(timestamp))
    }
}
