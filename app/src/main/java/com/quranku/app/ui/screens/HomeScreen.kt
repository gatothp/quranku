package com.quranku.app.ui.screens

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.Image
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import android.graphics.BitmapFactory
import com.quranku.app.R
import com.quranku.app.domain.model.BookmarkEntry
import com.quranku.app.domain.model.BookmarkType
import com.quranku.app.viewmodel.BookmarkUiState
import com.quranku.app.viewmodel.BookmarkViewModel
import com.quranku.app.viewmodel.StatisticsUiState
import com.quranku.app.viewmodel.StatisticsViewModel

/**
 * Home screen — the first screen shown when the app launches.
 * Displays reading statistics and bookmarks in a modern, interactive layout.
 */
@Composable
fun HomeScreen(
    statisticsViewModel: StatisticsViewModel,
    bookmarkViewModel: BookmarkViewModel,
    lastPage: Int,
    onContinueReading: () -> Unit,
    onBookmarkTap: (BookmarkEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val statsState by statisticsViewModel.uiState.collectAsState()
    val bookmarkState by bookmarkViewModel.uiState.collectAsState()

    LaunchedEffect(Unit) {
        statisticsViewModel.loadStats()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // ── Header ────────────────────────────────────────────────────────
        item {
            val context = LocalContext.current
            var textBitmap by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
            
            LaunchedEffect(Unit) {
                try {
                    val inputStream = context.assets.open("quranku-text.png")
                    val bitmap = BitmapFactory.decodeStream(inputStream)
                    inputStream.close()
                    if (bitmap != null) {
                        textBitmap = bitmap.asImageBitmap()
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
            
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 19.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Image(
                    painter = painterResource(id = R.mipmap.ic_launcher_round),
                    contentDescription = "App icon",
                    modifier = Modifier.size(48.dp),
                )
                
                if (textBitmap != null) {
                    Image(
                        bitmap = textBitmap!!,
                        contentDescription = "Quranku text",
                        modifier = Modifier
                            .height(40.dp)
                            .width(140.dp),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Text(
                        text = "Quranku",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        // ── Continue Reading Card ─────────────────────────────────────────
        item {
            ContinueReadingCard(
                lastPage = lastPage,
                onContinue = onContinueReading,
            )
        }

        // ── Statistics Section ─────────────────────────────────────────────
        item {
            StatisticsSection(statsState = statsState)
        }

        // ── Bookmarks Section ─────────────────────────────────────────────
        item {
            Text(
                text = "🔖 Bookmarks",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }

        if (bookmarkState.isEmpty) {
            item {
                Text(
                    text = "No bookmarks yet. Add bookmarks from the reader.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
        } else {
            items(
                items = bookmarkState.bookmarks,
                key = { it.id }
            ) { entry ->
                BookmarkRow(
                    entry = entry,
                    onClick = { onBookmarkTap(entry) },
                )
            }
        }
    }
}

// ── Continue Reading Card ─────────────────────────────────────────────────────

@Composable
private fun ContinueReadingCard(
    lastPage: Int,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onContinue() }
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp),
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Continue Reading",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    text = "Page $lastPage",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
                )
            }
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = "Continue",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

// ── Statistics Section ────────────────────────────────────────────────────────

@Composable
private fun StatisticsSection(
    statsState: StatisticsUiState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "📊 Reading Progress",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatCard(
                label = "Today",
                value = statsState.daily,
                modifier = Modifier.weight(1f),
            )
            StatCard(
                label = "This Week",
                value = statsState.weekly,
                modifier = Modifier.weight(1f),
            )
            StatCard(
                label = "This Month",
                value = statsState.monthly,
                modifier = Modifier.weight(1f),
            )
        }

        if (statsState.allZero) {
            Text(
                text = "Start reading to track your progress ✨",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: Int,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = "$value",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

// ── Bookmark Row ──────────────────────────────────────────────────────────────

@Composable
private fun BookmarkRow(
    entry: BookmarkEntry,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 1.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val icon = when (entry.type) {
                BookmarkType.TILAWAH -> Icons.Default.Bookmark
                BookmarkType.DYNAMIC -> Icons.Default.Bookmark
                BookmarkType.STATIC  -> Icons.Outlined.BookmarkBorder
            }
            val typeLabel = when (entry.type) {
                BookmarkType.TILAWAH -> "🎧 Tilawah"
                BookmarkType.DYNAMIC -> "📌 Reading"
                BookmarkType.STATIC  -> "📑 Bookmark"
            }

            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "$typeLabel · Page ${entry.page}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
