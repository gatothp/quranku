package com.quranku.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.quranku.app.QurankulApplication

/**
 * Manual [ViewModelProvider.Factory] that constructs all of the app's [ViewModel]s by
 * pulling singletons from [QurankulApplication].
 *
 * Usage:
 * ```kotlin
 * val factory = ViewModelFactory(application as QurankulApplication)
 * val readerVm: ReaderViewModel = viewModel(factory = factory)
 * ```
 *
 * Requirements: 1.1, 1.5, 3.8, 4.3, 5.2, 6.6, 8.4, 9.4, 12.1, 12.7
 */
class ViewModelFactory(
    private val app: QurankulApplication
) : ViewModelProvider.Factory {

    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = when {
        modelClass.isAssignableFrom(ReaderViewModel::class.java) ->
            ReaderViewModel(
                pageImageRepository = app.pageImageRepository,
                settingsRepository  = app.settingsRepository,
                indexRepository     = app.quranIndexRepository
            ) as T

        modelClass.isAssignableFrom(NavigationViewModel::class.java) ->
            NavigationViewModel(
                quranIndexRepository = app.quranIndexRepository,
                translationRepository = app.translationRepository
            ) as T

        modelClass.isAssignableFrom(BookmarkViewModel::class.java) ->
            BookmarkViewModel(
                bookmarkRepository = app.bookmarkRepository
            ) as T

        modelClass.isAssignableFrom(SearchViewModel::class.java) ->
            SearchViewModel(
                translationRepository = app.translationRepository,
                settingsRepository    = app.settingsRepository,
            ) as T

        modelClass.isAssignableFrom(TranslationViewModel::class.java) ->
            TranslationViewModel(
                translationRepository = app.translationRepository,
                indexRepository       = app.quranIndexRepository,
                arabicTextRepository  = app.arabicTextRepository
            ) as T

        modelClass.isAssignableFrom(StatisticsViewModel::class.java) ->
            StatisticsViewModel(
                readingStatsRepository = app.readingStatsRepository,
                settingsRepository     = app.settingsRepository,
            ) as T

        modelClass.isAssignableFrom(FavoritesViewModel::class.java) ->
            FavoritesViewModel(
                favoritesRepository = app.favoritesRepository,
                indexRepository     = app.quranIndexRepository,
            ) as T

        modelClass.isAssignableFrom(LongPressAyatViewModel::class.java) ->
            LongPressAyatViewModel(
                bboxRepository      = app.bboxRepository,
                favoritesRepository = app.favoritesRepository,
                indexRepository     = app.quranIndexRepository,
            ) as T

        modelClass.isAssignableFrom(LastReadViewModel::class.java) ->
            LastReadViewModel(
                lastReadRepository = app.lastReadRepository
            ) as T

        modelClass.isAssignableFrom(AudioViewModel::class.java) ->
            AudioViewModel(
                audioRepository    = app.audioRepository,
                settingsRepository = app.settingsRepository,
                indexRepository    = app.quranIndexRepository,
            ) as T

        modelClass.isAssignableFrom(SyncViewModel::class.java) ->
            SyncViewModel(
                authRepository        = app.authRepository,
                syncRepository        = app.syncRepository,
                bookmarkRepository    = app.bookmarkRepository,
                favoritesRepository   = app.favoritesRepository,
                settingsRepository    = app.settingsRepository,
                readingStatsRepository = app.readingStatsRepository,
            ) as T

        modelClass.isAssignableFrom(TodayProgressViewModel::class.java) ->
            TodayProgressViewModel(
                readingStatsRepository = app.readingStatsRepository
            ) as T

        modelClass.isAssignableFrom(SetupViewModel::class.java) ->
            SetupViewModel(
                assetPackRepository = app.assetPackRepository
            ) as T

        else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
    }
}
