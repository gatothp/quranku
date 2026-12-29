package com.quranku.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.repository.ReadingStatsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class TodayProgressUiState(
    val currentDailyProgress: Int = 0,
    val isLoading: Boolean = false,
    val error: String? = null,
)

/**
 * ViewModel for adjusting reading progress via the Settings screen.
 *
 * Each of the three adjustment functions debounces its own pending job: if the
 * user types multiple characters quickly, only the final value (after
 * [DEBOUNCE_MS] ms of silence) triggers the data-layer rebuild.
 *
 * The actual DB work runs in [NonCancellable] context so that cancellation from
 * a newer debounce call can only interrupt during the initial delay — never
 * mid-rebuild.  This prevents partially-cleared bins (e.g. clearBin1 done but
 * clearBin2 not yet) from corrupting the weekly/monthly totals.
 */
class TodayProgressViewModel(
    private val readingStatsRepository: ReadingStatsRepository,
    private val statisticsViewModel: StatisticsViewModel? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(TodayProgressUiState())
    val uiState: StateFlow<TodayProgressUiState> = _uiState.asStateFlow()

    private var statsViewModelRef: StatisticsViewModel? = statisticsViewModel
    private var syncViewModelRef: SyncViewModel? = null

    private var dailyJob: Job? = null
    private var weeklyJob: Job? = null
    private var monthlyJob: Job? = null

    companion object {
        private const val DEBOUNCE_MS = 400L
    }

    init {
        loadCurrentProgress()
    }

    fun setStatisticsViewModel(statsVm: StatisticsViewModel) {
        statsViewModelRef = statsVm
    }

    fun setSyncViewModel(syncVm: SyncViewModel) {
        syncViewModelRef = syncVm
    }

    private fun loadCurrentProgress(date: LocalDate = LocalDate.now()) {
        viewModelScope.launch {
            try {
                val stats = readingStatsRepository.statsFor(date)
                _uiState.update {
                    it.copy(currentDailyProgress = stats.daily, error = null, isLoading = false)
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(error = e.message ?: "Failed to load progress", isLoading = false)
                }
            }
        }
    }

    fun adjustTodayProgress(newProgress: Int, date: LocalDate = LocalDate.now()) {
        dailyJob?.cancel()
        dailyJob = viewModelScope.launch {
            delay(DEBOUNCE_MS)
            // NonCancellable: once we pass the delay, the rebuild must complete
            // atomically.  Cancellation during the multi-step DB work would leave
            // bins in a partial state (e.g. clearBin1 done, clearBin2 not yet),
            // causing ownStatsFor to return wrong keepW on the next call.
            withContext(NonCancellable) {
                try {
                    _uiState.update { it.copy(isLoading = true, error = null) }
                    val currentStats = readingStatsRepository.statsFor(date)
                    val delta = newProgress - currentStats.daily
                    if (delta != 0) {
                        readingStatsRepository.adjustDailyProgress(delta, date)
                    }
                    val newStats = readingStatsRepository.statsFor(date)
                    _uiState.update {
                        it.copy(currentDailyProgress = newStats.daily, error = null, isLoading = false)
                    }
                    statsViewModelRef?.refreshStats()
                    syncViewModelRef?.triggerReadingStatsSync()
                } catch (e: Exception) {
                    _uiState.update {
                        it.copy(error = e.message ?: "Failed to adjust progress", isLoading = false)
                    }
                }
            }
        }
    }

    fun adjustWeeklyProgress(newProgress: Int, date: LocalDate = LocalDate.now()) {
        weeklyJob?.cancel()
        weeklyJob = viewModelScope.launch {
            delay(DEBOUNCE_MS)
            withContext(NonCancellable) {
                try {
                    _uiState.update { it.copy(isLoading = true, error = null) }
                    val currentStats = readingStatsRepository.statsFor(date)
                    val delta = newProgress - currentStats.weekly
                    if (delta != 0) {
                        readingStatsRepository.adjustWeeklyProgress(delta, date)
                    }
                    _uiState.update { it.copy(isLoading = false, error = null) }
                    statsViewModelRef?.refreshStats()
                    syncViewModelRef?.triggerReadingStatsSync()
                } catch (e: Exception) {
                    _uiState.update {
                        it.copy(error = e.message ?: "Failed to adjust weekly progress", isLoading = false)
                    }
                }
            }
        }
    }

    fun adjustMonthlyProgress(newProgress: Int, date: LocalDate = LocalDate.now()) {
        monthlyJob?.cancel()
        monthlyJob = viewModelScope.launch {
            delay(DEBOUNCE_MS)
            withContext(NonCancellable) {
                try {
                    _uiState.update { it.copy(isLoading = true, error = null) }
                    val currentStats = readingStatsRepository.statsFor(date)
                    val delta = newProgress - currentStats.monthly
                    if (delta != 0) {
                        readingStatsRepository.adjustMonthlyProgress(delta, date)
                    }
                    _uiState.update { it.copy(isLoading = false, error = null) }
                    statsViewModelRef?.refreshStats()
                    syncViewModelRef?.triggerReadingStatsSync()
                } catch (e: Exception) {
                    _uiState.update {
                        it.copy(error = e.message ?: "Failed to adjust monthly progress", isLoading = false)
                    }
                }
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(error = null) }
    }
}
