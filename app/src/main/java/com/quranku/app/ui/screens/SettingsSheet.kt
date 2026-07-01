package com.quranku.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * A [ModalBottomSheet] displaying app settings.
 *
 * Settings:
 * - Translation: choose between Indonesian (Kemenag) and English (Yusuf Ali)
 * - Lock screen orientation: prevents auto-rotation
 * - Landscape orientation: forces landscape mode (only when lock is enabled)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    translationLanguage: String,
    lockOrientation: Boolean,
    landscapeOrientation: Boolean,
    darkModeEnabled: Boolean,
    onTranslationLanguageChanged: (String) -> Unit,
    onLockOrientationChanged: (Boolean) -> Unit,
    onLandscapeOrientationChanged: (Boolean) -> Unit,
    onDarkModeChanged: (Boolean) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState       = sheetState,
        modifier         = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(top = 8.dp, bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            // Title
            Text(
                text = "Settings",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = 4.dp),
            )

            // ── Translation section ───────────────────────────────────────
            Text(
                text = "Translation",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 0.dp, top = 4.dp),
            )

            // Indonesian (Kemenag)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onTranslationLanguageChanged("id") }
                    .padding(vertical = 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = translationLanguage == "id",
                    onClick = { onTranslationLanguageChanged("id") },
                )
                Text(
                    text = "Indonesian (Kemenag)",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }

            // English (Yusuf Ali)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onTranslationLanguageChanged("en") }
                    .padding(vertical = 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = translationLanguage == "en",
                    onClick = { onTranslationLanguageChanged("en") },
                )
                Text(
                    text = "English (Yusuf Ali)",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // ── Appearance section ─────────────────────────────────────────
            Text(
                text = "Appearance",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 0.dp, top = 4.dp),
            )

            // Dark Mode checkbox
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onDarkModeChanged(!darkModeEnabled) }
                    .padding(vertical = 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = darkModeEnabled,
                    onCheckedChange = onDarkModeChanged,
                )
                Text(
                    text = "Dark Mode",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // ── Display section ───────────────────────────────────────────
            Text(
                text = "Display",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 0.dp, top = 4.dp),
            )

            // Lock screen orientation
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onLockOrientationChanged(!lockOrientation) }
                    .padding(vertical = 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = lockOrientation,
                    onCheckedChange = onLockOrientationChanged,
                )
                Text(
                    text = "Lock screen orientation",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }

            // Landscape orientation
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = lockOrientation) {
                        onLandscapeOrientationChanged(!landscapeOrientation)
                    }
                    .padding(vertical = 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = landscapeOrientation,
                    onCheckedChange = onLandscapeOrientationChanged,
                    enabled = lockOrientation,
                )
                Text(
                    text = "Landscape orientation",
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (lockOrientation)
                        MaterialTheme.colorScheme.onSurface
                    else
                        MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}
