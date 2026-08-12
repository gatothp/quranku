package com.quranku.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Help
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.quranku.app.R

/**
 * Help screen — displays a guide on how to use the Quranku app.
 *
 * Organized in sections covering:
 * - Getting Started
 * - Reading
 * - Bookmarks
 * - Audio
 * - Search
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
                            imageVector = Icons.AutoMirrored.Filled.Help,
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
                .padding(horizontal = 24.dp, vertical = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // ── Getting Started ───────────────────────────────────────────
            HelpSection(
                title = stringResource(R.string.help_section_getting_started),
                content = stringResource(R.string.help_getting_started_content)
            )

            // ── Reading ───────────────────────────────────────────────────
            HelpSection(
                title = stringResource(R.string.help_section_reading),
                content = stringResource(R.string.help_reading_content)
            )

            // ── Bookmarks ─────────────────────────────────────────────────
            HelpSection(
                title = stringResource(R.string.help_section_bookmarks),
                content = stringResource(R.string.help_bookmarks_content)
            )

            // ── Audio ─────────────────────────────────────────────────────
            HelpSection(
                title = stringResource(R.string.help_section_audio),
                content = stringResource(R.string.help_audio_content)
            )

            // ── Search ────────────────────────────────────────────────────
            HelpSection(
                title = stringResource(R.string.help_section_search),
                content = stringResource(R.string.help_search_content)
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
 * A single help section with a title and body content.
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
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            content.split("\n").forEach { line ->
                if (line.startsWith("• ")) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "• ",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = line.removePrefix("• "),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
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
