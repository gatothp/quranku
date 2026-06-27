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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * A [ModalBottomSheet] displaying app settings with checkbox options.
 *
 * Current settings:
 * - Lock screen orientation: prevents auto-rotation.
 * - Landscape orientation: forces landscape mode (only meaningful when lock is enabled).
 *
 * @param lockOrientation       Current state of the lock orientation setting.
 * @param landscapeOrientation  Current state of the landscape orientation setting.
 * @param onLockOrientationChanged  Called when lock orientation checkbox is toggled.
 * @param onLandscapeOrientationChanged Called when landscape orientation checkbox is toggled.
 * @param onDismissRequest      Called when the sheet should close.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    lockOrientation: Boolean,
    landscapeOrientation: Boolean,
    onLockOrientationChanged: (Boolean) -> Unit,
    onLandscapeOrientationChanged: (Boolean) -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Title
            Text(
                text = "Settings",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = 8.dp),
            )

            // Lock screen orientation
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onLockOrientationChanged(!lockOrientation) }
                    .padding(vertical = 8.dp),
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
                    .padding(vertical = 8.dp),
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
