package com.quranku.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay

// ── State ─────────────────────────────────────────────────────────────────────

/**
 * Holds the visibility and message for a [CopyToast].
 *
 * Use [show] to display a message, then the toast auto-dismisses after
 * [AUTO_DISMISS_MS] milliseconds.
 */
class CopyToastState {
    var message by mutableStateOf<String?>(null)
        private set

    fun show(text: String) {
        message = text
    }

    fun dismiss() {
        message = null
    }

    companion object {
        const val AUTO_DISMISS_MS = 2000L
    }
}

@Composable
fun rememberCopyToastState(): CopyToastState = remember { CopyToastState() }

// ── Composable ────────────────────────────────────────────────────────────────

/**
 * A themed, icon-free notification popup that appears at the bottom of the screen
 * and auto-dismisses after 2 seconds. Adapts to light/dark theme via
 * [MaterialTheme.colorScheme].
 *
 * Place this at the root of the composable that owns the copy action so it draws
 * on top of all content.
 *
 * Usage:
 * ```kotlin
 * val toastState = rememberCopyToastState()
 * CopyToast(state = toastState)
 *
 * // trigger from a click handler:
 * toastState.show("Halaman 5 dikopi")
 * ```
 */
@Composable
fun CopyToast(
    state: CopyToastState,
    modifier: Modifier = Modifier,
) {
    val message = state.message

    // Auto-dismiss after delay whenever a message appears
    LaunchedEffect(message) {
        if (message != null) {
            delay(CopyToastState.AUTO_DISMISS_MS)
            state.dismiss()
        }
    }

    if (message != null) {
        Popup(
            alignment = Alignment.BottomCenter,
            properties = PopupProperties(focusable = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 72.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                AnimatedVisibility(
                    visible = message != null,
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                        tonalElevation = 4.dp,
                        shadowElevation = 4.dp,
                        modifier = modifier.wrapContentSize(),
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        )
                    }
                }
            }
        }
    }
}
