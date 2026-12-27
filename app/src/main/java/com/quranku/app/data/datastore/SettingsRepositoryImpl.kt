package com.quranku.app.data.datastore

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.quranku.app.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * DataStore (Preferences) backed implementation of [SettingsRepository].
 *
 * All three settings are stored as preference entries and exposed as hot [Flow]s.
 * Default values are applied via [Flow.map] so they are always observed even before
 * the first explicit write (Requirements 1.5, 9.2, 9.5, 11.4).
 *
 * @param dataStore the application-scoped [DataStore] instance (injected by the DI layer).
 */
class SettingsRepositoryImpl(
    private val dataStore: DataStore<Preferences>
) : SettingsRepository {

    // ── Preference keys ───────────────────────────────────────────────────────

    private object Keys {
        val LAST_PAGE = intPreferencesKey("last_page")
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val ACTIVE_EDITION = stringPreferencesKey("active_edition")
        val LOCK_ORIENTATION = booleanPreferencesKey("lock_orientation")
        val LANDSCAPE_ORIENTATION = booleanPreferencesKey("landscape_orientation")
        val TRANSLATION_LANGUAGE = stringPreferencesKey("translation_language")
        val ARABIC_FONT_SIZE = floatPreferencesKey("arabic_font_size")
        val TRANSLATION_FONT_SIZE = floatPreferencesKey("translation_font_size")
        val RECITER_KEY = stringPreferencesKey("reciter_key")
        val TARGET_PAGES_PER_DAY = intPreferencesKey("target_pages_per_day")
        val DEVICE_ID = stringPreferencesKey("device_id")
        val LAST_SEEN_VERSION = stringPreferencesKey("last_seen_version")
    }

    // ── Default values ────────────────────────────────────────────────────────

    private companion object Defaults {
        const val DEFAULT_LAST_PAGE = 1
        const val DEFAULT_DARK_MODE = false
        const val DEFAULT_ACTIVE_EDITION = "madinah_v2"
        const val DEFAULT_LOCK_ORIENTATION = false
        const val DEFAULT_LANDSCAPE_ORIENTATION = false
        const val DEFAULT_TRANSLATION_LANGUAGE = "id"
        const val DEFAULT_ARABIC_FONT_SIZE = 18f
        const val DEFAULT_TRANSLATION_FONT_SIZE = 14f
        const val DEFAULT_RECITER_KEY = "Alafasy_128kbps"
        const val DEFAULT_TARGET_PAGES_PER_DAY = 10
    }

    // ── Flows (Requirements 1.5, 9.5, 11.4) ──────────────────────────────────

    /**
     * The last-viewed page number. Emits 1 until the first explicit [setLastPage] call
     * (Requirement 1.1: first launch displays page 1).
     */
    override val lastPage: Flow<Int> = dataStore.data.map { prefs ->
        prefs[Keys.LAST_PAGE] ?: DEFAULT_LAST_PAGE
    }

    /**
     * Whether dark reading mode is enabled. Emits false until the first explicit
     * [setDarkMode] call (Requirement 11.1: dark mode off by default).
     */
    override val darkMode: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[Keys.DARK_MODE] ?: DEFAULT_DARK_MODE
    }

    /**
     * The active Mushaf edition identifier. Emits "madinah" until the first explicit
     * [setActiveEdition] call (Requirement 9.2: Madinah edition active on first install).
     */
    override val activeEdition: Flow<String> = dataStore.data.map { prefs ->
        prefs[Keys.ACTIVE_EDITION] ?: DEFAULT_ACTIVE_EDITION
    }

    // ── Setters ───────────────────────────────────────────────────────────────

    /**
     * Persists [page] as the last-viewed page.
     *
     * The caller is responsible for supplying a value in 1..604. This implementation
     * stores whatever value is passed so that the ReaderViewModel's own range-validation
     * (Requirement 1.3) remains the single source of truth and this layer stays free of
     * business logic.
     */
    override suspend fun setLastPage(page: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.LAST_PAGE] = page
        }
    }

    /**
     * Persists the dark-mode [enabled] flag (Requirement 11.4).
     */
    override suspend fun setDarkMode(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.DARK_MODE] = enabled
        }
    }

    /**
     * Persists [edition] as the active Mushaf edition identifier (Requirement 9.5).
     */
    override suspend fun setActiveEdition(edition: String) {
        dataStore.edit { prefs ->
            prefs[Keys.ACTIVE_EDITION] = edition
        }
    }

    // ── Orientation settings ──────────────────────────────────────────────────

    /**
     * Whether screen orientation is locked. Emits false until the first explicit call.
     */
    override val lockOrientation: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[Keys.LOCK_ORIENTATION] ?: DEFAULT_LOCK_ORIENTATION
    }

    /**
     * Whether landscape orientation is forced. Emits false until the first explicit call.
     */
    override val landscapeOrientation: Flow<Boolean> = dataStore.data.map { prefs ->
        prefs[Keys.LANDSCAPE_ORIENTATION] ?: DEFAULT_LANDSCAPE_ORIENTATION
    }

    /**
     * Persists the lock-orientation [enabled] flag.
     */
    override suspend fun setLockOrientation(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.LOCK_ORIENTATION] = enabled
        }
    }

    /**
     * Persists the landscape-orientation [enabled] flag.
     */
    override suspend fun setLandscapeOrientation(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[Keys.LANDSCAPE_ORIENTATION] = enabled
        }
    }

    // ── Translation language ──────────────────────────────────────────────────

    /**
     * The active translation language code. Emits "id" until the first explicit call.
     */
    override val translationLanguage: Flow<String> = dataStore.data.map { prefs ->
        prefs[Keys.TRANSLATION_LANGUAGE] ?: DEFAULT_TRANSLATION_LANGUAGE
    }

    /**
     * Persists [language] as the active translation language code.
     */
    override suspend fun setTranslationLanguage(language: String) {
        dataStore.edit { prefs ->
            prefs[Keys.TRANSLATION_LANGUAGE] = language
        }
    }

    // ── Font sizes ────────────────────────────────────────────────────────────

    /** Arabic Uthmani text font size (sp). Defaults to 18f. */
    override val arabicFontSize: Flow<Float> = dataStore.data.map { prefs ->
        prefs[Keys.ARABIC_FONT_SIZE] ?: DEFAULT_ARABIC_FONT_SIZE
    }

    /** Translation text font size (sp). Defaults to 14f. */
    override val translationFontSize: Flow<Float> = dataStore.data.map { prefs ->
        prefs[Keys.TRANSLATION_FONT_SIZE] ?: DEFAULT_TRANSLATION_FONT_SIZE
    }

    /** Persists [size] as the Arabic text font size (sp). */
    override suspend fun setArabicFontSize(size: Float) {
        dataStore.edit { prefs ->
            prefs[Keys.ARABIC_FONT_SIZE] = size
        }
    }

    /** Persists [size] as the translation text font size (sp). */
    override suspend fun setTranslationFontSize(size: Float) {
        dataStore.edit { prefs ->
            prefs[Keys.TRANSLATION_FONT_SIZE] = size
        }
    }

    // ── Progres Tilawah settings ──────────────────────────────────────────────

    override val targetPagesPerDay: Flow<Int> = dataStore.data.map { prefs ->
        prefs[Keys.TARGET_PAGES_PER_DAY] ?: DEFAULT_TARGET_PAGES_PER_DAY
    }

    override suspend fun setTargetPagesPerDay(pages: Int) {
        dataStore.edit { prefs ->
            prefs[Keys.TARGET_PAGES_PER_DAY] = pages
        }
    }

    // ── Audio settings ────────────────────────────────────────────────────────

    /**
     * The URL key of the active reciter. Emits "Alafasy_128kbps" until the first explicit call.
     */
    override val reciterKey: Flow<String> = dataStore.data.map { prefs ->
        prefs[Keys.RECITER_KEY] ?: DEFAULT_RECITER_KEY
    }

    /** Persists [key] as the active reciter URL key. */
    override suspend fun setReciterKey(key: String) {
        dataStore.edit { prefs ->
            prefs[Keys.RECITER_KEY] = key
        }
    }

    // ── Tilawah daily progress adjustment ──────────────────────────────────────

    /**
     * Adjusts today's reading progress to [newDailyProgress] pages.
     *
     * This is a stub implementation that stores the operation.
     * The actual adjustment logic is in [ReadingStatsRepository.adjustDailyProgress].
     *
     * This repository method exists to maintain the pattern of routing all
     * reading stat adjustments through the settings layer for potential future
     * audit logging or other cross-cutting concerns.
     */
    override suspend fun adjustTodayProgress(newDailyProgress: Int) {
        // Note: Actual implementation requires ReadingStatsRepository injection.
        // For now, this serves as a placeholder. See SettingsViewModel for usage.
    }

    // ── Device identity ─────────────────────────────────────────────────────────

    /**
     * Returns the persisted device id, generating a fresh UUID on first access.
     *
     * Reads the current value first; if absent, generates a UUID and persists it.
     * There is a benign race if two coroutines call this simultaneously on a brand-new
     * install (last writer wins), which is acceptable — the id only needs to be stable,
     * not globally coordinated.
     */
    override suspend fun getOrCreateDeviceId(): String {
        val existing = dataStore.data.map { it[Keys.DEVICE_ID] }.first()
        if (existing != null) return existing
        val generated = UUID.randomUUID().toString()
        dataStore.edit { prefs ->
            prefs[Keys.DEVICE_ID] = generated
        }
        return generated
    }

    // ── What's New ────────────────────────────────────────────────────────────

    override val lastSeenVersion: Flow<String> = dataStore.data.map { prefs ->
        prefs[Keys.LAST_SEEN_VERSION] ?: ""
    }

    override suspend fun setLastSeenVersion(version: String) {
        dataStore.edit { prefs ->
            prefs[Keys.LAST_SEEN_VERSION] = version
        }
    }
}
