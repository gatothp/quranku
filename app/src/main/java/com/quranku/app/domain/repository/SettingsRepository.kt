package com.quranku.app.domain.repository

import kotlinx.coroutines.flow.Flow

/**
 * Persists and exposes scalar reader settings via DataStore (Preferences).
 *
 * All three settings are backed by Jetpack DataStore Preferences and survive
 * application restarts (Requirements 1.5, 9.2, 9.5, 11.4).
 *
 * Default values:
 * - [lastPage]       → 1        (first launch shows page 1, Requirement 1.1)
 * - [darkMode]       → false    (dark mode off by default, Requirement 11.1)
 * - [activeEdition]  → "madinah" (Madinah edition on first install, Requirement 9.2)
 */
interface SettingsRepository {
    /** The last-viewed page number (1..604). Defaults to 1 on first launch. */
    val lastPage: Flow<Int>

    /** Whether dark (color-inverted) reading mode is currently enabled. Defaults to false. */
    val darkMode: Flow<Boolean>

    /** The active Mushaf edition identifier (e.g. "madinah"). Defaults to "madinah". */
    val activeEdition: Flow<String>

    /** Whether screen orientation is locked (prevents auto-rotation). Defaults to false. */
    val lockOrientation: Flow<Boolean>

    /** Whether landscape orientation is forced (only when lockOrientation is true). Defaults to false. */
    val landscapeOrientation: Flow<Boolean>

    /** The active translation language code (e.g. "id", "en"). Defaults to "id". */
    val translationLanguage: Flow<String>

    /** Font size (sp) for Arabic Uthmani text in translation views. Defaults to 18f. */
    val arabicFontSize: Flow<Float>

    /** Font size (sp) for translation text in translation views. Defaults to 14f. */
    val translationFontSize: Flow<Float>

    /** Persists [page] as the last-viewed page. [page] must be in 1..604. */
    suspend fun setLastPage(page: Int)

    /** Persists the dark-mode [enabled] flag. */
    suspend fun setDarkMode(enabled: Boolean)

    /** Persists [edition] as the active Mushaf edition identifier. */
    suspend fun setActiveEdition(edition: String)

    /** Persists the lock-orientation [enabled] flag. */
    suspend fun setLockOrientation(enabled: Boolean)

    /** Persists the landscape-orientation [enabled] flag. */
    suspend fun setLandscapeOrientation(enabled: Boolean)

    /** Persists [language] as the active translation language code. */
    suspend fun setTranslationLanguage(language: String)

    /** Persists [size] as the Arabic text font size (sp). */
    suspend fun setArabicFontSize(size: Float)

    /** Persists [size] as the translation text font size (sp). */
    suspend fun setTranslationFontSize(size: Float)

    /**
     * Returns a stable per-installation device identifier, generating and persisting
     * a random UUID on first access. Used to attribute synced reading statistics to
     * this specific device so per-device totals can be summed across devices without
     * one device overwriting another's contribution.
     */
    suspend fun getOrCreateDeviceId(): String

    // ── Progres Tilawah settings ──────────────────────────────────────────────

    /** Daily reading target in pages. Defaults to 10. */
    val targetPagesPerDay: Flow<Int>

    /** Persists [pages] as the daily reading target. */
    suspend fun setTargetPagesPerDay(pages: Int)

    // ── Audio settings ────────────────────────────────────────────────────────

    /**
     * The URL key of the active reciter (e.g. "Alafasy_128kbps").
     * Defaults to "Alafasy_128kbps" (Mishary Rashid Alafasy).
     */
    val reciterKey: Flow<String>

    /** Persists [key] as the active reciter URL key. */
    suspend fun setReciterKey(key: String)

    // ── What's New ───────────────────────────────────────────────────────────

    /** The last versionName for which the What's New dialog was shown. Defaults to "". */
    val lastSeenVersion: Flow<String>

    /** Persists [version] as the last-seen What's New version. */
    suspend fun setLastSeenVersion(version: String)

    // ── Tilawah daily progress adjustment ──────────────────────────────────────

    /**
     * Adjusts today's reading progress to [newDailyProgress] pages.
     *
     * This method calculates the delta from current daily total and adjusts reading events accordingly:
     * - If [newDailyProgress] > current: records a new reading event for the delta
     * - If [newDailyProgress] < current: removes recent reading events from today
     * - If [newDailyProgress] == current: no-op
     *
     * Weekly and monthly totals are automatically adjusted as a result of event changes.
     */
    suspend fun adjustTodayProgress(newDailyProgress: Int)
}
