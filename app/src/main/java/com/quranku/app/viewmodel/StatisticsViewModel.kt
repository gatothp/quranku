package com.quranku.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.repository.ReadingStatsRepository
import com.quranku.app.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.Year

data class StatisticsUiState(
    val daily: Int = 0,
    val weekly: Int = 0,
    val monthly: Int = 0,
    val dailyTarget: Int = 10,
    val weeklyTarget: Int = 70,
    val monthlyTarget: Int = 300,
    val isLoading: Boolean = false,
) {
    val dailyPct: Float
        get() = if (dailyTarget > 0) (daily.toFloat() / dailyTarget).coerceIn(0f, 1f) else 0f

    val weeklyPct: Float
        get() = if (weeklyTarget > 0) (weekly.toFloat() / weeklyTarget).coerceIn(0f, 1f) else 0f

    val monthlyPct: Float
        get() = if (monthlyTarget > 0) (monthly.toFloat() / monthlyTarget).coerceIn(0f, 1f) else 0f

    val allZero: Boolean
        get() = daily == 0 && weekly == 0 && monthly == 0
}

enum class ProgressLevel { GREEN, ORANGE, RED }

fun progressLevel(pct: Float): ProgressLevel = when {
    pct >= 0.80f -> ProgressLevel.GREEN
    pct >= 0.50f -> ProgressLevel.ORANGE
    else         -> ProgressLevel.RED
}

/**
 * ViewModel backing the Progres Tilawah home section and Statistics sheet.
 *
 * Observes [SettingsRepository.targetPagesPerDay] as a Flow so that any change
 * to the target (e.g. from the Settings sheet) immediately triggers a recompute
 * of targets and progress fractions — no app restart required.
 *
 * Also exposes a refresh trigger that other ViewModels can use to force a stats reload
 * (e.g., when reading events are modified by TodayProgressViewModel).
 */
class StatisticsViewModel(
    private val readingStatsRepository: ReadingStatsRepository,
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StatisticsUiState())
    val uiState: StateFlow<StatisticsUiState> = _uiState.asStateFlow()

    // Trigger to force stats reload (used by TodayProgressViewModel)
    private val _refreshTrigger = MutableStateFlow(0)

    init {
        // Observe targetPagesPerDay continuously. Whenever the user saves a new
        // target in Settings, collectLatest cancels the previous computation and
        // immediately starts a new one with the updated target.
        viewModelScope.launch {
            settingsRepository.targetPagesPerDay.collectLatest { targetPerDay ->
                recompute(targetPerDay)
            }
        }

        // Also observe the refresh trigger so stats reload when reading events change
        viewModelScope.launch {
            _refreshTrigger.collectLatest { _ ->
                val targetPerDay = settingsRepository.targetPagesPerDay.first()
                recompute(targetPerDay)
            }
        }
    }

    /**
     * Refreshes the raw page-read totals for [today].
     * The target is already kept live by the [init] collector — this only
     * re-fetches the event sums (useful when returning to the home screen
     * after a new tilawah advance).
     */
    fun loadStats(today: LocalDate = LocalDate.now()) {
        viewModelScope.launch {
            val targetPerDay = settingsRepository.targetPagesPerDay.first()
            recompute(targetPerDay, today)
        }
    }

    /**
     * Triggers a stats refresh. Call this when reading events have been modified
     * externally (e.g., by TodayProgressViewModel).
     */
    fun refreshStats() {
        _refreshTrigger.value = (_refreshTrigger.value + 1) % 1000
    }

    /** Clears state to initial zeros. Call when the stats sheet is dismissed. */
    fun clearStats() {
        _uiState.update { StatisticsUiState() }
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private suspend fun recompute(
        targetPerDay: Int,
        today: LocalDate = LocalDate.now(),
    ) {
        _uiState.update { it.copy(isLoading = true) }

        val stats = readingStatsRepository.statsFor(today)

        val daysInMonth   = today.month.length(Year.isLeap(today.year.toLong()))
        val dailyTarget   = targetPerDay
        val weeklyTarget  = weeklyTargetFor(targetPerDay, today.dayOfMonth, daysInMonth)
        val monthlyTarget = targetPerDay * daysInMonth

        _uiState.update {
            it.copy(
                daily         = stats.daily,
                weekly        = stats.weekly,
                monthly       = stats.monthly,
                dailyTarget   = dailyTarget,
                weeklyTarget  = weeklyTarget,
                monthlyTarget = monthlyTarget,
                isLoading     = false,
            )
        }
    }

    /**
     * Computes the weekly page target for the current week band.
     *
     * Week bands reset at 00:00 on days 1, 8, 15, 22, and 29 of each month:
     *  - Bands 1–4 (days 1–7, 8–14, 15–21, 22–28): exactly 7 days → target = targetPerDay * 7
     *  - Band 5 (day 29 to end of month): variable length → target = targetPerDay * remainingDays
     *    e.g. July (31 days): band 5 starts on day 29, covers days 29–31 → 3 days → target = 30
     */
    private fun weeklyTargetFor(targetPerDay: Int, dayOfMonth: Int, daysInMonth: Int): Int {
        val daysInBand = if (dayOfMonth >= 29) daysInMonth - 28 else 7
        return targetPerDay * daysInBand
    }
}
