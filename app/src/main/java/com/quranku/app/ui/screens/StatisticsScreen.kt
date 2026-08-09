package com.quranku.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.quranku.app.R
import com.quranku.app.viewmodel.StatisticsUiState
import com.quranku.app.viewmodel.StatisticsViewModel

/**
 * Statistics bottom sheet composable.
 *
 * A [ModalBottomSheet] titled **"Reading statistics"**, opened from the Statistics
 * overflow entry in the top app bar. It displays three labelled stat cards — **Today**,
 * **This week**, and **This month** — bound to [StatisticsUiState].
 *
 * **Zero state** (Requirement 12.5):
 * - Each period card displays **0** when no [ReadingEvent]s fall in that period.
 * - When all three are 0, an additional hint is shown:
 *   *"No reading recorded yet. Advance your tilawah bookmark as you read to
 *   start tracking progress."*
 *
 * Requirements: 12.1, 12.5
 *
 * @param viewModel       The [StatisticsViewModel] that owns the stats state.
 * @param onDismissRequest Called when the sheet should close (back gesture, scrim tap).
 * @param sheetState      Optional externally-managed [SheetState]; defaults to a new one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatisticsSheet(
    viewModel: StatisticsViewModel,
    onDismissRequest: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    val uiState by viewModel.uiState.collectAsState()

    // Load the latest stats every time this sheet is opened (Requirement 12.1).
    LaunchedEffect(Unit) {
        viewModel.loadStats()
    }

    ModalBottomSheet(
        onDismissRequest = {
            viewModel.clearStats()
            onDismissRequest()
        },
        sheetState = sheetState,
    ) {
        StatisticsSheetContent(
            uiState = uiState,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
        )
    }
}

/**
 * Stateless inner content of the statistics sheet.
 *
 * Extracted as a separate composable so it can be rendered in Compose Previews and
 * unit/snapshot tests without the [ModalBottomSheet] scaffold.
 *
 * Layout:
 * 1. Title row — "Reading statistics"
 * 2. Three [StatCard]s side-by-side — Today, This week, This month
 * 3. (When all three are 0) Zero-state hint text
 *
 * Requirements: 12.1, 12.5
 */
@Composable
internal fun StatisticsSheetContent(
    uiState: StatisticsUiState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .padding(horizontal = 24.dp)
            .padding(top = 8.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ── Title ─────────────────────────────────────────────────────────────
        Text(
            text  = stringResource(R.string.statistics_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(bottom = 4.dp)
        )

        // ── Three stat cards ──────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Today — daily pages-read total (Requirement 12.2)
            val todayDesc = stringResource(R.string.statistics_today_desc, uiState.daily)
            StatCard(
                label = stringResource(R.string.statistics_today),
                value = uiState.daily,
                contentDesc = todayDesc,
                modifier = Modifier.weight(1f)
            )

            // This week — weekly pages-read total (Requirement 12.3)
            val weekDesc = stringResource(R.string.statistics_week_desc, uiState.weekly)
            StatCard(
                label = stringResource(R.string.statistics_week),
                value = uiState.weekly,
                contentDesc = weekDesc,
                modifier = Modifier.weight(1f)
            )

            // This month — monthly pages-read total (Requirement 12.4)
            val monthDesc = stringResource(R.string.statistics_month_desc, uiState.monthly)
            StatCard(
                label = stringResource(R.string.statistics_month),
                value = uiState.monthly,
                contentDesc = monthDesc,
                modifier = Modifier.weight(1f)
            )
        }

        // ── Zero-state hint ───────────────────────────────────────────────────
        // Shown only when all three period totals are 0 (Requirement 12.5).
        if (uiState.allZero) {
            Spacer(modifier = Modifier.height(4.dp))

            Icon(
                imageVector = Icons.Outlined.BarChart,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier
                    .size(40.dp)
                    .align(Alignment.CenterHorizontally)
            )

            val emptyStateText = stringResource(R.string.statistics_empty_state)
            Text(
                text = emptyStateText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics {
                        contentDescription = emptyStateText
                    }
            )
        }
    }
}

/**
 * A single statistics card showing a labelled numeric value.
 *
 * Displays the [label] (e.g. "Today") in [MaterialTheme.typography.labelMedium]
 * and the [value] in [MaterialTheme.typography.headlineMedium] to make the number
 * prominent and easy to scan at a glance.
 *
 * When [value] is 0 the card renders the same way — "0" — as required by
 * Requirement 12.5 (zero-state per period).
 *
 * @param label Human-readable period label ("Today", "This week", "This month").
 * @param value Pages-read total for the period; 0 when no events recorded.
 *
 * Requirements: 12.1, 12.5
 */
@Composable
private fun StatCard(
    label: String,
    value: Int,
    contentDesc: String,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.semantics {
            contentDescription = contentDesc
        },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
        shape = MaterialTheme.shapes.medium,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp, horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Numeric value — large and prominent
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            // Period label
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
            )
        }
    }
}
