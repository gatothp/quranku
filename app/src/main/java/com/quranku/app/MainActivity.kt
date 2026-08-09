package com.quranku.app

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.quranku.app.ui.theme.QurankulTheme

/**
 * Single-Activity entry point for Quranku.
 *
 * Extends [AppCompatActivity] (rather than the plain `ComponentActivity`) so that
 * [androidx.appcompat.app.AppCompatDelegate.setApplicationLocales] can reliably switch the
 * app's language below API 33 — the AndroidX compat path for per-app language preferences
 * requires an AppCompatActivity context on those versions.
 *
 * [enableEdgeToEdge] is called before [setContent] so that the system UI (status bar +
 * navigation bar) is rendered edge-to-edge. The Compose content tree handles its own
 * window-inset padding.
 *
 * Requirements: 1.1, 10.4
 */
class MainActivity : AppCompatActivity() {

    override fun attachBaseContext(newBase: android.content.Context) {
        // Apply the stored locale before Activity is created
        // This ensures resources are resolved with the correct locale from the start
        val locales = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales()
        
        val context = if (!locales.isEmpty) {
            val config = android.content.res.Configuration(newBase.resources.configuration)
            // Convert LocaleListCompat to LocaleList
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                config.setLocales(android.os.LocaleList.forLanguageTags(locales.toLanguageTags()))
            } else {
                @Suppress("DEPRECATION")
                config.locale = locales.get(0)
            }
            newBase.createConfigurationContext(config)
        } else {
            newBase
        }
        super.attachBaseContext(context)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Set default language logic:
        // - If user has explicitly set a language preference, use it
        // - If device is set to Indonesian, use Indonesian
        // - Otherwise, default to English
        val currentLocales = androidx.appcompat.app.AppCompatDelegate.getApplicationLocales()
        if (currentLocales.isEmpty) {
            val deviceLocale = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                resources.configuration.locales[0].language
            } else {
                @Suppress("DEPRECATION")
                resources.configuration.locale.language
            }
            
            // Only set Indonesian if device is Indonesian, otherwise default to English
            if (deviceLocale != "in" && deviceLocale != "id") {
                val englishLocales = androidx.core.os.LocaleListCompat.forLanguageTags("en")
                androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(englishLocales)
            }
            // If device is Indonesian (in/id), do nothing - let it use values-in/values-id naturally
        }

        // Draw behind the system bars so the page viewer is truly full-bleed.
        enableEdgeToEdge()

        setContent {
            val app = applicationContext as QurankulApplication
            // Observe the user's dark-mode preference from settings so the entire
            // MaterialTheme (including ModalBottomSheets like GoToAyatSheet) responds.
            val darkModeEnabled by app.settingsRepository.darkMode.collectAsState(initial = false)

            QurankulTheme(darkTheme = darkModeEnabled) {
                QurankulApp()
            }
        }
    }
}
