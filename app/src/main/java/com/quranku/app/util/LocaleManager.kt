package com.quranku.app.util

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.quranku.app.domain.model.AppLanguage

/**
 * Thin wrapper around [AppCompatDelegate]'s per-app language APIs.
 *
 * This is intentionally not backed by DataStore/[com.quranku.app.domain.repository.SettingsRepository]:
 * AppCompat already persists the chosen locale itself (via the `autoStoreLocales`
 * manifest opt-in on API < 33, and natively via [android.app.LocaleManager] on API 33+),
 * so there is nothing else to store. [current] simply reads back whatever AppCompat
 * currently has applied.
 */
object LocaleManager {

    /** Returns the currently applied [AppLanguage], or [AppLanguage.SYSTEM_DEFAULT] if none is set. */
    fun current(): AppLanguage {
        val locales = AppCompatDelegate.getApplicationLocales()
        val tag = locales.toLanguageTags()
        
        return when {
            tag.isEmpty() || locales.isEmpty -> AppLanguage.SYSTEM_DEFAULT
            tag.startsWith("id") || tag.startsWith("in") -> AppLanguage.INDONESIAN
            tag.startsWith("en") -> AppLanguage.ENGLISH
            else -> AppLanguage.SYSTEM_DEFAULT
        }
    }

    /**
     * Applies [language] as the app's display language.
     *
     * Passing [AppLanguage.SYSTEM_DEFAULT] clears the override, reverting to the
     * device locale (English unless the device is set to Indonesian).
     *
     * Note: this recreates the current Activity so the new locale's resources are
     * reloaded — this happens automatically and does not need to be handled by callers.
     */
    fun apply(language: AppLanguage) {
        val locales = if (language.tag != null) {
            LocaleListCompat.forLanguageTags(language.tag)
        } else {
            LocaleListCompat.getEmptyLocaleList()
        }
        
        AppCompatDelegate.setApplicationLocales(locales)
    }
}
