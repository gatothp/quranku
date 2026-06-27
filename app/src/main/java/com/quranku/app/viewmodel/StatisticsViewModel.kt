package com.quranku.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.model.ReadingStats
import com.quranku.app.domain.repository.ReadingStatsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * UI state for the Statistics screen (Statistics_View).
 *
 * All three totals are derived purely from persisted [ReadingEvent]s recorded by the
 * Bookmark_Manager when the Tilawah_Bookmark advances forward, so they survive app
 * restarts (Requirement 12.7).
 *
 * Each total is 0 when no [ReadingEvent] falls within the corresponding period
 * (Requirement 12.5).
 *
 * @param daily    Pages read in the current device-local calendar day  (Requirement 12.2).
 * @param weekly   Pages read in the current device-local calendar week (Requirement 12.3).
 * @param monthly  Pages read in the current device-local calendar month (Requirement 12.4).
 * @param isLoading True while the repository query is in flight; false once stats are ready.
 *
 * Requirements: 12.1, 12.2, 12.3, 12.4, 12.5, 12.7
 */
data class StatisticsUiState(
    val daily: Int = 0,      // pages read in the current device-local day
    val weekly: Int = 0,     // pages read in the current device-local week
    val monthly: Int = 0,    // pages read in the current device-local month
    val isLoading: Boolean = false
) {
    /**
     * True when all three period totals are zero, meaning no reading has been recorded yet.
     * The UI can use this to show the zero-state hint:
     * "No reading recorded yet. Advance your tilawah bookmark as you read to start
     * tracking progress." (Requirement 12.5)
     */
    val allZero: Boolean
        get() = daily == 0 && weekly == 0 && monthly == 0
}

/**
 * [StatisticsViewModel] backs the Statistics screen.
 *
 * Responsibilities (Requirements 12.1, 12.2, 12.3, 12.4, 12.5, 12.7):
 * - On [loadStats] (called when the Statistics screen is displayed), queries
 *   [ReadingStatsRepository.statsFor] with the current device-local date and
 *   updates [uiState] with the resulting day/week/month totals.
 * - All totals are derived purely from persisted Reading_Events, so they reflect
 *   reading progress recorded across restarts (Requirement 12.7).
 * - When no Reading_Events fall in a period, the corresponding total is 0
 *   (Requirement 12.5).
 *
 * The ViewModel holds no Android View references in its logic paths and is fully
 * JVM-testable via a fake [ReadingStatsRepository].
 *
 * Requirements: 12.1, 12.2, 12.3, 12.4, 12.5, 12.7
 */
class StatisticsViewModel(
    private val readingStatsRepository: ReadingStatsRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(StatisticsUiState())

    /**
     * Observable UI state for the Statistics screen.
     *
     * Starts at all-zero / not loading. Callers should invoke [loadStats] when the
     * Statistics screen becomes visible to populate the state with up-to-date totals.
     *
     * Requirements: 12.1, 12.5
     */
    val uiState: StateFlow<StatisticsUiState> = _uiState.asStateFlow()

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Loads the reading statistics for the current device-local date and updates
     * [uiState] with the resulting [ReadingStats] totals.
     *
     * Calls [ReadingStatsRepository.statsFor] with [today] as the reference date so that
     * the day/week/month boundaries are computed from the device-local calendar
     * (Requirement 12.6). The default value of [today] is [LocalDate.now()] — callers
     * can supply a specific date for testing.
     *
     * Sets [StatisticsUiState.isLoading] to `true` during the query and `false` once
     * the result is ready.
     *
     * @param today The current device-local date; defaults to [LocalDate.now()].
     *
     * Requirements: 12.1, 12.2, 12.3, 12.4, 12.5, 12.6, 12.7
     */
    fun loadStats(today: LocalDate = LocalDate.now()) {
        _uiState.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            val stats: ReadingStats = readingStatsRepository.statsFor(today)
            _uiState.update {
                it.copy(
                    daily    = stats.daily,
                    weekly   = stats.weekly,
                    monthly  = stats.monthly,
                    isLoading = false
                )
            }
        }
    }

    /**
     * Resets [uiState] to the initial all-zero / not-loading state.
     *
     * Useful when the Statistics screen is dismissed and the state should be cleared so
     * stale data is not shown the next time the screen opens before [loadStats] completes.
     */
    fun clearStats() {
        _uiState.update {
            StatisticsUiState()
        }
    }
}
