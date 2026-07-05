package com.quranku.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.quranku.app.ui.screens.BookmarkAddRenameSheet
import com.quranku.app.ui.screens.BookmarkChecklistSheet
import com.quranku.app.ui.screens.BookmarkSheetAction
import com.quranku.app.ui.screens.BookmarksListScreen
import com.quranku.app.ui.screens.EditionSelectorSheet
import com.quranku.app.ui.screens.FavoritesScreen
import com.quranku.app.ui.screens.GoToAyatSheet
import com.quranku.app.ui.screens.HomeScreen
import com.quranku.app.ui.screens.ReaderScreen
import com.quranku.app.ui.screens.SearchScreen
import com.quranku.app.ui.screens.SettingsSheet
import com.quranku.app.ui.screens.SingleAyatTranslationSheet
import com.quranku.app.ui.screens.SuratJuzScreen
import com.quranku.app.viewmodel.BookmarkViewModel
import com.quranku.app.viewmodel.FavoritesViewModel
import com.quranku.app.viewmodel.NavigationViewModel
import com.quranku.app.viewmodel.ReaderViewModel
import com.quranku.app.viewmodel.SearchViewModel
import com.quranku.app.viewmodel.StatisticsViewModel
import com.quranku.app.viewmodel.TranslationViewModel
import com.quranku.app.viewmodel.ViewModelFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ── Navigation destinations ───────────────────────────────────────────────────

/**
 * Top-level navigation destinations managed by [QurankulApp].
 *
 * The app uses a simple enum-based back-stack approach (no NavController needed for
 * this single-activity app) because:
 * - There is only one main screen (Reader).
 * - All overlays are either [ModalBottomSheet]s (no back-stack entry) or full-screen
 *   surfaces that replace the Reader temporarily.
 */
private enum class Screen {
    HOME,
    READER,
    FAVORITES,
    BOOKMARKS,
    SURAT_JUZ,
    SEARCH,
}

