package com.quranku.app.domain.model

/**
 * Supported UI display languages for the app.
 *
 * This controls the language of app chrome (buttons, labels, toasts, dialogs) via
 * Android's per-app language mechanism — it is independent from [ReciterOption] and
 * from the Quran *translation* edition (Kemenag/Yusuf Ali), which is a separate,
 * content-level concern handled by the Translation settings section.
 *
 * [SYSTEM_DEFAULT] clears any explicit override so the app follows the device locale,
 * resolving to Indonesian (`values-id`) if the device is set to Indonesian, and to
 * English (`values`, the default resource set) otherwise.
 *
 * Entries are ordered as they should appear in the Settings language dropdown. Display
 * names are resolved from string resources at the UI layer (see `SettingsSheet.kt`) so
 * they render in whichever language is currently active, not hardcoded here.
 */
enum class AppLanguage(
    /** BCP-47 language tag passed to AppCompatDelegate, or null for [SYSTEM_DEFAULT]. */
    val tag: String?,
) {
    SYSTEM_DEFAULT(null),
    ENGLISH("en"),
    INDONESIAN("id"),
}
