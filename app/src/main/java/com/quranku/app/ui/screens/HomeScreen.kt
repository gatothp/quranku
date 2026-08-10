package com.quranku.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.SyncProblem
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.Image
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.BitmapFactory
import com.quranku.app.R
import com.quranku.app.domain.model.SyncState
import com.quranku.app.domain.model.SyncStatus
import com.quranku.app.viewmodel.ProgressLevel
import com.quranku.app.viewmodel.progressLevel
import com.quranku.app.viewmodel.BookmarkViewModel
import com.quranku.app.viewmodel.StatisticsUiState
import com.quranku.app.viewmodel.StatisticsViewModel

// ── Design-system colours ─────────────────────────────────────────────────────

private val HeroDarkGreen   = Color(0xFF1B5E35)   // deep forest green (hero card)
private val HeroMidGreen    = Color(0xFF2E7D50)   // mid green gradient
private val HeroGoldAccent  = Color(0xFFE8A840)   // golden play button
private val DarkGreen       = Color(0xFF1B5E35)   // icon tile background (dark)
private val IconGreen       = Color(0xFF2E7D50)   // circle outline / icon tint
private val GoldAccent      = Color(0xFFE8A840)   // favorites gold heart
private val ProgressGreen   = Color(0xFF4CAF50)   // ≥80% progress bar
private val ProgressOrange  = Color(0xFFFF9800)   // 50–79% progress bar
private val ProgressRed     = Color(0xFFF44336)   // <50% progress bar
private val CardBg          = Color(0xFFFFFFFF)   // white card surface
private val NavDark         = Color(0xFF182046)   // dark text
private val TextGray        = Color(0xFF9098A3)   // secondary text
private val SectionBg       = Color(0xFFF5F5F5)   // page background
private val IconBg          = Color(0xFFEAF4ED)   // light green icon background

/**
 * Page information containing surah name, ayah range, page number, and juz number
 */
data class PageInfo(
    val surahName: String,      // e.g., "Al-Baqarah"
    val ayahRange: String,      // e.g., "1-7"
    val pageNumber: Int,        // e.g., 1
    val juzNumber: Int = 1      // e.g., 1 (1..30)
)

/**
 * Home screen — the first screen shown when the app launches.
 *
 * Layout (lower 2/3 redesigned to match the green-theme mockup):
 *  1. Header row        — logo wordmark
 *  2. Hero card         — dark green gradient "Lanjut baca" banner
 *  3. Nav grid card     — 3×3 grid of icon buttons in a white rounded card
 *  4. Stats section     — "Progres tilawah" with 3 stat cards + progress bars
 */
