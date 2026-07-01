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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Help
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stars
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.BitmapFactory
import com.quranku.app.R
import com.quranku.app.viewmodel.BookmarkViewModel
import com.quranku.app.viewmodel.StatisticsUiState
import com.quranku.app.viewmodel.StatisticsViewModel

// ── Design-system colours (from ui.png mockup) ───────────────────────────────

private val HeroBlueDark    = Color(0xFF1A3F8A)
private val HeroBlueMid     = Color(0xFF2759AD)
private val HeroGreenAccent = Color(0xFF22C47A)
private val StatGreen       = Color(0xFF09B257)
private val StatBlue        = Color(0xFF2376F6)
private val StatOrange      = Color(0xFFFF8A03)
private val BadgePurple     = Color(0xFF5E16D1)
private val BadgeGold       = Color(0xFFFDBA2B)
private val BadgeTeal       = Color(0xFF10B793)
private val NavDark         = Color(0xFF182046)
private val SurfaceTeal     = Color(0xFFF0FAF6)
private val TextGray        = Color(0xFF9098A3)

/**
 * Home screen — the first screen shown when the app launches.
 *
 * Layout follows the ui.png design mockup:
 *  1. Header row        — icon + wordmark
 *  2. Hero card         — blue gradient "Continue Reading" banner with progress bar
 *  3. Quick-action row  — 3 primary circle icon buttons (Read, Search, Juz)
 *  4. Stats row         — daily / weekly / monthly pages in coloured cards
 *  5. Feature cards row — 3 secondary action cards (Statistics, Bookmarks, Settings)
 *  6. Bookmarks list    — coloured type badge rows
 */
@Composable
fun HomeScreen(
    statisticsViewModel: StatisticsViewModel,
    bookmarkViewModel: BookmarkViewModel,
    lastPage: Int,
    isDarkMode: Boolean = false,
    onContinueReading: () -> Unit,
    onBookmarkTap: () -> Unit = {},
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
) {
    val statsState by statisticsViewModel.uiState.collectAsState()

    LaunchedEffect(Unit) {
        statisticsViewModel.loadStats()
    }

    val backgroundColor = if (isDarkMode) Color(0xFF1B1A17) else Color.White
    val textColor = if (isDarkMode) Color(0xFFFBF8F2) else Color.Black
    val cardBackground = if (isDarkMode) Color(0xFF2B2A27) else Color.White

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(backgroundColor),
        contentPadding = PaddingValues(bottom = 32.dp),
    ) {
        // ── 1. Header ─────────────────────────────────────────────────────
        item { HomeHeader(isDarkMode = isDarkMode) }

        // ── 2. Hero "Continue Reading" card ───────────────────────────────
        item {
            HeroReadingCard(
                lastPage = lastPage,
                pagesThisWeek = statsState.weekly,
                onContinue = onContinueReading,
                isDarkMode = isDarkMode,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.height(24.dp))
        }

        // ── 3. Quick-action circle buttons (3 primary) ────────────────────
        item {
            QuickActionRow(
                onJuzClick = onJuzClick,
                onGoToClick = onGoToClick,
                onSearchClick = onSearchClick,
                isDarkMode = isDarkMode,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.height(20.dp))
        }

        // ── 3b. Second row buttons ───────────────────────────────────────
        item {
            QuickActionRowTwo(
                onBookmarksClick = onBookmarksClick,
                onFavoritesClick = onFavoritesClick,
                onSyncClick = onSyncClick,
                isDarkMode = isDarkMode,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.height(20.dp))
        }

        // ── 3c. Third row buttons ────────────────────────────────────────
        item {
            QuickActionRowThree(
                onSettingsClick = onSettingsClick,
                onHelpClick = onHelpClick,
                onAboutClick = onAboutClick,
                isDarkMode = isDarkMode,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.height(24.dp))
        }

        // ── 4. Reading stats cards ─────────────────────────────────────────
        item {
            ReadingStatsRow(
                statsState = statsState,
                isDarkMode = isDarkMode,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ── Header ────────────────────────────────────────────────────────────────────

@Composable
private fun HomeHeader(isDarkMode: Boolean = false) {
    val context = LocalContext.current
    var textBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }

    LaunchedEffect(Unit) {
        try {
            val stream = context.assets.open("quranku-text.png")
            val bmp = BitmapFactory.decodeStream(stream)
            stream.close()
            if (bmp != null) textBitmap = bmp.asImageBitmap()
        } catch (_: Exception) {}
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Image(
            painter = painterResource(id = R.mipmap.ic_launcher_round),
            contentDescription = "App icon",
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape),
        )
        if (textBitmap != null) {
            Image(
                bitmap = textBitmap!!,
                contentDescription = "Quranku",
                modifier = Modifier
                    .height(28.dp)
                    .width(110.dp),
                contentScale = ContentScale.Fit,
            )
        } else {
            Text(
                text = "Quranku",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = if (isDarkMode) Color(0xFFFBF8F2) else NavDark,
            )
        }
    }
}

// ── Hero Reading Card ─────────────────────────────────────────────────────────

@Composable
private fun HeroReadingCard(
    lastPage: Int,
    pagesThisWeek: Int,
    onContinue: () -> Unit,
    isDarkMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val progressFraction = (lastPage / 604f).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(colors = listOf(HeroBlueMid, HeroBlueDark)))
            .clickable { onContinue() },
    ) {
        Column(modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp)) {
            Text(
                text = "Continue Reading",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.75f),
                letterSpacing = 0.5.sp,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Page $lastPage",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (pagesThisWeek > 0) "$pagesThisWeek pages this week"
                       else "Start your reading journey",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.7f),
            )
            Spacer(Modifier.height(20.dp))

            // Progress bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color.White.copy(alpha = 0.2f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressFraction)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(HeroGreenAccent),
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${(progressFraction * 100).toInt()}% complete",
                    style = MaterialTheme.typography.labelSmall,
                    color = HeroGreenAccent,
                )
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50.dp))
                        .background(Color.White.copy(alpha = 0.15f))
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Read",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }
        }
    }
}

