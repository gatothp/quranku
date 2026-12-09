package com.quranku.app.ui.screens

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import com.quranku.app.R
import com.quranku.app.domain.model.AyatBbox
import com.quranku.app.domain.model.AudioPlaybackState
import com.quranku.app.domain.model.BoundaryHint
import com.quranku.app.domain.model.ImageRenderParams
import com.quranku.app.domain.model.JuzInfo
import com.quranku.app.domain.model.RangePlaybackState
import com.quranku.app.domain.model.SuratInfo
import com.quranku.app.domain.repository.BboxRepository
import com.quranku.app.ui.theme.DarkReadingMode
import com.quranku.app.viewmodel.AyatContextMenuState
import com.quranku.app.viewmodel.FavoriteActionResult
import com.quranku.app.viewmodel.LongPressAyatViewModel
import com.quranku.app.viewmodel.PendingFavoriteAdd
import com.quranku.app.viewmodel.PageTranslationUiState
import com.quranku.app.viewmodel.ReaderViewModel
import com.quranku.app.viewmodel.SwipeDirection
import com.quranku.app.viewmodel.TranslationViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Main reader screen composable.
 *
 * Displays the Quran page image full-bleed below a permanently visible [TopAppBar].
 *
 * **Orientation-specific layout rules** (Requirements 10.1, 10.2):
 *   - *Portrait*: the whole page image is fit within the screen ([ContentScale.Fit]).
 *   - *Landscape*: the page is scaled to full screen width ([ContentScale.FillWidth])
 *     inside a vertical scroll container so the reader can scroll through the taller page.
 *
 * **Dark-mode color inversion** is applied via [DarkReadingMode.colorFilterFor] /
 * [DarkReadingMode.pageBackgroundFor] (Requirements 11.1, 11.2, 11.3).
 *
 * **Swipe gestures** (≥ 20 % of viewer width) call [ReaderViewModel.onSwipe]
 * (Requirements 2.1–2.5).
 *
 * **Boundary and load-error feedback** are shown as snackbars (Requirements 2.3, 2.4, 1.4).
 *
 * Requirements: 1.1, 1.4, 2.1, 2.2, 2.3, 2.4, 2.5, 9.6, 10.1, 10.2, 10.3, 10.4, 11.1, 11.2, 11.3
 *
 * @param readerViewModel           The [ReaderViewModel] driving the reader state.
 * @param suratInfoForPage          Returns the [SuratInfo] for the first surat on [page], or null.
 * @param juzInfoForPage            Returns the [JuzInfo] for the juz that contains [page], or null.
 * @param loadedBitmap              The currently loaded page [ImageBitmap], or null while loading.
 * @param isLoading                 True while the page image is being decoded.
 * @param onBack                    Called when the leading back arrow is pressed.
 * @param onBookmarkClick           Called when the bookmark ribbon icon is tapped.
 * @param onTranslationClick        Called when the translation/globe icon is tapped.
 * @param onSearchClick             Called when the search icon is tapped.
 * @param onSuratJuzClick           Called when "Surat/Juz" overflow item is selected.
 * @param onGoToClick               Called when "Go to" overflow item is selected.
 * @param onAddStaticBookmarkClick  Called when "Add static bookmark" overflow item is selected.
 * @param onSetTilawahClick         Called when "Set tilawah bookmark" overflow item is selected.
 * @param onEditionClick            Called when "Edition selector" overflow item is selected.
 * @param onStarButtonClick         Called when the star button (add favorite) is tapped.
 * @param isPageFavorited           True if the current page is favorited.
 * @param isPageBookmarked          True if the current page has a Dynamic bookmark.
 * @param onAddFavoriteError        Called when adding a favorite fails (pass error message).
 * @param favoritesAddError         True when the last add favorite operation failed.
 * @param onRotateScreenClick       Called when the rotate screen button is tapped.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    readerViewModel: ReaderViewModel,
    suratInfoForPage: (Int) -> SuratInfo?,
    juzInfoForPage: (Int) -> JuzInfo?,
    surahNames: Map<Int, String>,
    loadedBitmap: ImageBitmap?,
    isLoading: Boolean,
    showTranslation: Boolean,
    translationViewModel: TranslationViewModel,
    arabicFontSize: Float = 18f,
    translationFontSize: Float = 14f,
    onBookmarkClick: () -> Unit,
    onTranslationClick: () -> Unit,
    onRotateScreenClick: () -> Unit,
    onSearchClick: () -> Unit,
    onSuratJuzClick: () -> Unit,
    onGoToClick: () -> Unit,
    onAddStaticBookmarkClick: () -> Unit,
    onSetTilawahClick: () -> Unit,
    onEditionClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onStarButtonClick: () -> Unit = {},
    isPageFavorited: Boolean = false,
    isPageBookmarked: Boolean = false,
    onAddFavoriteError: (String) -> Unit = {},
    favoritesAddError: Boolean = false,
    onClearFavoritesError: () -> Unit = {},
    longPressAyatViewModel: LongPressAyatViewModel? = null,
    onAyatTranslationRequest: (surat: Int, ayat: Int) -> Unit = { _, _ -> },
    bboxRepository: BboxRepository? = null,
    audioPlaybackState: AudioPlaybackState = AudioPlaybackState.Idle,
    onPlayAyatAudio: (surat: Int, ayat: Int) -> Unit = { _, _ -> },
    rangePlaybackState: RangePlaybackState = RangePlaybackState.Idle,
    onOpenRangeSheet: () -> Unit = {},
    onStopRange: () -> Unit = {},
) {
    val uiState by readerViewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val context = LocalContext.current

    // ── Localized strings resolved up-front so they can be used inside
    // LaunchedEffect coroutines and click-handler lambdas, which are not
    // @Composable contexts and cannot call stringResource() themselves.
    val lastPageMsg = stringResource(R.string.reader_last_page)
    val firstPageMsg = stringResource(R.string.reader_first_page)
    val loadErrorTemplate = stringResource(R.string.reader_load_error)
    val retryLabel = stringResource(R.string.action_retry)
    val favoriteSaveErrorMsg = stringResource(R.string.favorite_save_error)
    val favoriteAddedMsg = stringResource(R.string.favorite_added)
    val favoriteRemovedMsg = stringResource(R.string.favorite_removed)
    val shareChooserTitle = stringResource(R.string.share_chooser_title)
    val chatgptPromptTemplate = stringResource(R.string.chatgpt_tafsir_prompt)
    
    // Use the theme's onSurface colour so icons are always legible in both light and dark modes
    val iconTintColor = MaterialTheme.colorScheme.onSurface
    val iconColorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface)

    // ── Load bookmark and star images ─────────────────────────────────────────
    val starFilledBitmap = remember {
        try {
            context.assets.open("star-filled.png").use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        } catch (_: Exception) {
            null
        }
    }
    val starHollowBitmap = remember {
        try {
            context.assets.open("star-hollow.png").use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        } catch (_: Exception) {
            null
        }
    }
    val bookmarkFilledBitmap = remember {
        try {
            context.assets.open("bookmark-filled.png").use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        } catch (_: Exception) {
            null
        }
    }
    val bookmarkHollowBitmap = remember {
        try {
            context.assets.open("bookmark-hollow.png").use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        } catch (_: Exception) {
            null
        }
    }
    val rotateBitmap = remember {
        try {
            context.assets.open("rotate.png").use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        } catch (_: Exception) {
            null
        }
    }
    val moreBitmap = remember {
        try {
            context.assets.open("more.png").use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        } catch (_: Exception) {
            null
        }
    }

    // ── Top bar visibility (toggles on content tap) ───────────────────────────
    var topBarVisible by remember { mutableStateOf(true) }

    // ── Long-press: track Image composable layout for coordinate mapping ──────────
    var imageLayoutCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // Landscape scroll offset in pixels — must be added to touch Y before hit-testing
    var landscapeScrollOffsetPx by remember { mutableStateOf(0) }

    // Precomputed rendering parameters derived from imageLayoutCoords + bitmap aspect ratio.
    // Updated whenever the image layout changes. Used by both the hit-test and the overlay
    // so they always use the exact same scale/offset values.
    var imageRenderParams by remember { mutableStateOf<ImageRenderParams?>(null) }

    // Context menu state from LongPressAyatViewModel
    val menuState by (longPressAyatViewModel?.menuState ?: MutableStateFlow<AyatContextMenuState>(AyatContextMenuState.Hidden)).collectAsStateWithLifecycle()

    // Pending "add favorite" waiting for user to supply a label
    val pendingFavoriteAdd by (longPressAyatViewModel?.pendingFavoriteAdd ?: MutableStateFlow<PendingFavoriteAdd?>(null)).collectAsStateWithLifecycle()

    // ── Immersive mode: hide/show system bars in sync with top bar ────────────
    val view = LocalView.current
    LaunchedEffect(topBarVisible) {
        val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
        val controller = WindowCompat.getInsetsController(window, view)
        if (!topBarVisible) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // Restore system bars when leaving the reader
    DisposableEffect(Unit) {
        onDispose {
            val window = (view.context as? Activity)?.window ?: return@onDispose
            val controller = WindowCompat.getInsetsController(window, view)
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    // ── Swipe threshold in px ─────────────────────────────────────────────────
    val density = LocalDensity.current.density

    // ── Boundary snackbar (Requirements 2.3, 2.4) ────────────────────────────
    LaunchedEffect(uiState.boundaryHit) {
        val hint = uiState.boundaryHit ?: return@LaunchedEffect
        val message = when (hint) {
            BoundaryHint.LAST_PAGE  -> lastPageMsg
            BoundaryHint.FIRST_PAGE -> firstPageMsg
        }
        scope.launch {
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short
            )
        }
        readerViewModel.dismissBoundaryHint()
    }

    // ── Load-error snackbar with Retry (Requirements 1.4, 9.6) ───────────────
    LaunchedEffect(uiState.loadError) {
        val error = uiState.loadError ?: return@LaunchedEffect
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = loadErrorTemplate.format(error.page),
                actionLabel = retryLabel,
                duration = SnackbarDuration.Long
            )
            if (result == SnackbarResult.ActionPerformed) {
                readerViewModel.requestPage(uiState.currentPage)
            }
        }
        readerViewModel.dismissError()
    }

    // ── Add favorite error snackbar (Requirement 7.4) ──────────────────────
    LaunchedEffect(favoritesAddError) {
        if (favoritesAddError) {
            scope.launch {
                snackbarHostState.showSnackbar(favoriteSaveErrorMsg)
                onClearFavoritesError()
            }
        }
    }

    // ── Audio error snackbar ──────────────────────────────────────────────────
    LaunchedEffect(audioPlaybackState) {
        if (audioPlaybackState is AudioPlaybackState.Error) {
            scope.launch {
                snackbarHostState.showSnackbar(audioPlaybackState.message)
            }
        }
    }

    // ── Range audio error snackbar ────────────────────────────────────────────
    LaunchedEffect(rangePlaybackState) {
        if (rangePlaybackState is RangePlaybackState.Error) {
            scope.launch {
                snackbarHostState.showSnackbar(rangePlaybackState.message)
            }
        }
    }

    // ── Derive title and subtitle from current page ───────────────────────────
    val page         = uiState.currentPage
    val suratInfo    = suratInfoForPage(page)
    val juzInfo      = juzInfoForPage(page)

    // ── Active ayat highlight bboxes ──────────────────────────────────────────
    // Priority: long-press selection > single-ayat audio > range audio.
    // Recomputed whenever menu state, audio state, or page changes.
    val activeHighlightBboxes: List<AyatBbox> = remember(menuState, audioPlaybackState, rangePlaybackState, page) {
        val bboxes = bboxRepository?.bboxesForPage(page) ?: emptyList()
        when {
            // 1. Long-press context menu is showing: use its pre-resolved bboxes
            menuState is AyatContextMenuState.Visible ->
                (menuState as AyatContextMenuState.Visible).selectedBboxes
            // 2. Single-ayat playback (playing or downloading on this page)
            audioPlaybackState is AudioPlaybackState.Playing -> {
                val ref = (audioPlaybackState as AudioPlaybackState.Playing).ref
                bboxes.filter { it.surat == ref.surat && it.ayat == ref.ayat }
            }
            audioPlaybackState is AudioPlaybackState.Downloading -> {
                val ref = (audioPlaybackState as AudioPlaybackState.Downloading).ref
                bboxes.filter { it.surat == ref.surat && it.ayat == ref.ayat }
            }
            // 3. Range playback — highlight the currently playing/downloading ayat
            rangePlaybackState is RangePlaybackState.Playing -> {
                val rs = rangePlaybackState as RangePlaybackState.Playing
                bboxes.filter { it.surat == rs.currentSurat && it.ayat == rs.currentAyat }
            }
            else -> emptyList()
        }
    }
    val titleText    = suratInfo?.let { surahNames[it.number] ?: it.transliteratedName } ?: stringResource(R.string.reader_default_title)
    val juzNumber    = juzInfo?.number ?: 0
    val subtitleText = stringResource(R.string.reader_subtitle_page_juz, page, juzNumber)

    // ── Page background and color-inversion filter ────────────────────────────
    val pageBackground = DarkReadingMode.pageBackgroundFor(uiState.darkMode)
    val colorFilter    = DarkReadingMode.colorFilterFor(uiState.darkMode)

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            androidx.compose.animation.AnimatedVisibility(
                visible = topBarVisible,
                enter = androidx.compose.animation.slideInVertically(initialOffsetY = { -it }),
                exit = androidx.compose.animation.slideOutVertically(targetOffsetY = { -it }),
            ) {
            TopAppBar(
                title = {
                    // Title: surat name and page/juz info — clickable to go to Surat/Juz section
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onSuratJuzClick)
                            .padding(vertical = 4.dp)
                    ) {
                        Text(
                            text = titleText,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1
                        )
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1
                        )
                    }
                },
                navigationIcon = {},
                actions = {
                    // ── Trailing icon: Play/Stop range recitation ─────────────
                    val isRangePlaying = rangePlaybackState is RangePlaybackState.Playing
                    IconButton(onClick = {
                        if (isRangePlaying) onStopRange() else onOpenRangeSheet()
                    }) {
                        Icon(
                            imageVector = if (isRangePlaying)
                                Icons.Outlined.StopCircle
                            else
                                Icons.Outlined.PlayCircle,
                            contentDescription = if (isRangePlaying)
                                stringResource(R.string.reader_stop_recitation)
                            else
                                stringResource(R.string.reader_play_recitation),
                            tint = if (isRangePlaying)
                                MaterialTheme.colorScheme.error
                            else
                                iconTintColor,
                        )
                    }

                    // ── Trailing icon: Set Dynamic_Bookmark (bookmark ribbon) ─────
                    IconButton(onClick = onBookmarkClick) {
                        when {
                            isPageBookmarked && bookmarkFilledBitmap != null -> Image(
                                bitmap = bookmarkFilledBitmap,
                                contentDescription = stringResource(R.string.bookmark_set_desc),
                                modifier = Modifier.size(24.dp),
                                contentScale = ContentScale.Fit,
                                colorFilter = iconColorFilter
                            )
                            !isPageBookmarked && bookmarkHollowBitmap != null -> Image(
                                bitmap = bookmarkHollowBitmap,
                                contentDescription = stringResource(R.string.bookmark_set_action_desc),
                                modifier = Modifier.size(24.dp),
                                contentScale = ContentScale.Fit,
                                colorFilter = iconColorFilter
                            )
                            else -> Icon(
                                imageVector = if (isPageBookmarked)
                                    Icons.Filled.Bookmark
                                else
                                    Icons.Outlined.BookmarkBorder,
                                contentDescription = if (isPageBookmarked)
                                    stringResource(R.string.bookmark_set_desc)
                                else
                                    stringResource(R.string.bookmark_set_action_desc),
                                tint = iconTintColor
                            )
                        }
                    }

                    // ── Trailing icon 3: Translation / globe ──────────────────
                    IconButton(onClick = onTranslationClick) {
                        Icon(
                            imageVector = Icons.Outlined.Language,
                            contentDescription = stringResource(R.string.reader_view_translation_desc)
                        )
                    }

                    // ── Trailing icon 4: Rotate screen ────────────────────────
                    IconButton(onClick = onRotateScreenClick) {
                        when {
                            rotateBitmap != null -> Image(
                                bitmap = rotateBitmap,
                                contentDescription = stringResource(R.string.reader_rotate_screen_desc),
                                modifier = Modifier.size(24.dp),
                                contentScale = ContentScale.Fit,
                                colorFilter = iconColorFilter
                            )
                            else -> Icon(
                                imageVector = Icons.Outlined.Language,
                                contentDescription = stringResource(R.string.reader_rotate_screen_desc),
                                tint = iconTintColor
                            )
                        }
                    }
                },
                // The app-bar chrome theme stays independent of the page dark-mode flag.
                // Dark-mode only inverts the page image, not the top bar.
                colors = TopAppBarDefaults.topAppBarColors()
            )
            } // AnimatedVisibility
        }
    ) { innerPadding ->

        // ── Dismiss context menu when page changes ───────────────────────────────
        LaunchedEffect(page) {
            longPressAyatViewModel?.onDismiss()
        }

        // ── Full-bleed page viewer ────────────────────────────────────────────
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(pageBackground)
                // Combined gesture detection: tap, swipe, and long-press
                // All in one pointerInput to avoid event consumption conflicts
                .pointerInput(page) {
                    val swipeMinPx = 80.dp.toPx()
                    val longPressDurationMs = 500L
                    
                    awaitEachGesture {
                        val downEvent = awaitFirstDown(requireUnconsumed = false)
                        val downTime = System.currentTimeMillis()
                        var longPressProcessed = false
                        var totalX = 0f
                        var totalY = 0f
                        var lastX = downEvent.position.x
                        var lastY = downEvent.position.y
                        
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            
                            totalX += change.position.x - lastX
                            totalY += change.position.y - lastY
                            lastX = change.position.x
                            lastY = change.position.y
                            
                            val absX = kotlin.math.abs(totalX)
                            val absY = kotlin.math.abs(totalY)
                            val elapsedMs = System.currentTimeMillis() - downTime
                            
                            // Check for long-press if not already processed and within threshold
                            if (!longPressProcessed && absX < swipeMinPx && absY < swipeMinPx && elapsedMs >= longPressDurationMs) {
                                longPressProcessed = true
                                val params = imageRenderParams
                                if (params != null && longPressAyatViewModel != null) {
                                    val offsetInBox = change.position
                                    val scrollAdjustedOffset = if (isLandscape) {
                                        androidx.compose.ui.geometry.Offset(
                                            offsetInBox.x,
                                            offsetInBox.y + landscapeScrollOffsetPx
                                        )
                                    } else {
                                        offsetInBox
                                    }
                                    longPressAyatViewModel.onLongPress(
                                        page = page,
                                        touchOffset = scrollAdjustedOffset,
                                        renderParams = params,
                                        screenPosition = offsetInBox
                                    )
                                }
                            }
                            
                            if (change.changedToUp()) {
                                // Finger lifted - classify the gesture
                                if (absX >= swipeMinPx && absX > absY) {
                                    // Horizontal swipe — change page
                                    val direction = if (totalX > 0f) SwipeDirection.NEXT
                                                    else SwipeDirection.PREVIOUS
                                    readerViewModel.onSwipe(direction, absX, density)
                                } else if (!longPressProcessed && absX < swipeMinPx && absY < swipeMinPx) {
                                    // Tap detected (no long-press)
                                    topBarVisible = !topBarVisible
                                }
                                break
                            }
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (showTranslation) {
                // ── Inline translation view (replaces page image) ─────────────
                InlinePageTranslation(
                    translationViewModel = translationViewModel,
                    isDarkMode = uiState.darkMode,
                    arabicFontSize = arabicFontSize,
                    translationFontSize = translationFontSize,
                    page = page,
                )
            } else {
                when {
                    // ── Page image loaded ─────────────────────────────────────────
                    loadedBitmap != null -> {
                        val pageDesc = if (suratInfo != null) {
                            stringResource(R.string.reader_page_surat_desc, page, suratInfo.transliteratedName)
                        } else {
                            stringResource(R.string.reader_page_desc, page)
                        }

                        if (isLandscape) {
                            // Landscape: full screen width, vertically scrollable (Requirement 10.2)
                            val scrollState = rememberScrollState()
                            
                            // ── Track scroll offset for hit-test coordinate adjustment ────
                            LaunchedEffect(scrollState.value) {
                                landscapeScrollOffsetPx = scrollState.value
                            }
                            
                            // ── Scroll to top when page changes ───────────────────────
                            LaunchedEffect(page) {
                                scrollState.scrollTo(0)
                            }

                            val bboxesForPage = bboxRepository?.bboxesForPage(page) ?: emptyList()
                            val density = LocalDensity.current
                            // BboxOverlayPainter draws rectangles inside the bitmap's own
                            // coordinate space — no external scale/offset computation needed.
                            val painter = remember(loadedBitmap, bboxesForPage) {
                                BboxOverlayPainter(loadedBitmap, bboxesForPage)
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(scrollState)
                            ) {
                                Image(
                                    painter = painter,
                                    contentDescription = pageDesc,
                                    contentScale = ContentScale.FillWidth,
                                    colorFilter = colorFilter,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .onGloballyPositioned { coords ->
                                            imageLayoutCoords = coords
                                            val slotW = coords.size.width.toFloat()
                                            val bitmapW = loadedBitmap.width.toFloat()
                                            val origW = LongPressAyatViewModel.ORIGINAL_IMAGE_WIDTH
                                            // Uniform scale: FillWidth scales by X axis.
                                            // origH_eff = bitmapH * (origW/bitmapW) makes scaleX==scaleY.
                                            val scale = slotW / bitmapW * (bitmapW / origW)  // = slotW / origW
                                            imageRenderParams = ImageRenderParams(scale, scale, 0f, 0f, slotW, coords.size.height.toFloat())
                                        }
                                )
                                // Text labels positioned in screen pixels relative to Box top-left
                                // Apply scroll offset to Y coordinate for correct positioning in scrollable container
                                val params = imageRenderParams
                                if (BboxOverlayPainter.DEBUG_SHOW_BBOXES && params != null && bboxesForPage.isNotEmpty()) {
                                    bboxesForPage.forEach { bbox ->
                                        val leftPx = params.offsetX + bbox.x * params.scaleX
                                        val topPx  = params.offsetY + bbox.y * params.scaleY
                                        Text(
                                            text = "${bbox.surat}:${bbox.ayat}",
                                            color = Color.Red,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = androidx.compose.ui.unit.TextUnit(8f, androidx.compose.ui.unit.TextUnitType.Sp),
                                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                                            ),
                                            modifier = Modifier.absoluteOffset(
                                                x = with(density) { leftPx.toDp() } + 1.dp,
                                                y = with(density) { topPx.toDp()  } + 1.dp
                                            )
                                        )
                                    }
                                }
                                // Selected-ayat highlight overlay (landscape)
                                if (params != null && activeHighlightBboxes.isNotEmpty()) {
                                    AyatSelectionOverlay(
                                        selectedBboxes = activeHighlightBboxes,
                                        renderParams = params,
                                        modifier = Modifier.matchParentSize()
                                    )
                                }
                            }
                        } else {
                            // Portrait: whole page fits within the screen (Requirement 10.1)
                            val bboxesForPage = bboxRepository?.bboxesForPage(page) ?: emptyList()
                            val density = LocalDensity.current
                            val painter = remember(loadedBitmap, bboxesForPage) {
                                BboxOverlayPainter(loadedBitmap, bboxesForPage)
                            }
                            Box(modifier = Modifier.fillMaxSize()) {
                                Image(
                                    painter = painter,
                                    contentDescription = pageDesc,
                                    contentScale = ContentScale.Fit,
                                    alignment = Alignment.TopStart,
                                    colorFilter = colorFilter,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .onGloballyPositioned { coords ->
                                            imageLayoutCoords = coords
                                            val slotW = coords.size.width.toFloat()
                                            val slotH = coords.size.height.toFloat()
                                            val bitmapW = loadedBitmap.width.toFloat()
                                            val bitmapH = loadedBitmap.height.toFloat()
                                            val origW = LongPressAyatViewModel.ORIGINAL_IMAGE_WIDTH
                                            // ContentScale.Fit scales uniformly by the constraining axis.
                                            // Aspect ratios:
                                            val slotAspect = slotW / slotH
                                            val bitmapAspect = bitmapW / bitmapH
                                            // Which axis constrains the fit?
                                            val (renderedW, renderedH) = if (bitmapAspect >= slotAspect) {
                                                // Bitmap is wider: constrained by slot width
                                                val w = slotW
                                                val h = w / bitmapAspect
                                                w to h
                                            } else {
                                                // Bitmap is taller: constrained by slot height
                                                val h = slotH
                                                val w = h * bitmapAspect
                                                w to h
                                            }
                                            // Scale from original bbox space to rendered screen space
                                            val scale = renderedW / origW
                                            // With TopStart alignment, image is at (0, 0) within the slot
                                            imageRenderParams = ImageRenderParams(scale, scale, 0f, 0f, renderedW, renderedH)
                                        }
                                )
                                // Text labels
                                val params = imageRenderParams
                                if (BboxOverlayPainter.DEBUG_SHOW_BBOXES && params != null && bboxesForPage.isNotEmpty()) {
                                    bboxesForPage.forEach { bbox ->
                                        val leftPx = params.offsetX + bbox.x * params.scaleX
                                        val topPx  = params.offsetY + bbox.y * params.scaleY
                                        Text(
                                            text = "${bbox.surat}:${bbox.ayat}",
                                            color = Color.Red,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = androidx.compose.ui.unit.TextUnit(8f, androidx.compose.ui.unit.TextUnitType.Sp),
                                                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                                            ),
                                            modifier = Modifier.absoluteOffset(
                                                x = with(density) { leftPx.toDp() } + 1.dp,
                                                y = with(density) { topPx.toDp()  } + 1.dp
                                            )
                                        )
                                    }
                                }
                                // Selected-ayat highlight overlay (portrait)
                                if (params != null && activeHighlightBboxes.isNotEmpty()) {
                                    AyatSelectionOverlay(
                                        selectedBboxes = activeHighlightBboxes,
                                        renderParams = params,
                                        modifier = Modifier.matchParentSize()
                                    )
                                }
                            }
                        }
                    }

                    // ── Loading in progress ───────────────────────────────────────
                    isLoading -> {
                        val loadingDesc = stringResource(R.string.reader_loading_page_desc, page)
                        CircularProgressIndicator(
                            modifier = Modifier.semantics {
                                contentDescription = loadingDesc
                            }
                        )
                    }

                    // ── No bitmap and not loading (initial state before first load) ─
                    else -> {
                        val loadingDesc = stringResource(R.string.reader_loading_page_desc, page)
                        CircularProgressIndicator(
                            modifier = Modifier.semantics {
                                contentDescription = loadingDesc
                            }
                        )
                    }
                }
            }

            // ── Add-favorite label dialog ─────────────────────────────────────
            pendingFavoriteAdd?.let { pending ->
                AddFavoriteLabelDialog(
                    suratDisplayName = pending.suratDisplayName,
                    ayat = pending.ayat,
                    onConfirm = { label ->
                        longPressAyatViewModel?.confirmFavoriteAdd(label) { result ->
                            scope.launch {
                                when (result) {
                                    FavoriteActionResult.Added ->
                                        snackbarHostState.showSnackbar(favoriteAddedMsg)
                                    FavoriteActionResult.Error ->
                                        snackbarHostState.showSnackbar(favoriteSaveErrorMsg)
                                    else -> Unit
                                }
                            }
                        }
                    },
                    onDismiss = { longPressAyatViewModel?.cancelFavoriteAdd() }
                )
            }

            // ── Ayat context menu overlay ─────────────────────────────────────────
            val currentMenuState = menuState
            if (currentMenuState is AyatContextMenuState.Visible) {
                AyatContextMenu(
                    state = currentMenuState,
                    starFilledBitmap = starFilledBitmap,
                    starHollowBitmap = starHollowBitmap,
                    moreBitmap = moreBitmap,
                    audioPlaybackState = audioPlaybackState,
                    onPlayAudio = {
                        onPlayAyatAudio(currentMenuState.ayatRef.surat, currentMenuState.ayatRef.ayat)
                    },
                    onTranslation = {
                        longPressAyatViewModel?.onTranslationAction { s, a ->
                            onAyatTranslationRequest(s, a)
                        }
                    },
                    onFavorite = {
                        longPressAyatViewModel?.onFavoriteAction { result ->
                            scope.launch {
                                when (result) {
                                    FavoriteActionResult.Added ->
                                        snackbarHostState.showSnackbar(favoriteAddedMsg)
                                    FavoriteActionResult.Removed ->
                                        snackbarHostState.showSnackbar(favoriteRemovedMsg)
                                    FavoriteActionResult.Error ->
                                        snackbarHostState.showSnackbar(favoriteSaveErrorMsg)
                                }
                            }
                        }
                    },
                    onAskChatGpt = {
                        val suratName = currentMenuState.suratDisplayName
                        val ayat = currentMenuState.ayatRef.ayat
                        val prompt = chatgptPromptTemplate.format(suratName, ayat)
                        // Try to open ChatGPT directly; fall back to system chooser
                        val chatGptIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, prompt)
                            setPackage("com.openai.chatgpt")
                        }
                        try {
                            context.startActivity(chatGptIntent)
                        } catch (_: Exception) {
                            // ChatGPT not installed — show system chooser
                            context.startActivity(
                                Intent.createChooser(
                                    Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, prompt)
                                    },
                                    shareChooserTitle
                                )
                            )
                        }
                        longPressAyatViewModel?.onDismiss()
                    },
                    onDismiss = {
                        longPressAyatViewModel?.onDismiss()
                    }
                )
            }
        }
    }
}