@Composable
fun HomeScreen(
    statisticsViewModel: StatisticsViewModel,
    bookmarkViewModel: BookmarkViewModel,
    lastPage: Int,
    isDarkMode: Boolean = false,
    syncState: SyncState = SyncState(),
    onSignInClick: () -> Unit = {},
    onSignOutClick: () -> Unit = {},
    onContinueReading: () -> Unit,
    onBookmarkTap: () -> Unit = {},
    onLastReadClick: () -> Unit = {},
    onJuzClick: () -> Unit = {},
    onGoToClick: () -> Unit = {},
    onSearchClick: () -> Unit = {},
    onBookmarksClick: () -> Unit = {},
    onFavoritesClick: () -> Unit = {},
    onSyncClick: () -> Unit = {},
    onSettingsClick: () -> Unit = {},
    onHelpClick: () -> Unit = {},
    onAboutClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    pageInfoProvider: (Int) -> PageInfo? = { null },
) {
    val statsState by statisticsViewModel.uiState.collectAsState()

    LaunchedEffect(Unit) {
        statisticsViewModel.loadStats()
    }

    val backgroundColor = if (isDarkMode) Color(0xFF1B1A17) else SectionBg

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        // ── 1. Header ──────────────────────────────────────────────────────
        item {
            HomeHeader(
                isDarkMode    = isDarkMode,
                syncState     = syncState,
                onSignInClick  = onSignInClick,
                onSignOutClick = onSignOutClick,
            )
        }

        // ── 2. Hero "Lanjut baca" card ─────────────────────────────────────
        item {
            HeroReadingCard(
                lastPage = lastPage,
                isDarkMode = isDarkMode,
                onContinue = onContinueReading,
                modifier = Modifier.padding(horizontal = 16.dp),
                pageInfoProvider = pageInfoProvider,
            )
            Spacer(Modifier.height(16.dp))
        }

        // ── 3. Navigation grid card ────────────────────────────────────────
        item {
            NavGridCard(
                onLastReadClick  = onLastReadClick,
                onGoToClick      = onGoToClick,
                onSearchClick    = onSearchClick,
                onBookmarksClick = onBookmarksClick,
                onFavoritesClick = onFavoritesClick,
                onJuzClick       = onJuzClick,
                onSettingsClick  = onSettingsClick,
                onHelpClick      = onHelpClick,
                onAboutClick     = onAboutClick,
                isDarkMode       = isDarkMode,
                modifier         = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(16.dp))
        }

        // ── 4. Progres tilawah ─────────────────────────────────────────────
        item {
            ProgressTilawahSection(
                statsState = statsState,
                isDarkMode = isDarkMode,
                modifier   = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ── Header ────────────────────────────────────────────────────────────────────

@Composable
private fun HomeHeader(
    isDarkMode: Boolean = false,
    syncState: SyncState = SyncState(),
    onSignInClick: () -> Unit = {},
    onSignOutClick: () -> Unit = {},
) {
    val context = LocalContext.current
    var logoBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var darkLogoBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }

    LaunchedEffect(Unit) {
        try {
            val stream = context.assets.open("quranku-logo-text.png")
            val bmp = BitmapFactory.decodeStream(stream)
            stream.close()
            if (bmp != null) logoBitmap = bmp.asImageBitmap()
        } catch (_: Exception) {}
        try {
            val stream = context.assets.open("quranku-logo-text-dark.png")
            val bmp = BitmapFactory.decodeStream(stream)
            stream.close()
            if (bmp != null) darkLogoBitmap = bmp.asImageBitmap()
        } catch (_: Exception) {}
    }

    val displayBitmap = if (isDarkMode) darkLogoBitmap else logoBitmap
    val textColor = if (isDarkMode) Color(0xFFFBF8F2) else NavDark

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 32.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        // Logo
        if (displayBitmap != null) {
            Image(
                bitmap = displayBitmap,
                contentDescription = stringResource(R.string.home_logo_desc),
                modifier = Modifier
                    .height(56.dp)
                    .width(180.dp),
                contentScale = ContentScale.Fit,
            )
        } else {
            Text(
                text = stringResource(R.string.home_app_name),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = textColor,
            )
        }

        // Auth + sync status area (right side of header)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // Sync status indicator
            if (syncState.isSignedIn) {
                val (icon, tint, desc) = when (syncState.status) {
                    SyncStatus.SYNCED       -> Triple(Icons.Default.CheckCircle, Color(0xFF4CAF50), stringResource(R.string.home_sync_status_synced))
                    SyncStatus.SYNCING      -> Triple(Icons.Default.Sync, MaterialTheme.colorScheme.primary, stringResource(R.string.home_sync_status_syncing))
                    SyncStatus.OFFLINE      -> Triple(Icons.Default.CloudOff, Color(0xFFFF9800), stringResource(R.string.home_sync_status_offline))
                    SyncStatus.ERROR        -> Triple(Icons.Default.SyncProblem, MaterialTheme.colorScheme.error, stringResource(R.string.home_sync_status_error))
                    SyncStatus.NOT_SIGNED_IN -> Triple(Icons.Default.AccountCircle, textColor, stringResource(R.string.home_sync_status_not_signed_in))
                }
                if (syncState.status == SyncStatus.SYNCING) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = desc,
                        tint = tint,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            // Login / account button
            IconButton(onClick = {
                if (syncState.isSignedIn) onSignOutClick() else onSignInClick()
            }) {
                Icon(
                    imageVector = Icons.Default.AccountCircle,
                    contentDescription = if (syncState.isSignedIn) 
                        stringResource(R.string.home_signed_in_as, syncState.user?.displayName ?: "") 
                    else 
                        stringResource(R.string.home_sign_in),
                    tint = if (syncState.isSignedIn) MaterialTheme.colorScheme.primary else textColor,
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

// ── Hero Reading Card ─────────────────────────────────────────────────────────

@Composable
private fun HeroReadingCard(
    lastPage: Int,
    onContinue: () -> Unit,
    isDarkMode: Boolean = false,
    modifier: Modifier = Modifier,
    pageInfoProvider: (Int) -> PageInfo? = { null },
) {
    val context = LocalContext.current
    var playIcon by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }

    LaunchedEffect(Unit) {
        try {
            val stream = context.assets.open("play.png")
            val bmp = BitmapFactory.decodeStream(stream)
            stream.close()
            if (bmp != null) playIcon = bmp.asImageBitmap()
        } catch (_: Exception) {}
    }

    val pageInfo = pageInfoProvider(lastPage)
    val displayText = if (pageInfo != null) {
        "${pageInfo.surahName} ${pageInfo.ayahRange}"
    } else {
        stringResource(R.string.home_page_fallback, lastPage)
    }
    val pageDisplay = stringResource(R.string.home_page_fallback, pageInfo?.pageNumber ?: lastPage)
    val juzDisplay = if (pageInfo != null) {
        stringResource(R.string.home_juz_fallback, pageInfo.juzNumber)
    } else {
        ""
    }
    val fullPageDisplay = if (juzDisplay.isNotEmpty()) {
        "$pageDisplay, $juzDisplay"
    } else {
        pageDisplay
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(colors = listOf(HeroMidGreen, HeroDarkGreen))
            )
            .clickable { onContinue() }
            .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.home_continue_reading),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.75f),
                    letterSpacing = 0.5.sp,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color.White,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = fullPageDisplay,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.7f),
                )
                Spacer(Modifier.height(10.dp))
                // Subtle gold divider line
                Box(
                    modifier = Modifier
                        .width(32.dp)
                        .height(2.dp)
                        .background(HeroGoldAccent, RoundedCornerShape(1.dp))
                )
            }

            Spacer(Modifier.width(16.dp))

            // Dark green play button with gold icon
            Box(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(DarkGreen),
                contentAlignment = Alignment.Center,
            ) {
                if (playIcon != null) {
                    Image(
                        bitmap = playIcon!!,
                        contentDescription = stringResource(R.string.home_play_desc),
                        modifier = Modifier.size(28.dp),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = stringResource(R.string.home_play_desc),
                        tint = HeroGoldAccent,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }
        }
}

// ── Navigation Grid Card ──────────────────────────────────────────────────────

/**
 * White rounded card containing a 3×3 grid of icon navigation buttons.
 * Icons use a light green circle background with a dark green outline/tint,
 * matching the design mockup.
 */
@Composable
private fun NavGridCard(
    onLastReadClick: () -> Unit,
    onGoToClick: () -> Unit,
    onSearchClick: () -> Unit,
    onBookmarksClick: () -> Unit,
    onFavoritesClick: () -> Unit,
    onJuzClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onHelpClick: () -> Unit,
    onAboutClick: () -> Unit,
    isDarkMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val cardBg    = if (isDarkMode) Color(0xFF2B2A27) else CardBg
    val textColor = if (isDarkMode) Color(0xFFFBF8F2) else NavDark

    data class NavItem(
        val icon: ImageVector,
        val label: String,
        val iconTint: Color,
        val iconBg: Color,
        val onClick: () -> Unit,
    )

    val items = listOf(
        NavItem(Icons.Default.History,                       stringResource(R.string.home_nav_last_read),  IconGreen,  IconBg,                           onLastReadClick),
        NavItem(Icons.AutoMirrored.Filled.ArrowForward,      stringResource(R.string.home_nav_go_to),      IconGreen,  IconBg,                           onGoToClick),
        NavItem(Icons.Default.Search,                        stringResource(R.string.home_nav_search),     IconGreen,  IconBg,                           onSearchClick),
        NavItem(Icons.Default.Bookmark,                      stringResource(R.string.home_nav_bookmarks),  IconGreen,  IconBg,                           onBookmarksClick),
        NavItem(Icons.Default.Favorite,                      stringResource(R.string.home_nav_favorites),  GoldAccent, Color(0xFFFFF8E1),                onFavoritesClick),
        NavItem(Icons.Default.FormatListNumbered,            stringResource(R.string.home_nav_juz),        IconGreen,  IconBg,                           onJuzClick),
        NavItem(Icons.Default.Settings,                      stringResource(R.string.home_nav_settings),   IconGreen,  IconBg,                           onSettingsClick),
        NavItem(Icons.AutoMirrored.Filled.Help,              stringResource(R.string.home_nav_help),       IconGreen,  IconBg,                           onHelpClick),
        NavItem(Icons.Default.Info,                          stringResource(R.string.home_nav_about),      IconGreen,  IconBg,                           onAboutClick),
    )

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 8.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            // 3 rows of 3
            items.chunked(3).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    rowItems.forEach { item ->
                        NavGridItem(
                            icon      = item.icon,
                            label     = item.label,
                            iconTint  = item.iconTint,
                            iconBg    = item.iconBg,
                            textColor = textColor,
                            onClick   = item.onClick,
                            modifier  = Modifier.weight(1f),
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun NavGridItem(
    icon: ImageVector,
    label: String,
    iconTint: Color,
    iconBg: Color,
    textColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clickable { onClick() }
            .padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Circle with light green background + outlined circle border feel
        Box(
            modifier = Modifier
                .size(62.dp)
                .clip(CircleShape)
                .background(iconBg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(26.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = textColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

// ── Progres Tilawah Section ───────────────────────────────────────────────────

/**
 * "Progres tilawah" section matching the mockup:
 * - Header row: bar-chart icon in green tile + bold title + "Lihat detail >" link
 * - Three stat cards side by side, each with:
 *   - Dark green rounded-square icon tile (calendar / bar / crescent)
 *   - Label above
 *   - Large number in the middle
 *   - "halaman" subtitle
 *   - Colored progress bar
 *   - Percentage below the bar
 */
@Composable
private fun ProgressTilawahSection(
    statsState: StatisticsUiState,
    isDarkMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val titleColor = if (isDarkMode) Color(0xFFFBF8F2) else NavDark
    val cardBg     = if (isDarkMode) Color(0xFF2B2A27) else CardBg

    fun barColor(pct: Float): Color = when (progressLevel(pct)) {
        ProgressLevel.GREEN  -> ProgressGreen
        ProgressLevel.ORANGE -> ProgressOrange
        ProgressLevel.RED    -> ProgressRed
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ── Section header ─────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(IconBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.BarChart,
                    contentDescription = null,
                    tint = IconGreen,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = stringResource(R.string.home_tilawah_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = titleColor,
            )
        }

        // ── Three stat cards ───────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatProgressCard(
                label      = stringResource(R.string.home_stats_today),
                value      = statsState.daily,
                progress   = statsState.dailyPct,
                barColor   = barColor(statsState.dailyPct),
                cardBg     = cardBg,
                isDarkMode = isDarkMode,
                modifier   = Modifier.weight(1f),
            )
            StatProgressCard(
                label      = stringResource(R.string.home_stats_week),
                value      = statsState.weekly,
                progress   = statsState.weeklyPct,
                barColor   = barColor(statsState.weeklyPct),
                cardBg     = cardBg,
                isDarkMode = isDarkMode,
                modifier   = Modifier.weight(1f),
            )
            StatProgressCard(
                label      = stringResource(R.string.home_stats_month),
                value      = statsState.monthly,
                progress   = statsState.monthlyPct,
                barColor   = barColor(statsState.monthlyPct),
                cardBg     = cardBg,
                isDarkMode = isDarkMode,
                modifier   = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatProgressCard(
    label: String,
    value: Int,
    progress: Float,          // 0f..1f
    barColor: Color,
    cardBg: Color,
    isDarkMode: Boolean,
    modifier: Modifier = Modifier,
) {
    val textColor    = if (isDarkMode) Color(0xFFFBF8F2) else NavDark
    val subTextColor = if (isDarkMode) Color(0xFFAAAAAA) else TextGray
    val pctInt       = (progress * 100).toInt()

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Label
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = subTextColor,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(6.dp))

            // Big number
            Text(
                text = value.toString(),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = textColor,
                lineHeight = 36.sp,
                textAlign = TextAlign.Center,
            )

            // "halaman" subtitle
            Text(
                text = stringResource(R.string.home_stats_pages_unit),
                style = MaterialTheme.typography.labelSmall,
                color = subTextColor,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(10.dp))

            // Progress bar
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = barColor,
                trackColor = barColor.copy(alpha = 0.18f),
                strokeCap = StrokeCap.Round,
            )

            Spacer(Modifier.height(4.dp))

            // Percentage label
            Text(
                text = "$pctInt%",
                style = MaterialTheme.typography.labelSmall,
                color = subTextColor,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
            )
        }
    }
}
