package com.quranku.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.quranku.app.R
import com.quranku.app.domain.model.AudioPlaybackState
import com.quranku.app.viewmodel.AyatContextMenuState

/**
 * Floating context menu shown after a successful long-press on an ayat.
 *
 * Rendered as a [Popup] positioned near the touch point. Contains:
 * - A label showing the ayat reference (e.g. "Al-Fatihah 1")
 * - A play audio icon button
 * - A translation icon button
 * - A favorite icon button (star bitmap)
 * - A "Ask ChatGPT" icon button (more bitmap) — last in the row
 *
 * Position is clamped to remain within the visible screen area (Requirement 5.7).
 * A [BackHandler] dismisses the menu on back-press (Requirement 5.5).
 * Tapping outside the popup dismisses it (Requirement 5.4).
 *
 * Requirements: 5.1–5.7
 */
@Composable
fun AyatContextMenu(
    state: AyatContextMenuState.Visible,
    starFilledBitmap: ImageBitmap?,
    starHollowBitmap: ImageBitmap?,
    moreBitmap: ImageBitmap? = null,
    audioPlaybackState: AudioPlaybackState = AudioPlaybackState.Idle,
    onPlayAudio: () -> Unit = {},
    onTranslation: () -> Unit,
    onFavorite: () -> Unit,
    onAskChatGpt: () -> Unit = {},
    onDismiss: () -> Unit,
) {
    // Back-press dismisses without action (Requirement 5.5)
    BackHandler { onDismiss() }

    val density = LocalDensity.current
    val configuration = LocalConfiguration.current

    // Screen dimensions in pixels for clamping
    val screenWidthPx  = with(density) { configuration.screenWidthDp.dp.roundToPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.roundToPx() }

    // We measure the popup content size to compute clamped offset
    var popupSize by remember { mutableStateOf(IntSize.Zero) }

    // Touch position in pixels
    val touchX = state.screenPosition.x.toInt()
    val touchY = state.screenPosition.y.toInt()

    // Clamp so the popup stays on screen (Requirement 5.7)
    val clampedX = touchX.coerceIn(0, (screenWidthPx  - popupSize.width).coerceAtLeast(0))
    val clampedY = touchY.coerceIn(0, (screenHeightPx - popupSize.height).coerceAtLeast(0))

    Popup(
        offset = IntOffset(clampedX, clampedY),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = true)
    ) {
        Card(
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .onGloballyPositioned { coords ->
                    popupSize = coords.size
                }
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(0.dp)
            ) {
                // Label: "Al-Fatihah 1" format
                Text(
                    text = "${state.suratDisplayName} ${state.ayatRef.ayat}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp)
                )

                // Action row: Play Audio + Translation + Favorite icons
                Row(
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Play audio icon (tap to play/stop recitation)
                    val isPlayingThis = audioPlaybackState is AudioPlaybackState.Playing &&
                        audioPlaybackState.ref.surat == state.ayatRef.surat &&
                        audioPlaybackState.ref.ayat  == state.ayatRef.ayat
                    val isLoadingThis = audioPlaybackState is AudioPlaybackState.Downloading &&
                        audioPlaybackState.ref.surat == state.ayatRef.surat &&
                        audioPlaybackState.ref.ayat  == state.ayatRef.ayat
                    IconButton(onClick = onPlayAudio) {
                        if (isLoadingThis) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.PlayCircle,
                                contentDescription = if (isPlayingThis)
                                    stringResource(R.string.audio_stop_desc)
                                else
                                    stringResource(R.string.reader_play_recitation),
                                tint = if (isPlayingThis)
                                    MaterialTheme.colorScheme.primary
                                else
                                    MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    // Translation icon (Requirement 5.2, 6.1)
                    IconButton(onClick = onTranslation) {
                        Icon(
                            imageVector = Icons.Outlined.Language,
                            contentDescription = stringResource(
                                R.string.translation_view_for_desc,
                                state.suratDisplayName,
                                state.ayatRef.ayat,
                            )
                        )
                    }

                    // Favorite toggle icon (Requirement 5.2, 7.1)
                    IconButton(onClick = onFavorite) {
                        val bitmap = if (state.isFavorited) starFilledBitmap else starHollowBitmap
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = if (state.isFavorited)
                                    stringResource(R.string.favorite_remove_desc)
                                else
                                    stringResource(R.string.action_add_to_favorites),
                                contentScale = ContentScale.Fit,
                                colorFilter = ColorFilter.tint(
                                    if (state.isFavorited)
                                        MaterialTheme.colorScheme.primary
                                    else
                                        MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.size(24.dp)
                            )
                        } else {
                            // Fallback text when bitmap unavailable
                            Text(
                                text = if (state.isFavorited) "★" else "☆",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                    }

                    // Ask ChatGPT icon — last in the row
                    IconButton(onClick = onAskChatGpt) {
                        if (moreBitmap != null) {
                            Image(
                                bitmap = moreBitmap,
                                contentDescription = stringResource(R.string.ask_chatgpt_desc),
                                contentScale = ContentScale.Fit,
                                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.onSurface),
                                modifier = Modifier.size(24.dp)
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.Language,
                                contentDescription = stringResource(R.string.ask_chatgpt_desc),
                                tint = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}
