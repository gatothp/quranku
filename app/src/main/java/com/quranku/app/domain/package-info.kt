/**
 * Domain layer — repository interfaces and pure domain logic.
 *
 * This package contains only interfaces (no Android dependencies) and pure functions
 * so that the testable logic is exercisable on the JVM. Sub-packages:
 *
 * - `repository/` — repository interfaces:
 *     [QuranIndexRepository], [PageImageRepository], [TranslationRepository],
 *     [BookmarkRepository], [ReadingStatsRepository], [SettingsRepository]
 *
 * Data models live in the top-level [com.quranku.app.domain] package and are
 * defined in Task 2.1.
 */
package com.quranku.app.domain