// ── Add-favorite label dialog ─────────────────────────────────────────────────

/**
 * Dialog shown when the user taps the star on an un-favorited ayat.
 * Lets the user type a label before saving. Leaving it empty uses the default name.
 */
@Composable
private fun AddFavoriteLabelDialog(
    suratDisplayName: String,
    ayat: Int,
    onConfirm: (String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var labelText by remember { mutableStateOf("") }
    val isNameTooLong = labelText.length > 50

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(R.string.add_favorite_dialog_title),
                style = MaterialTheme.typography.titleMedium,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "$suratDisplayName $ayat",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = labelText,
                    onValueChange = { if (it.length <= 51) labelText = it },
                    label = { Text(stringResource(R.string.add_favorite_label_hint)) },
                    placeholder = { Text("$suratDisplayName $ayat") },
                    singleLine = true,
                    isError = isNameTooLong,
                    supportingText = {
                        if (isNameTooLong) {
                            Text(
                                stringResource(R.string.add_favorite_name_too_long),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(
                onClick = { onConfirm(labelText.trim().ifEmpty { null }) },
                enabled = !isNameTooLong,
            ) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        },
    )
}

// ── Private helpers ───────────────────────────────────────────────────────────

// ── Inline page translation ───────────────────────────────────────────────────

/**
 * Renders the per-page translation list inline, replacing the page image content area.
 * Tapping the translation/globe icon toggles between this view and the mushaf page.
 */
@Composable
private fun InlinePageTranslation(
    translationViewModel: TranslationViewModel,
    isDarkMode: Boolean,
    page: Int,
    arabicFontSize: Float = 18f,
    translationFontSize: Float = 14f,
    modifier: Modifier = Modifier,
) {
    val uiState by translationViewModel.pageTranslationState.collectAsStateWithLifecycle()
    val toastState = rememberCopyToastState()

    // Text colors adapt to reading dark mode
    val headerColor = if (isDarkMode) Color.White else MaterialTheme.colorScheme.primary
    val bodyColor = if (isDarkMode) Color.White else MaterialTheme.colorScheme.onSurface
    val secondaryColor = if (isDarkMode) Color.White.copy(alpha = 0.7f) else MaterialTheme.colorScheme.onSurfaceVariant
    val dividerColor = if (isDarkMode) Color.White.copy(alpha = 0.2f) else MaterialTheme.colorScheme.outlineVariant

    when (uiState) {
        is PageTranslationUiState.Loading -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = modifier.fillMaxSize(),
            ) {
                val loadingTranslationsDesc = stringResource(R.string.translation_loading_desc)
                CircularProgressIndicator(
                    modifier = Modifier
                        .size(48.dp)
                        .semantics { contentDescription = loadingTranslationsDesc },
                )
            }
        }

        is PageTranslationUiState.Success -> {
            val items = (uiState as PageTranslationUiState.Success).items
            val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
            val translationUnavailableMsg = stringResource(R.string.translation_unavailable)
            val pageCopiedToastTemplate = stringResource(R.string.translation_page_copied_toast)
            val copyAllDesc = stringResource(R.string.translation_copy_all_desc)

            val onCopyAll: () -> Unit = {
                val text = items.joinToString("\n\n") { item ->
                    val header = "${item.arabicSuratName} ${item.ayat}"
                    val arabic = item.arabicText?.let { "\n$it" } ?: ""
                    val translation = item.translationText
                        ?: translationUnavailableMsg
                    "$header$arabic\n$translation"
                }
                clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(text))
                toastState.show(pageCopiedToastTemplate.format(page))
            }

            Box(modifier = modifier.fillMaxSize()) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(vertical = 8.dp),
                ) {
                    items(
                        items = items,
                        key = { "${it.surat}:${it.ayat}" },
                    ) { item ->
                        val isFirst = item === items.firstOrNull()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            // Header row: surat+ayat name, copy icon on first row only
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${item.arabicSuratName} ${item.ayat}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = headerColor,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                if (isFirst) {
                                    IconButton(
                                        onClick = onCopyAll,
                                        modifier = Modifier.semantics {
                                            contentDescription = copyAllDesc
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.ContentCopy,
                                            contentDescription = null,
                                            tint = secondaryColor,
                                        )
                                    }
                                }
                            }

                            // Arabic Uthmani text (right-to-left, shown before translation)
                            if (item.arabicText != null) {
                                Text(
                                    text = item.arabicText,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = arabicFontSize.sp,
                                        textDirection = TextDirection.Rtl,
                                        textAlign = TextAlign.Right
                                    ),
                                    color = bodyColor,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            // Translation text or unavailable
                            if (item.translationText != null) {
                                Text(
                                    text = item.translationText,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = translationFontSize.sp
                                    ),
                                    color = bodyColor,
                                )
                            } else {
                                Text(
                                    text = translationUnavailableMsg,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = translationFontSize.sp
                                    ),
                                    color = secondaryColor,
                                )
                            }
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            color = dividerColor,
                        )
                    }
                }
                CopyToast(state = toastState)
            }
        }

        is PageTranslationUiState.Empty -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = modifier.fillMaxSize(),
            ) {
                Text(
                    text = stringResource(R.string.translation_no_ayats),
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondaryColor,
                    textAlign = TextAlign.Center,
                )
            }
        }

        is PageTranslationUiState.Error -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = modifier.fillMaxSize(),
            ) {
                Text(
                    text = (uiState as PageTranslationUiState.Error).message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isDarkMode) Color(0xFFFF6B6B) else MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

// ── Ayat selection highlight overlay ─────────────────────────────────────────

/**
 * Draws a transparent highlight over the selected ayat's bounding box(es).
 *
 * Each bbox is rendered as a semi-transparent filled rectangle with a slightly
 * more opaque stroke border, giving a natural selection-highlight appearance that
 * works on top of the Mushaf image in both light and dark reading modes.
 *
 * @param selectedBboxes Bounding boxes for the selected ayat in original-image pixel space.
 * @param renderParams   Precomputed scale/offset mapping original-image coords → screen px.
 * @param modifier       Should match the image slot size (e.g. matchParentSize).
 */
@Composable
private fun AyatSelectionOverlay(
    selectedBboxes: List<AyatBbox>,
    renderParams: ImageRenderParams,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        selectedBboxes.forEach { bbox ->
            val left   = renderParams.offsetX + bbox.x                   * renderParams.scaleX
            val top    = renderParams.offsetY + bbox.y                   * renderParams.scaleY
            val width  = bbox.width  * renderParams.scaleX
            val height = bbox.height * renderParams.scaleY
            val topLeft = androidx.compose.ui.geometry.Offset(left, top)
            val rectSize = androidx.compose.ui.geometry.Size(width, height)

            // Semi-transparent fill
            drawRect(
                color   = Color(0x44FFA726), // amber, ~27% opacity
                topLeft = topLeft,
                size    = rectSize,
            )
            // Stroke border
            drawRect(
                color   = Color(0xCCFF8F00), // amber, ~80% opacity
                topLeft = topLeft,
                size    = rectSize,
                style   = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5f),
            )
        }
    }
}

