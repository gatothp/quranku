package com.quranku.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.quranku.app.ui.theme.QurankulTheme

/**
 * Single-Activity entry point for Quranku.
 *
 * [enableEdgeToEdge] is called before [setContent] so that the system UI (status bar +
 * navigation bar) is rendered edge-to-edge. The Compose content tree handles its own
 * window-inset padding.
 *
 * Requirements: 1.1, 10.4
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Draw behind the system bars so the page viewer is truly full-bleed.
        enableEdgeToEdge()

        setContent {
            QurankulTheme {
                // Placeholder: full app navigation graph will be wired in Task 15.1.
                QurankulApp()
            }
        }
    }
}
