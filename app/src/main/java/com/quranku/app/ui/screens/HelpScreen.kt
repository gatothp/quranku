package com.quranku.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.quranku.app.R

/**
 * Help screen — displays a guide on how to use the Quranku app.
 *
 * Organized in sections covering:
 * - Opening Quran
 * - Reading
 * - Bookmarks vs Favorites
 * - Settings
 * - Tilawah Progress
 * - Sync
 *
 * Content is available in both English and Indonesian via string resources.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.help_title)) },
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.help_close_desc)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(innerPadding)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ── Opening Quran ─────────────────────────────────────────────
            HelpSection(
                title = stringResource(R.string.help_section_opening_quran),
                content = stringResource(R.string.help_opening_quran_content)
            )

            // ── Reading ───────────────────────────────────────────────────
            HelpSection(
                title = stringResource(R.string.help_section_reading),
                content = stringResource(R.string.help_reading_content)
            )

            // ── Bookmarks vs Favorites ────────────────────────────────────
            HelpSection(
                title = stringResource(R.string.help_section_bookmarks),
                content = stringResource(R.string.help_bookmarks_content)
            )

            // ── Settings ──────────────────────────────────────────────────
            HelpSection(
                title = stringResource(R.string.help_section_settings),
                content = stringResource(R.string.help_settings_content)
            )

            // ── Tilawah Progress ──────────────────────────────────────────
            HelpSection(
                title = stringResource(R.string.help_section_tilawah_progress),
                content = stringResource(R.string.help_tilawah_progress_content)
            )

            // ── Sync ──────────────────────────────────────────────────────
            HelpSection(
                title = stringResource(R.string.help_section_sync),
                content = stringResource(R.string.help_sync_content)
            )

            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * A collapsible help section with dark green title and interactive expand/collapse.
 *
 * Lines starting with "• " are rendered with a hanging indent so that
 * overflow text aligns under the text, not under the bullet.
 */
@Composable
private fun HelpSection(
    title: String,
    content: String,
    modifier: Modifier = Modifier,
) {
    var isExpanded by remember { mutableStateOf(false) }
    // Dark green for light mode, light green for dark mode
    val titleColor = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        Color(0xFF1B5E20) // Dark Green for light mode
    } else {
        Color(0xFF81C784) // Light Green for dark mode
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            // Title Row (clickable)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isExpanded = !isExpanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (isExpanded) "Collapse" else "Expand",
                    tint = titleColor
                )
            }

            // Content (collapsible)
            if (isExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    content.split("\n").forEach { line ->
                        when {
                            line.trim().isEmpty() -> {
                                Spacer(Modifier.height(4.dp))
                            }
                            line.startsWith("• ") -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "•",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = titleColor.copy(alpha = 0.7f),
                                    )
                                    Text(
                                        text = line.removePrefix("• "),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            line.startsWith("  —") || line.startsWith("  -") -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "—",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = titleColor.copy(alpha = 0.5f),
                                    )
                                    Text(
                                        text = line.trim().removePrefix("—").removePrefix("-").trim(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.9f),
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            else -> {
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
