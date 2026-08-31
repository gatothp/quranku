package com.quranku.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quranku.app.domain.model.SuratJuzListItem
import com.quranku.app.viewmodel.NavigationViewModel

/**
 * Full-screen Surat & Juz browser screen.
 *
 * Renders a single [LazyColumn] with sticky juz section headers and surat rows,
 * driven by [NavigationViewModel.uiState]'s browse list. The list is pre-ordered by
 * the repository — 30 [SuratJuzListItem.JuzHeader] entries interleaved with 114
 * [SuratJuzListItem.SuratRow] entries — so no grouping logic is needed here.
 *
 * **Juz header row** (stickyHeader):
 * - Shows "Juz' {n}" on the leading side.
 * - Shows the juz's first page number on the trailing side.
 * - Uses a surfaceVariant tonal background so the header visually separates sections.
 *
 * **Surat row**:
 * - Leading: surat number badge (circular).
 * - Primary text: surat transliterated name.
 * - Trailing: surat's starting page number.
 * - Does NOT show Makki/Madani revelation type or verse/ayat count (Requirement 4.2).
 *
 * **Selection behaviour**:
 * - Selecting a surat row calls [NavigationViewModel.onSuratSelected] → navigates to the
 *   surat's first-ayat page (Requirement 4.4).
 * - Selecting a juz header calls [NavigationViewModel.onJuzSelected] → navigates to the
 *   juz's first page (Requirement 4.5).
 * - After navigation [onNavigated] is invoked so the host can dismiss this screen.
 *
 * Requirements: 4.1, 4.2, 4.3, 4.4, 4.5
 */
@Composable
fun SuratJuzScreen(
    navigationViewModel: NavigationViewModel,
    onNavigated: () -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by navigationViewModel.uiState.collectAsStateWithLifecycle()

    // Observe the one-shot navigateToPage event and close the screen when it fires.
    val navigateToPage = uiState.navigateToPage
    if (navigateToPage != null) {
        navigationViewModel.consumeNavigation()
        onNavigated()
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        SuratJuzList(
            items = uiState.browseUiState.items,
            onSuratSelected = { suratNumber ->
                navigationViewModel.onSuratSelected(suratNumber)
            },
            onJuzSelected = { juzNumber ->
                navigationViewModel.onJuzSelected(juzNumber)
            }
        )
    }
}

/**
 * The single [LazyColumn] that renders the interleaved juz headers + surat rows.
 *
 * Each [SuratJuzListItem.JuzHeader] is rendered as a [stickyHeader] so it stays visible
 * while the reader scrolls through the surat rows beneath it.
 *
 * Requirements: 4.1, 4.2, 4.3, 4.4, 4.5
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SuratJuzList(
    items: List<SuratJuzListItem>,
    onSuratSelected: (Int) -> Unit,
    onJuzSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(modifier = modifier.fillMaxSize()) {
        items.forEach { item ->
            when (item) {
                is SuratJuzListItem.JuzHeader -> {
                    stickyHeader(key = "juz-${item.juzNumber}") {
                        JuzHeaderRow(
                            juzNumber = item.juzNumber,
                            firstPage = item.firstPage,
                            onClick = { onJuzSelected(item.juzNumber) }
                        )
                    }
                }

                is SuratJuzListItem.SuratRow -> {
                    item(key = "surat-${item.number}") {
                        SuratRowItem(
                            number = item.number,
                            name = item.name,
                            startPage = item.startPage,
                            onClick = { onSuratSelected(item.number) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Sticky juz section header row.
 *
 * Displays "Juz' {n}" on the left and the juz's first page number on the right,
 * on a surfaceVariant tonal background that visually anchors the section.
 *
 * Tapping the header navigates to the juz's first page (Requirement 4.5).
 *
 * Requirement 4.3
 */
@Composable
private fun JuzHeaderRow(
    juzNumber: Int,
    firstPage: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Juz\u2019 $juzNumber",   // "Juz' N" using the right single quotation mark
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "Page $firstPage",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Individual surat row.
 *
 * Displays:
 * - **Leading**: a circular surat-number badge with the primary colour.
 * - **Headline**: the surat's transliterated name.
 * - **Trailing**: the surat's starting page number.
 *
 * Does NOT show Makki/Madani revelation type or verse/ayat count (Requirement 4.2).
 *
 * Tapping the row navigates to the surat's first-ayat page (Requirement 4.4).
 *
 * Requirement 4.2
 */
@Composable
private fun SuratRowItem(
    number: Int,
    name: String,
    startPage: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ListItem(
        headlineContent = {
            Text(
                text = name,
                style = MaterialTheme.typography.titleMedium
            )
        },
        leadingContent = {
            SuratNumberBadge(number = number)
        },
        trailingContent = {
            Text(
                text = startPage.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
    )
}

/**
 * Circular badge showing the surat [number].
 *
 * Uses the primary colour fill with on-primary text so it stands out as a leading
 * identifier consistent with the design's "leading surat number badge" spec.
 */
@Composable
private fun SuratNumberBadge(
    number: Int,
    modifier: Modifier = Modifier
) {
    // Green color matching Help/Settings/Bookmarks screens
    val greenColor = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        androidx.compose.ui.graphics.Color(0xFF1B5E20) // Dark Green for light mode
    } else {
        androidx.compose.ui.graphics.Color(0xFF81C784) // Light Green for dark mode
    }
    
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(greenColor.copy(alpha = 0.15f))
    ) {
        Text(
            text = number.toString(),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = greenColor,
            textAlign = TextAlign.Center
        )
    }
}