/**
 * Root composable that wires all ViewModels, repositories, and screens together.
 *
 * **Dependency injection**: reads the [QurankulApplication] singleton from [LocalContext]
 * and constructs a [ViewModelFactory] that is used for all ViewModel requests.
 *
 * **Navigation model**:
 * - [Screen.READER] is the default / home screen — the Quran page viewer.
 * - [Screen.SURAT_JUZ] is a full-screen browser that replaces the reader.
 * - [Screen.SEARCH] is a full-screen search that replaces the reader.
 * - [Screen.BOOKMARKS_LIST] is a full-screen list that replaces the reader.
 * - All other overlays (translation, go-to, statistics, edition selector, bookmark
 *   add/rename) are [ModalBottomSheet]s layered on top of whatever screen is current.
 *
 * **Bookmark → Reader navigation**: [BookmarkViewModel.navigateToPage] is observed; when
 * it fires the host calls [ReaderViewModel.requestPage] and returns to [Screen.READER].
 *
 * **Translation → page navigation**: [TranslationViewModel.openPage] is observed; when
 * it fires the host calls [ReaderViewModel.requestPage] and dismisses the translation sheet.
 *
 * **Search → translation → page**:
 * 1. Search result tapped → [TranslationViewModel.loadSingleAyat] + show translation sheet.
 * 2. "Open page" in translation sheet → [ReaderViewModel.requestPage] + navigate to Reader.
 *
 * **Statistics**: overflow entry → [StatisticsSheet] backed by [StatisticsViewModel].
 *
 * **Settings restoration on launch**: performed inside [ReaderViewModel.init] which reads
 * last page, dark mode, and active edition from [SettingsRepository] on first creation.
 *
 * Requirements: 1.1, 1.5, 3.8, 4.3, 4.4, 5.2, 6.6, 8.4, 9.4, 12.1, 12.7
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QurankulApp() {
    // ── DI setup ──────────────────────────────────────────────────────────────
    val context = LocalContext.current
    val app = context.applicationContext as QurankulApplication
    val factory = remember(app) { ViewModelFactory(app) }
    val scope = rememberCoroutineScope()

    // ── ViewModels ────────────────────────────────────────────────────────────
    val readerVm: ReaderViewModel         = viewModel(factory = factory)
    val navigationVm: NavigationViewModel = viewModel(factory = factory)
    val bookmarkVm: BookmarkViewModel     = viewModel(factory = factory)
    val favoritesVm: FavoritesViewModel   = viewModel(factory = factory)
    val searchVm: SearchViewModel         = viewModel(factory = factory)
    val translationVm: TranslationViewModel = viewModel(factory = factory)
    val statisticsVm: StatisticsViewModel = viewModel(factory = factory)

    // ── Collect key VM states ─────────────────────────────────────────────────
    val readerState      by readerVm.uiState.collectAsState()
    val bookmarkUiState  by bookmarkVm.uiState.collectAsState()
    val navigationState  by navigationVm.uiState.collectAsState()
    val favoritesUiState by favoritesVm.uiState.collectAsState()
    val surahNames       by navigationVm.surahNames.collectAsState()
    val bookmarkNavPage  by bookmarkVm.navigateToPage.collectAsState()
    val favoritesNavPage by favoritesVm.navigateToPage.collectAsState()
    val translationNavPage by translationVm.openPage.collectAsState()

    // ── Orientation settings ──────────────────────────────────────────────────
    val lockOrientation by app.settingsRepository.lockOrientation.collectAsState(initial = false)
    val landscapeOrientation by app.settingsRepository.landscapeOrientation.collectAsState(initial = false)
    val translationLanguage by app.settingsRepository.translationLanguage.collectAsState(initial = "id")
    val darkModeEnabled by app.settingsRepository.darkMode.collectAsState(initial = false)

    // Apply orientation lock
    val activity = context as? android.app.Activity
    LaunchedEffect(lockOrientation, landscapeOrientation) {
        activity?.requestedOrientation = when {
            !lockOrientation -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            landscapeOrientation -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            else -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    // Apply translation language to repository (synchronous — always up to date before any load)
    (app.translationRepository as? com.quranku.app.data.TranslationRepositoryImpl)?.language = translationLanguage

    // ── Navigation state ──────────────────────────────────────────────────────
    var currentScreen by rememberSaveable { mutableStateOf(Screen.HOME) }

    // ── Overlay visibility flags ──────────────────────────────────────────────
    var showTranslationSheet  by remember { mutableStateOf(false) }
    var showGoToSheet         by remember { mutableStateOf(false) }
    var showEditionSheet      by remember { mutableStateOf(false) }
    var showSingleAyatSheet   by remember { mutableStateOf(false) }
    var showSettingsSheet     by remember { mutableStateOf(false) }
    var showBookmarkAddSheet  by remember { mutableStateOf<BookmarkSheetAction?>(null) }
    var showBookmarkChecklist by remember { mutableStateOf(false) }
    var showAddFavoriteDialog by remember { mutableStateOf(false) }

    // ── Index loading guard ───────────────────────────────────────────────────
    // The QuranIndexRepository requires load() to be awaited before any query method
    // is called. We track this with a flag so suratInfoForPage/juzInfoForPage are only
    // invoked after the index is ready.
    var indexLoaded by remember { mutableStateOf(false) }

    // ── Available editions state (loaded once) ────────────────────────────────
    var availableEditions by remember { mutableStateOf(listOf<String>()) }
    LaunchedEffect(Unit) {
        // Load the index first — all query methods depend on it
        app.quranIndexRepository.load()
        indexLoaded = true
        // Then load available editions
        val editions = app.pageImageRepository.availableEditions()
        availableEditions = editions
    }

    // ── Page image loading ────────────────────────────────────────────────────
    var loadedBitmap   by remember { mutableStateOf<ImageBitmap?>(null) }
    var isPageLoading  by remember { mutableStateOf(false) }

    // Reload the page bitmap whenever currentPage or edition changes
    LaunchedEffect(readerState.currentPage, readerState.edition) {
        isPageLoading = true
        val result = withContext(Dispatchers.IO) {
            app.pageImageRepository.loadPage(readerState.edition, readerState.currentPage)
        }
        result.fold(
            onSuccess = { pageImage ->
                loadedBitmap = pageImage.bitmap
                isPageLoading = false
            },
            onFailure = {
                isPageLoading = false
                // Error is surfaced by ReaderViewModel's error state via its own loadPage call
            }
        )
    }

    // ── Bookmark → Reader navigation ──────────────────────────────────────────
    LaunchedEffect(bookmarkNavPage) {
        val page = bookmarkNavPage ?: return@LaunchedEffect
        readerVm.requestPage(page)
        currentScreen = Screen.READER
        bookmarkVm.onNavigationHandled()
    }

    // ── Favorites → Reader navigation ─────────────────────────────────────────
    LaunchedEffect(favoritesNavPage) {
        val page = favoritesNavPage ?: return@LaunchedEffect
        readerVm.requestPage(page)
        currentScreen = Screen.READER
        favoritesVm.onNavigationHandled()
    }

    // ── Handle add favorite from star button ───────────────────────────────────
    // When successMessage is set, it means a favorite was added successfully.
    // Navigate to FavoritesScreen to show the success message.
    LaunchedEffect(favoritesUiState.successMessage) {
        if (favoritesUiState.successMessage != null && currentScreen == Screen.READER) {
            currentScreen = Screen.FAVORITES
        }
    }

    // ── Reload translation when page changes while in translation mode ────────
    // ── Reload translation when page or language changes while in translation mode ────────
    LaunchedEffect(readerState.currentPage, showTranslationSheet, translationLanguage) {
        if (showTranslationSheet) {
            translationVm.loadPageTranslation(readerState.currentPage)
        }
    }

    // ── Translation → page navigation ────────────────────────────────────────
    LaunchedEffect(translationNavPage) {
        val page = translationNavPage ?: return@LaunchedEffect
        readerVm.requestPage(page)
        showSingleAyatSheet = false
        showTranslationSheet = false
        currentScreen = Screen.READER
        translationVm.onOpenPageHandled()
    }

    // ── Navigation VM page routing ────────────────────────────────────────────
    // NavigationViewModel.navigateToPage routes surat/juz/go-to selections to the reader.
    val navDestinationPage = navigationState.navigateToPage
    LaunchedEffect(navDestinationPage) {
        val page = navDestinationPage ?: return@LaunchedEffect
        readerVm.requestPage(page)
        currentScreen = Screen.READER
        navigationVm.consumeNavigation()
    }

    // ── Derive surat/juz helpers from loaded index ────────────────────────────
    val suratInfoForPage: (Int) -> com.quranku.app.domain.model.SuratInfo? = remember(readerState.currentPage, indexLoaded) {
        { page ->
            if (!indexLoaded) {
                null
            } else {
                val index = app.quranIndexRepository
                val ayats = index.ayatsOnPage(page)
                if (ayats.isNotEmpty()) {
                    val firstSurat = ayats.minByOrNull { it.surat }?.surat ?: 1
                    index.surats().getOrNull(firstSurat - 1)
                } else null
            }
        }
    }

    val juzInfoForPage: (Int) -> com.quranku.app.domain.model.JuzInfo? = remember(readerState.currentPage, indexLoaded) {
        { page ->
            if (!indexLoaded) {
                null
            } else {
                val index = app.quranIndexRepository
                index.juzFolderForPage(page).getOrNull()?.let { juzNumber ->
                    index.juzList().getOrNull(juzNumber - 1)
                }
            }
        }
    }

    // ── Screen rendering ──────────────────────────────────────────────────────
    when (currentScreen) {
        Screen.HOME -> {
            HomeScreen(
                statisticsViewModel = statisticsVm,
                bookmarkViewModel   = bookmarkVm,
                lastPage            = readerState.currentPage,
                isDarkMode          = darkModeEnabled,
                onContinueReading   = { currentScreen = Screen.READER },
                onJuzClick          = { currentScreen = Screen.SURAT_JUZ },
                onGoToClick         = { showGoToSheet = true },
                onSearchClick       = { currentScreen = Screen.SEARCH },
                onBookmarksClick    = { currentScreen = Screen.BOOKMARKS },
                onFavoritesClick    = { currentScreen = Screen.FAVORITES },
                onSyncClick         = {},
                onSettingsClick     = { showSettingsSheet = true },
                onHelpClick         = {},
                onAboutClick        = {},
                pageInfoProvider    = { page ->
                    if (!indexLoaded) {
                        null
                    } else {
                        val index = app.quranIndexRepository
                        val ayats = index.ayatsOnPage(page)
                        if (ayats.isNotEmpty()) {
                            val surat = ayats.first().surat
                            val firstAyat = ayats.first().ayat
                            val lastAyat = ayats.last().ayat
                            val suratName = index.surats().getOrNull(surat - 1)?.transliteratedName ?: "Unknown"
                            val ayahRange = if (firstAyat == lastAyat) {
                                firstAyat.toString()
                            } else {
                                "$firstAyat-$lastAyat"
                            }
                            com.quranku.app.ui.screens.PageInfo(
                                surahName = suratName,
                                ayahRange = ayahRange,
                                pageNumber = page
                            )
                        } else {
                            null
                        }
                    }
                }
            )
        }

        Screen.READER -> {
            BackHandler { currentScreen = Screen.HOME }
            
            // Handle star button: check if page is favorited, show dialog if not
            val onStarClick = {
                if (favoritesVm.isPageFavorited(readerState.currentPage)) {
                    // Already favorited, just show the favorites list
                    currentScreen = Screen.FAVORITES
                } else {
                    // Not favorited, ask user if they want to add it
                    showAddFavoriteDialog = true
                }
            }
            
            ReaderScreen(
                readerViewModel        = readerVm,
                suratInfoForPage       = suratInfoForPage,
                juzInfoForPage         = juzInfoForPage,
                surahNames             = surahNames,
                loadedBitmap           = loadedBitmap,
                isLoading              = isPageLoading,
                showTranslation        = showTranslationSheet,
                translationViewModel   = translationVm,
                onBookmarkClick        = {
                    showBookmarkChecklist = true
                },
                onTranslationClick     = {
                    if (showTranslationSheet) {
                        showTranslationSheet = false
                    } else {
                        translationVm.loadPageTranslation(readerState.currentPage)
                        showTranslationSheet = true
                    }
                },
                onSearchClick          = { currentScreen = Screen.SEARCH },
                onSuratJuzClick        = { currentScreen = Screen.SURAT_JUZ },
                onGoToClick            = { showGoToSheet = true },
                onAddStaticBookmarkClick = {
                    showBookmarkAddSheet = BookmarkSheetAction.AddUser(readerState.currentPage)
                },
                onSetTilawahClick      = {
                    showBookmarkAddSheet = BookmarkSheetAction.SetTilawah(readerState.currentPage)
                },
                onEditionClick         = { showEditionSheet = true },
                onSettingsClick        = { showSettingsSheet = true },
                onStarButtonClick      = onStarClick,
                isPageFavorited        = favoritesVm.isPageFavorited(readerState.currentPage),
                isPageBookmarked       = bookmarkVm.isTilawahPage(readerState.currentPage),
                favoritesAddError      = favoritesUiState.addError,
                onClearFavoritesError  = { favoritesVm.clearAddError() },
            )
        }

        Screen.FAVORITES -> {
            BackHandler { currentScreen = Screen.READER }
            FavoritesScreen(
                viewModel = favoritesVm,
                onNavigate = { page ->
                    readerVm.requestPage(page)
                    currentScreen = Screen.READER
                },
                onDismiss = { currentScreen = Screen.READER }
            )
        }

        Screen.BOOKMARKS -> {
            BackHandler { currentScreen = Screen.READER }
            BookmarksListScreen(
                uiState      = bookmarkUiState,
                onNavigate   = { entry -> bookmarkVm.navigateToBookmark(entry) },
                onRename     = { entry ->
                    showBookmarkAddSheet = BookmarkSheetAction.Rename(entry)
                },
                onDeleteUser = { id -> bookmarkVm.deleteUserBookmark(id) },
                onAddUser    = {
                    // Get current page from reader state
                    showBookmarkAddSheet = BookmarkSheetAction.AddUser(readerState.currentPage)
                },
                onDismiss    = { currentScreen = Screen.READER },
                onLimitShown = { bookmarkVm.clearLimitReached() }
            )
        }

        Screen.SURAT_JUZ -> {
            BackHandler { currentScreen = Screen.READER }
            SuratJuzScreen(
                navigationViewModel = navigationVm,
                onNavigated         = { currentScreen = Screen.READER },
                modifier            = Modifier.fillMaxSize()
            )
        }

        Screen.SEARCH -> {
            SearchScreen(
                searchViewModel = searchVm,
                onResultSelected = { surat, ayat, _ ->
                    translationVm.loadSingleAyat(surat, ayat)
                    showSingleAyatSheet = true
                },
                onNavigateUp = { currentScreen = Screen.READER },
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    // ── Overlay sheets ────────────────────────────────────────────────────────

    // Single-ayat translation sheet (from search results — Requirement 6.6, 8.2)
    if (showSingleAyatSheet) {
        SingleAyatTranslationSheet(
            translationViewModel = translationVm,
            onOpenPage = { page ->
                readerVm.requestPage(page)
                showSingleAyatSheet = false
                currentScreen = Screen.READER
                translationVm.onOpenPageHandled()
            },
            onDismiss = { showSingleAyatSheet = false }
        )
    }

    // Go-to sheet (Requirement 5.1–5.5)
    if (showGoToSheet) {
        GoToAyatSheet(
            pageForAyat = { surat, ayat ->
                app.quranIndexRepository.pageForAyat(surat, ayat).getOrNull()
            },
            firstAyatOnPage = { page ->
                val ayats = app.quranIndexRepository.ayatsOnPage(page)
                if (ayats.isNotEmpty()) {
                    val first = ayats.first()
                    Triple(first.surat, first.ayat, page)
                } else null
            },
            maxAyatForSurat = { surat ->
                app.quranIndexRepository.maxAyat(surat)
            },
            surahNames = surahNames,
            onGoToPage = { page ->
                readerVm.requestPage(page)
                currentScreen = Screen.READER
                showGoToSheet = false
            },
            onDismissRequest = {
                showGoToSheet = false
            }
        )
    }

    // Edition selector sheet (Requirement 9.1–9.4)
    if (showEditionSheet) {
        EditionSelectorSheet(
            availableEditions  = availableEditions,
            activeEdition      = readerState.edition,
            onEditionSelected  = { edition ->
                readerVm.switchEdition(edition)
                showEditionSheet = false
            },
            onDismissRequest   = { showEditionSheet = false }
        )
    }

    // Settings sheet
    if (showSettingsSheet) {
        SettingsSheet(
            translationLanguage = translationLanguage,
            lockOrientation = lockOrientation,
            landscapeOrientation = landscapeOrientation,
            darkModeEnabled = darkModeEnabled,
            onTranslationLanguageChanged = { lang ->
                scope.launch { app.settingsRepository.setTranslationLanguage(lang) }
            },
            onLockOrientationChanged = { enabled ->
                scope.launch { app.settingsRepository.setLockOrientation(enabled) }
            },
            onLandscapeOrientationChanged = { enabled ->
                scope.launch { app.settingsRepository.setLandscapeOrientation(enabled) }
            },
            onDarkModeChanged = { enabled ->
                scope.launch { app.settingsRepository.setDarkMode(enabled) }
            },
            onDismissRequest = { showSettingsSheet = false }
        )
    }

    // Bookmark add/rename sheet (shared for all action types)
    showBookmarkAddSheet?.let { action ->
        BookmarkAddRenameSheet(
            action    = action,
            onSave    = { name ->
                when (action) {
                    is BookmarkSheetAction.SetTilawah ->
                        bookmarkVm.setTilawahBookmark(action.page, name)
                    is BookmarkSheetAction.AddUser    ->
                        bookmarkVm.addUserBookmark(action.page, name)
                    is BookmarkSheetAction.Rename     ->
                        bookmarkVm.renameBookmark(action.entry.id, action.entry.type, name)
                    is BookmarkSheetAction.SetBookmarksForPage -> Unit  // Not used for this sheet
                }
                showBookmarkAddSheet = null
            },
            onDismiss = { showBookmarkAddSheet = null }
        )
    }

    // Bookmark checklist sheet — set bookmarks for current page
    if (showBookmarkChecklist) {
        BookmarkChecklistSheet(
            page = readerState.currentPage,
            bookmarks = bookmarkUiState.bookmarks,
            onSetTilawah = { page ->
                bookmarkVm.setTilawahBookmark(page)
            },
            onUpdateUserPage = { bookmarkId, page ->
                bookmarkVm.moveUserBookmark(bookmarkId, page)
            },
            onDismiss = { showBookmarkChecklist = false }
        )
    }

    // Add favorite confirmation dialog
    if (showAddFavoriteDialog) {
        AlertDialog(
            onDismissRequest = { showAddFavoriteDialog = false },
            title = { Text("Add to Favorites") },
            text = { Text("Add page ${readerState.currentPage} to your favorites?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        favoritesVm.addFavorite(readerState.currentPage)
                        showAddFavoriteDialog = false
                    }
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        // Show favorites list instead
                        showAddFavoriteDialog = false
                        currentScreen = Screen.FAVORITES
                    }
                ) {
                    Text("View Favorites")
                }
            }
        )
    }
}
