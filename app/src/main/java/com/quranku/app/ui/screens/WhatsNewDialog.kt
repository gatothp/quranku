package com.quranku.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ── Release notes data ────────────────────────────────────────────────────────

data class ReleaseNote(
    val version: String,
    val date: String,
    val changes: List<String>,
)

/**
 * Add a new entry at the TOP of this list for every release.
 * The dialog shows only the latest entry (index 0).
 */
val releaseNotes: List<ReleaseNote> = listOf(
    ReleaseNote(
        version = "1.2.1",
        date    = "December 2026",
        changes = listOf(
            "Fixed Google Sign-In on all installation types",
            "Surat name suggestions in Go To feature",
            "Improved loading speed after setup",
            "Quranku logo on setup screen",
        ),
    ),
    ReleaseNote(
        version = "1.2.0",
        date    = "December 2026",
        changes = listOf(
            "Bookmarks feature with Tilawah tracking",
            "Reading statistics (daily, weekly, monthly)",
            "Cloud sync via Google Sign-In",
            "Indonesian translation (Kemenag)",
            "Audio recitation support",
        ),
    ),
)

// ── Dialog ────────────────────────────────────────────────────────────────────

/**
 * Shows the What's New dialog for the latest release.
 *
 * Triggered automatically when [currentVersion] differs from [lastSeenVersion].
 * Dismissed by tapping "Got it", which records the current version via [onDismiss].
 */
@Composable
fun WhatsNewDialog(
    currentVersion: String,
    lastSeenVersion: String,
    onDismiss: () -> Unit,
) {
    val latest = releaseNotes.firstOrNull() ?: return

    // Only show if the user hasn't seen this version yet
    if (currentVersion == lastSeenVersion) return
    // Don't show on very first install (no version stored yet = "")
    // but DO show for all subsequent updates
    // Show on first install too — welcome message
    if (lastSeenVersion.isEmpty() && releaseNotes.size <= 1) return

    val greenColor = Color(0xFF1B5E20)

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.NewReleases,
                contentDescription = null,
                tint = greenColor,
                modifier = Modifier.size(32.dp),
            )
        },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "What's New",
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Version ${latest.version} · ${latest.date}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                latest.changes.forEach { change ->
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            text = "•",
                            color = greenColor,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(end = 8.dp, top = 1.dp),
                        )
                        Text(
                            text = change,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = greenColor),
            ) {
                Text("Got it", color = Color.White)
            }
        },
    )
}