// ── Ayat bounding-box overlay ─────────────────────────────────────────────────

/**
 * Overlays red-outlined rectangles and "surat:ayat" labels for each ayat bounding box.
 *
 * Bounding boxes are stored in original-image pixel space (1200 × 1754 px).
 * [scaleX]/[scaleY] and [offsetX]/[offsetY] are precomputed from the Image composable's
 * actual layout size and the bitmap's intrinsic dimensions, so the overlay aligns with
 * the rendered Mushaf glyphs even when the bitmap aspect ratio differs from 1200×1754.
 *
 * @param bboxes   Bounding boxes for the current page in original-image pixel space.
 * @param scaleX   Horizontal scale: bbox original-X → screen px.
 * @param scaleY   Vertical scale: bbox original-Y → screen px.
 * @param offsetX  X offset of image content within the overlay slot (letterbox left).
 * @param offsetY  Y offset of image content within the overlay slot (letterbox top).
 * @param modifier Should match the image slot size (e.g. fillMaxSize / matchParentSize).
 */
@Composable
private fun AyatBboxOverlay(
    bboxes: List<AyatBbox>,
    scaleX: Float,
    scaleY: Float,
    offsetX: Float,
    offsetY: Float,
    modifier: Modifier = Modifier,
) {
    if (bboxes.isEmpty()) return

    val density = LocalDensity.current

    Box(
        modifier = modifier
            .drawBehind {
                bboxes.forEach { bbox ->
                    val left   = offsetX + bbox.x             * scaleX
                    val top    = offsetY + bbox.y             * scaleY
                    val right  = offsetX + (bbox.x + bbox.width)  * scaleX
                    val bottom = offsetY + (bbox.y + bbox.height) * scaleY
                    drawRect(
                        color   = Color.Red,
                        topLeft = androidx.compose.ui.geometry.Offset(left, top),
                        size    = androidx.compose.ui.geometry.Size(right - left, bottom - top),
                        style   = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f)
                    )
                }
            }
    ) {
        bboxes.forEach { bbox ->
            val leftPx = offsetX + bbox.x * scaleX
            val topPx  = offsetY + bbox.y * scaleY
            Text(
                text = "${bbox.surat}:${bbox.ayat}",
                color = Color.Red,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = androidx.compose.ui.unit.TextUnit(8f, androidx.compose.ui.unit.TextUnitType.Sp),
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                ),
                modifier = Modifier.absoluteOffset(
                    x = with(density) { leftPx.toDp() } + 1.dp,
                    y = with(density) { topPx.toDp()  } + 1.dp
                )
            )
        }
    }
}
