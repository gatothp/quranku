/**
 * ViewModel layer — observable state holders that orchestrate repositories.
 *
 * No Android View dependencies in the pure logic paths; validation and orchestration
 * logic is JVM-testable. ViewModels implemented here:
 *
 * - [ReaderViewModel]      — current page, dark mode, active edition
 * - [BookmarkViewModel]    — all three bookmark types + unified list
 * - [NavigationViewModel]  — surat/juz browser + go-to feature
 * - [SearchViewModel]      — ayat full-text search
 * - [TranslationViewModel] — per-ayat and per-page translation display
 * - [StatisticsViewModel]  — reading progress statistics
 */
package com.quranku.app.viewmodel
