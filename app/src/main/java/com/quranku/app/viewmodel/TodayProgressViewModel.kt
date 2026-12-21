package com.quranku.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.repository.ReadingStatsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * State for the today's progress adjustment feature.
 *
 * @param currentDailyProgress  Current pages read today (0 if no events)
 * @param isLoading            True while loading or updating progress
 * @param error                Error message if adjustment failed, null otherwise
 */
data class TodayProgressUiState(
    val currentDailyProgress: Int = 0,
    val isLoading: Boolean = false,
    val error: String? = null,
)

/**
 * ViewModel for adjusting today's reading progress in settings.
 *
 * Allows users to manually set today's reading progress to a specific value.
 * The adjustment automatically updates daily/weekly/monthly stats accordingly.
 *
 * After adjustment, notifies [StatisticsViewModel] to refresh its display.
 */
class TodayProgressViewModel(
    private val readingStatsRepository: ReadingStatsRepository,
    private val statisticsViewModel: StatisticsViewModel? = null,  // Optional; set via setter
) : ViewModel() {

    private val _uiState = MutableStateFlow(TodayProgressUiState())
    val uiState: StateFlow<TodayProgressUiState> = _uiState.asStateFlow()

    // Optional reference to StatisticsViewModel for triggering refreshes
    private var statsViewModelRef: StatisticsViewModel? = statisticsViewModel

    init {
        loadCurrentProgress()
    }

    /**
     * Sets the reference to StatisticsViewModel for triggering stats refreshes.
     * Call this after creating the ViewModel.
     */
    fun setStatisticsViewModel(statsVm: StatisticsViewModel) {
        statsViewModelRef = statsVm
    }

    /**
     * Loads the current daily progress for today.
     */
    private fun loadCurrentProgress(date: LocalDate = LocalDate.now()) {
        viewModelScope.launch {
            try {
                val stats = readingStatsRepository.statsFor(date)
                _uiState.update {
                    it.copy(
                        currentDailyProgress = stats.daily,
                        error = null,
                        isLoading = false
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        error = e.message ?: "Failed to load progress",
                        isLoading = false
                    )
                }
            }
        }
    }

    /**
     * Adjusts today's progress to [newProgress] pages.
     *
     * Calculates the delta and updates reading events accordingly:
     * - If newProgress > current: records a new event for the delta
     * - If newProgress < current: removes recent events from today
     * - If newProgress == current: no-op
     *
     * After adjustment, triggers StatisticsViewModel to refresh its display.
     */
    fun adjustTodayProgress(newProgress: Int, date: LocalDate = LocalDate.now()) {
        viewModelScope.launch {
            try {
                _uiState.update { it.copy(isLoading = true, error = null) }

                val currentStats = readingStatsRepository.statsFor(date)
                val currentDaily = currentStats.daily
                val delta = newProgress - currentDaily

                if (delta != 0) {
                    readingStatsRepository.adjustDailyProgress(delta, date)
                }

                // Reload and update UI state
                val newStats = readingStatsRepository.statsFor(date)
                _uiState.update {
                    it.copy(
                        currentDailyProgress = newStats.daily,
                        error = null,
                        isLoading = false
                    )
                }

                // Trigger stats refresh so home screen updates
                statsViewModelRef?.refreshStats()

            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        error = e.message ?: "Failed to adjust progress",
                        isLoading = false
                    )
                }
            }
        }
    }

    /**
     * Adjusts this week's progress to [newProgress] pages.
     *
     * Applies the delta to the current week band. Non-today events are preferred
     * when removing pages so that the daily total is preserved where possible.
     * After adjustment, triggers StatisticsViewModel to refresh.
     */
    fun adjustWeeklyProgress(newProgress: Int, date: LocalDate = LocalDate.now()) {
        viewModelScope.launch {
            try {
                _uiState.update { it.copy(isLoading = true, error = null) }

                val currentStats = readingStatsRepository.statsFor(date)
                val delta = newProgress - currentStats.weekly

                if (delta != 0) {
                    readingStatsRepository.adjustWeeklyProgress(delta, date)
                }

                _uiState.update { it.copy(isLoading = false, error = null) }
                statsViewModelRef?.refreshStats()

            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        error = e.message ?: "Failed to adjust weekly progress",
                        isLoading = false
                    )
                }
            }
        }
    }

    /**
     * Adjusts this month's progress to [newProgress] pages.
     *
     * Applies the delta to the current calendar month. Non-week-band events are
     * preferred when removing pages so that the weekly total is preserved where
     * possible. After adjustment, triggers StatisticsViewModel to refresh.
     */
    fun adjustMonthlyProgress(newProgress: Int, date: LocalDate = LocalDate.now()) {
        viewModelScope.launch {
            try {
                _uiState.update { it.copy(isLoading = true, error = null) }

                val currentStats = readingStatsRepository.statsFor(date)
                val delta = newProgress - currentStats.monthly

                if (delta != 0) {
                    readingStatsRepository.adjustMonthlyProgress(delta, date)
                }

                _uiState.update { it.copy(isLoading = false, error = null) }
                statsViewModelRef?.refreshStats()

            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        error = e.message ?: "Failed to adjust monthly progress",
                        isLoading = false
                    )
                }
            }
        }
    }

    /**
     * Clears any error message.
     */
    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }
}

