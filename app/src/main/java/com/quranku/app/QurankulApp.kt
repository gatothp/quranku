package com.quranku.app

import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.quranku.app.R
import com.quranku.app.ui.screens.AboutScreen
import com.quranku.app.ui.screens.AudioRangeSheet
import com.quranku.app.ui.screens.PageAyatRange
import com.quranku.app.ui.screens.BookmarkAddRenameSheet
import com.quranku.app.ui.screens.BookmarkChecklistSheet
import com.quranku.app.ui.screens.BookmarkSheetAction
import com.quranku.app.ui.screens.BookmarksListScreen
import com.quranku.app.ui.screens.EditionSelectorSheet
import com.quranku.app.ui.screens.FavoritesScreen
import com.quranku.app.ui.screens.GoToAyatSheet
import com.quranku.app.ui.screens.HelpScreen
import com.quranku.app.ui.screens.HomeScreen
import com.quranku.app.ui.screens.LastReadScreen
import com.quranku.app.ui.screens.ReaderScreen
import com.quranku.app.ui.screens.SearchScreen
import com.quranku.app.ui.screens.SetupScreen
import com.quranku.app.ui.screens.SettingsSheet
import com.quranku.app.ui.screens.SingleAyatTranslationSheet
import com.quranku.app.ui.screens.WhatsNewDialog
import com.quranku.app.ui.screens.SuratJuzScreen
import com.quranku.app.domain.model.AyatRef
import com.quranku.app.domain.model.RangePlaybackConfig
import com.quranku.app.util.LocaleManager
import com.quranku.app.viewmodel.AudioViewModel
import com.quranku.app.viewmodel.BookmarkViewModel
import com.quranku.app.viewmodel.FavoritesViewModel
import com.quranku.app.viewmodel.LastReadViewModel
import com.quranku.app.viewmodel.LongPressAyatViewModel
import com.quranku.app.viewmodel.NavigationViewModel
import com.quranku.app.viewmodel.ReaderViewModel
import com.quranku.app.viewmodel.SearchViewModel
import com.quranku.app.viewmodel.SetupViewModel
import com.quranku.app.viewmodel.StatisticsViewModel
import com.quranku.app.viewmodel.SyncViewModel
import com.quranku.app.viewmodel.TranslationViewModel
import com.quranku.app.viewmodel.TodayProgressViewModel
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
    SETUP,
    HOME,
    READER,
    FAVORITES,
    BOOKMARKS,
    SURAT_JUZ,
    SEARCH,
    LAST_READ,
    ABOUT,
    HELP,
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
    val longPressVm: LongPressAyatViewModel = viewModel(factory = factory)
    val lastReadVm: LastReadViewModel     = viewModel(factory = factory)
    val audioVm: AudioViewModel           = viewModel(factory = factory)
    val syncVm: SyncViewModel             = viewModel(factory = factory)
    // ── Collect key VM states ─────────────────────────────────────────────────
    val readerState      by readerVm.uiState.collectAsState()
    val bookmarkUiState  by bookmarkVm.uiState.collectAsState()
    val navigationState  by navigationVm.uiState.collectAsState()
    val favoritesUiState by favoritesVm.uiState.collectAsState()
    val surahNames       by navigationVm.surahNames.collectAsState()
    val bookmarkNavPage  by bookmarkVm.navigateToPage.collectAsState()
    val favoritesNavAyat by favoritesVm.navigateToAyat.collectAsState()
    val translationNavPage by translationVm.openPage.collectAsState()

    // ── Orientation settings ──────────────────────────────────────────────────
    val lockOrientation by app.settingsRepository.lockOrientation.collectAsState(initial = false)
    val landscapeOrientation by app.settingsRepository.landscapeOrientation.collectAsState(initial = false)
    val translationLanguage by app.settingsRepository.translationLanguage.collectAsState(initial = "id")
    val darkModeEnabled by app.settingsRepository.darkMode.collectAsState(initial = false)
    val arabicFontSize by app.settingsRepository.arabicFontSize.collectAsState(initial = 18f)
    val translationFontSize by app.settingsRepository.translationFontSize.collectAsState(initial = 14f)
    val reciterKey by app.settingsRepository.reciterKey.collectAsState(initial = "Alafasy_128kbps")
    val targetPagesPerDay by app.settingsRepository.targetPagesPerDay.collectAsState(initial = 10)
    // App display language: read once — AppCompatDelegate.setApplicationLocales() recreates
    // the Activity when changed, so this always reflects the current choice on recomposition.
    val appLanguage = remember { LocaleManager.current() }
    val audioPlaybackState by audioVm.playbackState.collectAsState()
    val rangePlaybackState by audioVm.rangePlaybackState.collectAsState()
    val syncState          by syncVm.syncState.collectAsState()
    val statsState         by statisticsVm.uiState.collectAsState()
    
    // Create a ViewModel instance for today's progress adjustment
    val todayProgressVm: TodayProgressViewModel = viewModel(factory = factory)
    val todayProgressState by todayProgressVm.uiState.collectAsState()

    // ── Setup / first-run ─────────────────────────────────────────────────────
    val setupVm: SetupViewModel = viewModel(factory = factory)
    val setupUiState by setupVm.uiState.collectAsState()

    // Connect TodayProgressViewModel to StatisticsViewModel so stats refresh when progress changes
    LaunchedEffect(Unit) {
        todayProgressVm.setStatisticsViewModel(statisticsVm)
    }    // Apply orientation lock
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
    var currentScreen by rememberSaveable { mutableStateOf(Screen.SETUP) }

    // Navigate out of setup when complete (or when already set up on a re-launch)
    LaunchedEffect(setupUiState.phase) {
        if (setupUiState.phase == com.quranku.app.viewmodel.SetupPhase.DONE &&
            currentScreen == Screen.SETUP
        ) {
            currentScreen = Screen.HOME
        }
    }

    // ── Overlay visibility flags ──────────────────────────────────────────────
    var showTranslationSheet  by remember { mutableStateOf(false) }
    var showGoToSheet         by remember { mutableStateOf(false) }
    var showEditionSheet      by remember { mutableStateOf(false) }
    var showSingleAyatSheet   by remember { mutableStateOf(false) }
    var showSettingsSheet     by remember { mutableStateOf(false) }
    var showBookmarkAddSheet  by remember { mutableStateOf<BookmarkSheetAction?>(null) }
    var showBookmarkChecklist by remember { mutableStateOf(false) }
    var showRangeSheet        by remember { mutableStateOf(false) }

    // ── Index loading guard ───────────────────────────────────────────────────
    // The QuranIndexRepository requires load() to be awaited before any query method
    // is called. We track this with a flag so suratInfoForPage/juzInfoForPage are only
    // invoked after the index is ready.
    var indexLoaded by remember { mutableStateOf(false) }

    // ── Available editions state (loaded once) ────────────────────────────────
    var availableEditions by remember { mutableStateOf(listOf<String>()) }
    LaunchedEffect(setupUiState.phase) {
        // The quran index (and editions list) can only be loaded after setup completes,
        // because quran_index.json lives in the PAD 'quran_assets' pack.
        // For returning users the phase resolves to DONE in < 100 ms, so the delay is imperceptible.
        if (setupUiState.phase == com.quranku.app.viewmodel.SetupPhase.DONE) {
            app.quranIndexRepository.load()
            indexLoaded = true
            navigationVm.onSetupComplete()
            val editions = app.pageImageRepository.availableEditions()
            availableEditions = editions
        }
    }

    // ── Page image loading ────────────────────────────────────────────────────
    var loadedBitmap   by remember { mutableStateOf<ImageBitmap?>(null) }
    var isPageLoading  by remember { mutableStateOf(false) }

    // Reload the page bitmap whenever currentPage, edition, or indexLoaded changes.
    // indexLoaded is included as a key so the effect re-runs once the index is ready
    // (e.g. returning from setup). The early-return guard prevents loadPage() from
    // being called before load() has been awaited — PageImageRepositoryImpl calls
    // juzFolderForPage() on the bundled-assets fallback path which requires requireIndex().
    LaunchedEffect(readerState.currentPage, readerState.edition, indexLoaded) {
        if (!indexLoaded) return@LaunchedEffect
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

    // ── Dismiss ayat context menu when page changes (Requirement 10.5) ────────
    LaunchedEffect(readerState.currentPage) {
        longPressVm.onDismiss()
    }

    // ── React to last page changes from sync (remote device changed page) ─────
    val syncedLastPage by app.settingsRepository.lastPage.collectAsState(initial = null)
    LaunchedEffect(syncedLastPage) {
        val page = syncedLastPage ?: return@LaunchedEffect
        // Only navigate if it differs from current page AND we're not the ones who set it
        // (readerState.currentPage changing triggers setLastPage, which triggers this —
        // compare against reader state to avoid echo loop)
        if (page != readerState.currentPage && page in 1..604) {
            readerVm.requestPage(page)
        }
    }
    LaunchedEffect(readerState.currentPage) {
        // Reload stats — a Tilawah advance may have just been recorded
        statisticsVm.loadStats()
        // Sync last page to Firestore so other devices follow along
        if (syncState.isSignedIn) {
            syncVm.triggerLastPageSync(readerState.currentPage)
        }
    }

    // Save last-read page only when the user exits the reader, not on every page flip.
    // e.g. reading pages 18→22 then leaving records page 22, keeping existing entries intact.
    val previousScreen = remember { mutableStateOf(currentScreen) }
    LaunchedEffect(currentScreen) {
        val prev = previousScreen.value
        previousScreen.value = currentScreen
        if (prev == Screen.READER && currentScreen != Screen.READER) {
            lastReadVm.save(readerState.currentPage)
        }
    }

    // ── Last Read → Reader navigation ─────────────────────────────────────────
    val lastReadNavPage by lastReadVm.navigateToPage.collectAsState()
    LaunchedEffect(lastReadNavPage) {
        val page = lastReadNavPage ?: return@LaunchedEffect
        readerVm.requestPage(page)
        currentScreen = Screen.READER
        lastReadVm.onNavigationHandled()
    }

    // ── Bookmark → Reader navigation ──────────────────────────────────────────
    LaunchedEffect(bookmarkNavPage) {
        val page = bookmarkNavPage ?: return@LaunchedEffect
        readerVm.requestPage(page)
        currentScreen = Screen.READER
        bookmarkVm.onNavigationHandled()
    }

    // ── Favorites → Reader navigation (via ayat → page resolution) ────────────
    LaunchedEffect(favoritesNavAyat) {
        val ref = favoritesNavAyat ?: return@LaunchedEffect
        val page = app.quranIndexRepository.pageForAyat(ref.surat, ref.ayat).getOrNull()
        if (page != null) {
            readerVm.requestPage(page)
            currentScreen = Screen.READER
        }
        favoritesVm.onNavigationHandled()
    }

    // ── Reload stats when sync status changes or remote stats are applied ────
    val statsRefreshTrigger by syncVm.statsRefreshTrigger.collectAsState()
    LaunchedEffect(statsRefreshTrigger) {
        android.util.Log.d("QurankulApp", "statsRefreshTrigger changed to: $statsRefreshTrigger, reloading stats...")
        statisticsVm.loadStats()
    }

    // ── Re-pull remote data whenever the app returns to the foreground ────────
    // Firestore snapshot listeners can be paused/torn down while the app is
    // backgrounded, so a device that was in the background may show stale stats
    // after another device reads. Pulling on ON_RESUME guarantees we catch up
    // with other devices' contributions on every foreground.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                syncVm.pullDataOnResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // ── Periodic foreground refresh of reading stats ─────────────────────────
    // ── What's New dialog ─────────────────────────────────────────────────────
    val lastSeenVersion by app.settingsRepository.lastSeenVersion.collectAsState(initial = null)
    val currentVersion = remember { com.quranku.app.BuildConfig.VERSION_NAME }

    if (lastSeenVersion != null && lastSeenVersion != currentVersion) {
        WhatsNewDialog(
            currentVersion    = currentVersion,
            lastSeenVersion   = lastSeenVersion!!,
            onDismiss         = {
                scope.launch { app.settingsRepository.setLastSeenVersion(currentVersion) }
            },
        )
    }

    // ── Google Sign-In launcher (legacy API — reliable on all Android devices) ──
    val signInLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        syncVm.handleSignInResult(result.data)
    }

    // ── Show sign-in errors as a Toast so the actual failure reason is visible ──
    LaunchedEffect(syncState.errorMessage) {
        val msg = syncState.errorMessage ?: return@LaunchedEffect
        android.widget.Toast.makeText(context, "Sign-in error: $msg", android.widget.Toast.LENGTH_LONG).show()
        syncVm.clearError()
    }

    // ON_RESUME doesn't fire when two devices are both kept awake (looking at one
    // device doesn't background the other), and OEM battery management can freeze
    // the live listener. Polling the reading-stats collection on a short interval
    // while signed in guarantees the displayed total converges across devices.
    LaunchedEffect(syncState.isSignedIn) {
        if (syncState.isSignedIn) {
            while (true) {
                kotlinx.coroutines.delay(12_000)
                syncVm.refreshReadingStatsFromRemote()
            }
        }
    }
    // ── Sync: upload bookmarks whenever they change ───────────────────────────
    // Guard: skip if the change was caused by incoming remote data (avoid echo).
    LaunchedEffect(bookmarkUiState.bookmarks) {
        if (syncState.isSignedIn && !syncVm.isApplyingRemoteData()) {
            syncVm.triggerBookmarkSync()
            // Also refresh stats because bookmark changes might have triggered reading events
            // (only if NOT applying remote data to avoid overwriting synced stats)
            statisticsVm.refreshStats()
        }
    }

    // ── Sync: upload reading stats whenever stats change (Tilawah advance) ───
    // statsState updates immediately after recordReadingEvent(), making this
    // the most reliable trigger — it fires even if bookmarks didn't change.
    // Guard: skip if the change was caused by incoming remote data (avoid echo).
    LaunchedEffect(statsState.daily, statsState.monthly) {
        if (syncState.isSignedIn && !syncVm.isApplyingRemoteData()) {
            syncVm.triggerReadingStatsSync()
        }
    }

    // ── Sync: upload favorites whenever they change ───────────────────────────
    // Guard: skip if the change was caused by incoming remote data (avoid echo).
    LaunchedEffect(favoritesUiState.favorites) {
        if (syncState.isSignedIn && !syncVm.isApplyingRemoteData()) {
            syncVm.triggerFavoriteSync()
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
                syncState           = syncState,
                onSignInClick       = { signInLauncher.launch(syncVm.getSignInIntent(context)) },
                onSignOutClick      = { syncVm.signOut() },
                onContinueReading   = { currentScreen = Screen.READER },
                onLastReadClick     = { currentScreen = Screen.LAST_READ },
                onJuzClick          = { currentScreen = Screen.SURAT_JUZ },
                onGoToClick         = { showGoToSheet = true },
                onSearchClick       = { currentScreen = Screen.SEARCH },
                onBookmarksClick    = { currentScreen = Screen.BOOKMARKS },
                onFavoritesClick    = { currentScreen = Screen.FAVORITES },
                onSyncClick         = {},
                onSettingsClick     = { showSettingsSheet = true },
                onHelpClick         = { currentScreen = Screen.HELP },
                onAboutClick        = { currentScreen = Screen.ABOUT },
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
                            val juzNumber = index.juzFolderForPage(page).getOrNull() ?: 1
                            com.quranku.app.ui.screens.PageInfo(
                                surahName = suratName,
                                ayahRange = ayahRange,
                                pageNumber = page,
                                juzNumber = juzNumber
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
            
            // Handle star button: navigate to favorites list directly
            val onStarClick = {
                currentScreen = Screen.FAVORITES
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
                arabicFontSize         = arabicFontSize,
                translationFontSize    = translationFontSize,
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
                onRotateScreenClick    = {
                    scope.launch {
                        // Enable orientation lock when user manually rotates, then toggle landscape
                        app.settingsRepository.setLockOrientation(true)
                        app.settingsRepository.setLandscapeOrientation(!landscapeOrientation)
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
                isPageFavorited        = false,
                isPageBookmarked       = bookmarkUiState.bookmarks.any { it.page == readerState.currentPage },
                favoritesAddError      = favoritesUiState.addError,
                onClearFavoritesError  = { favoritesVm.clearAddError() },
                longPressAyatViewModel     = longPressVm,
                onAyatTranslationRequest   = { surat, ayat ->
                    translationVm.loadSingleAyat(surat, ayat)
                    showSingleAyatSheet = true
                },
                bboxRepository         = app.bboxRepository,
                audioPlaybackState     = audioPlaybackState,
                onPlayAyatAudio        = { surat, ayat -> audioVm.playAyat(surat, ayat) },
                rangePlaybackState     = rangePlaybackState,
                onOpenRangeSheet       = { showRangeSheet = true },
                onStopRange            = { audioVm.stopRange() },
            )        }

        Screen.FAVORITES -> {
            BackHandler { currentScreen = Screen.HOME }
            FavoritesScreen(
                viewModel = favoritesVm,
                onNavigate = { ref ->
                    scope.launch {
                        val page = app.quranIndexRepository.pageForAyat(ref.surat, ref.ayat).getOrNull()
                        if (page != null) {
                            readerVm.requestPage(page)
                            currentScreen = Screen.READER
                        }
                    }
                },
                onDismiss = { currentScreen = Screen.READER }
            )
        }

        Screen.BOOKMARKS -> {
            BackHandler { currentScreen = Screen.HOME }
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
            BackHandler { currentScreen = Screen.HOME }
            SuratJuzScreen(
                navigationViewModel = navigationVm,
                onNavigated         = { currentScreen = Screen.READER },
                modifier            = Modifier.fillMaxSize()
            )
        }

        Screen.SEARCH -> {
            BackHandler { currentScreen = Screen.HOME }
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

        Screen.LAST_READ -> {
            BackHandler { currentScreen = Screen.HOME }
            LastReadScreen(
                viewModel = lastReadVm,
                pageInfoProvider = { page ->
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
                },
                onNavigate = { page ->
                    readerVm.requestPage(page)
                    currentScreen = Screen.READER
                },
                onDismiss = { currentScreen = Screen.HOME }
            )
        }

        Screen.ABOUT -> {
            BackHandler { currentScreen = Screen.HOME }
            AboutScreen(
                onDismiss = { currentScreen = Screen.HOME },
                modifier  = Modifier.fillMaxSize(),
            )
        }

        Screen.HELP -> {
            BackHandler { currentScreen = Screen.HOME }
            HelpScreen(
                onDismiss = { currentScreen = Screen.HOME },
                modifier  = Modifier.fillMaxSize(),
            )
        }

        Screen.SETUP -> {
            SetupScreen(
                uiState             = setupUiState,
                onToggleTranslation = { packName, selected ->
                    setupVm.toggleTranslation(packName, selected)
                },
                onRetryAssets       = { setupVm.retryAssetsDownload() },
                onProceed           = { setupVm.proceed() },
                modifier            = Modifier.fillMaxSize(),
            )
        }
    }

    // ── Overlay sheets ────────────────────────────────────────────────────────

    // Single-ayat translation sheet (from search results — Requirement 6.6, 8.2)
    if (showSingleAyatSheet) {
        SingleAyatTranslationSheet(
            translationViewModel = translationVm,
            arabicFontSize = arabicFontSize,
            translationFontSize = translationFontSize,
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
            appLanguage = appLanguage,
            translationLanguage = translationLanguage,
            darkModeEnabled = darkModeEnabled,
            arabicFontSize = arabicFontSize,
            translationFontSize = translationFontSize,
            reciterKey = reciterKey,
            targetPagesPerDay = targetPagesPerDay,
            currentDailyProgress = statsState.daily,
            currentWeeklyProgress = statsState.weekly,
            currentMonthlyProgress = statsState.monthly,
            onAppLanguageChanged = { language ->
                LocaleManager.apply(language)
                // Force Activity recreation to apply new locale
                activity?.recreate()
            },
            onTranslationLanguageChanged = { lang ->
                scope.launch { app.settingsRepository.setTranslationLanguage(lang) }
            },
            onDarkModeChanged = { enabled ->
                scope.launch { app.settingsRepository.setDarkMode(enabled) }
            },
            onArabicFontSizeChanged = { size ->
                scope.launch { app.settingsRepository.setArabicFontSize(size) }
            },
            onTranslationFontSizeChanged = { size ->
                scope.launch { app.settingsRepository.setTranslationFontSize(size) }
            },
            onReciterKeyChanged = { key ->
                scope.launch { app.settingsRepository.setReciterKey(key) }
            },
            onTargetPagesPerDayChanged = { pages ->
                scope.launch { app.settingsRepository.setTargetPagesPerDay(pages) }
            },
            onCurrentDailyProgressChanged = { newProgress ->
                todayProgressVm.adjustTodayProgress(newProgress)
            },
            onWeeklyProgressChanged = { newProgress ->
                todayProgressVm.adjustWeeklyProgress(newProgress)
            },
            onMonthlyProgressChanged = { newProgress ->
                todayProgressVm.adjustMonthlyProgress(newProgress)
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
            onUndoTilawah = { currentPage, originalPage ->
                bookmarkVm.undoTilawahMove(currentPage, originalPage)
            },
            onUpdateUserPage = { bookmarkId, page ->
                bookmarkVm.moveUserBookmark(bookmarkId, page)
            },
            onDismiss = { showBookmarkChecklist = false }
        )
    }

    // Audio range playback sheet
    if (showRangeSheet) {
        AudioRangeSheet(
            suratNames         = surahNames,
            maxAyatForSurat    = { surat -> app.quranIndexRepository.maxAyat(surat) },
            currentPage        = readerState.currentPage,
            pageAyatRange      = { page ->
                if (!indexLoaded) null
                else {
                    val ayats = app.quranIndexRepository.ayatsOnPage(page)
                    if (ayats.isEmpty()) null
                    else {
                        val first = ayats.first()
                        val last  = ayats.last()
                        PageAyatRange(
                            fromSurat = first.surat,
                            fromAyat  = first.ayat,
                            toSurat   = last.surat,
                            toAyat    = last.ayat,
                        )
                    }
                }
            },
            rangePlaybackState = rangePlaybackState,
            onPlay             = { config -> 
                audioVm.playRange(config)
                showRangeSheet = false
            },
            onStop             = { audioVm.stopRange() },
            onDismiss          = { showRangeSheet = false },
        )
    }
}