// ── Quick-Action Circle Row (3 primary buttons) ───────────────────────────────

private data class QuickAction(
    val icon: ImageVector,
    val label: String,
    val color: Color,
    val bgColor: Color,
)

@Composable
private fun QuickActionRow(
    onJuzClick: () -> Unit,
    onGoToClick: () -> Unit,
    onSearchClick: () -> Unit,
    isDarkMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val actions = listOf(
        QuickAction(Icons.Default.FormatListNumbered, "Juz",    BadgePurple, Color(0xFFF0E8FC)),
        QuickAction(Icons.Default.History,           "Go To",  StatGreen,   Color(0xFFE8F7EE)),
        QuickAction(Icons.Default.Search,            "Search", StatBlue,    Color(0xFFE6EEFD)),
    )
    val callbacks = listOf(onJuzClick, onGoToClick, onSearchClick)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        actions.forEachIndexed { idx, action ->
            QuickActionButton(
                action = action,
                onClick = callbacks[idx],
                isDarkMode = isDarkMode,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun QuickActionRowTwo(
    onBookmarksClick: () -> Unit,
    onFavoritesClick: () -> Unit,
    onSyncClick: () -> Unit,
    isDarkMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val actions = listOf(
        QuickAction(Icons.Default.Bookmark,      "Bookmarks", StatBlue,   Color(0xFFE6EEFD)),
        QuickAction(Icons.Default.Favorite,      "Favorites", StatOrange, Color(0xFFFEEFE2)),
        QuickAction(Icons.Default.CloudSync,     "Sync",      BadgeTeal,  Color(0xFFE5F3EC)),
    )
    val callbacks = listOf(onBookmarksClick, onFavoritesClick, onSyncClick)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        actions.forEachIndexed { idx, action ->
            QuickActionButton(
                action = action,
                onClick = callbacks[idx],
                isDarkMode = isDarkMode,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun QuickActionRowThree(
    onSettingsClick: () -> Unit,
    onHelpClick: () -> Unit,
    onAboutClick: () -> Unit,
    isDarkMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val actions = listOf(
        QuickAction(Icons.Default.Settings,      "Settings", StatGreen,   Color(0xFFE8F7EE)),
        QuickAction(Icons.Default.Help,          "Help",     BadgePurple, Color(0xFFF0E8FC)),
        QuickAction(Icons.Default.Info,          "About",    StatBlue,    Color(0xFFE6EEFD)),
    )
    val callbacks = listOf(onSettingsClick, onHelpClick, onAboutClick)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        actions.forEachIndexed { idx, action ->
            QuickActionButton(
                action = action,
                onClick = callbacks[idx],
                isDarkMode = isDarkMode,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun QuickActionButton(
    action: QuickAction,
    onClick: () -> Unit,
    isDarkMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(CircleShape)
                .background(action.bgColor),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = action.icon,
                contentDescription = action.label,
                tint = action.color,
                modifier = Modifier.size(28.dp),
            )
        }
        Text(
            text = action.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = if (isDarkMode) Color(0xFFFBF8F2) else NavDark,
            textAlign = TextAlign.Center,
        )
    }
}

// ── Reading Stats Row (3 coloured stat cards) ─────────────────────────────────

@Composable
private fun ReadingStatsRow(
    statsState: StatisticsUiState,
    isDarkMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Header with icon
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFFE8F7EE)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.BarChart,
                    contentDescription = "Reading Progress",
                    tint = StatGreen,
                    modifier = Modifier.size(24.dp),
                )
            }
            Text(
                text = "Reading Progress",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (isDarkMode) Color(0xFFFBF8F2) else NavDark,
            )
        }

        // Three stat cards
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ReadingStatCardNew(
                icon = Icons.Default.LocalFireDepartment,
                value = statsState.daily.toString(),
                label = "Today",
                sublabel = "pages",
                accentColor = StatGreen,
                bgColor = Color(0xFFE8F7EE),
                isDarkMode = isDarkMode,
                modifier = Modifier.weight(1f),
            )
            ReadingStatCardNew(
                icon = Icons.Default.DateRange,
                value = statsState.weekly.toString(),
                label = "This Week",
                sublabel = "pages",
                accentColor = StatBlue,
                bgColor = Color(0xFFE6EEFD),
                isDarkMode = isDarkMode,
                modifier = Modifier.weight(1f),
            )
            ReadingStatCardNew(
                icon = Icons.Default.Stars,
                value = statsState.monthly.toString(),
                label = "This Month",
                sublabel = "pages",
                accentColor = BadgePurple,
                bgColor = Color(0xFFF0E8FC),
                isDarkMode = isDarkMode,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ReadingStatCardNew(
    icon: ImageVector,
    value: String,
    label: String,
    sublabel: String,
    accentColor: Color,
    bgColor: Color,
    isDarkMode: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = bgColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accentColor,
                modifier = Modifier.size(32.dp),
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold,
                color = if (isDarkMode) Color(0xFFFBF8F2) else NavDark,
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isDarkMode) Color(0xFFFBF8F2) else NavDark,
                )
                Text(
                    text = sublabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isDarkMode) Color(0xFFFBF8F2).copy(alpha = 0.7f) else TextGray,
                )
            }
        }
    }
}

