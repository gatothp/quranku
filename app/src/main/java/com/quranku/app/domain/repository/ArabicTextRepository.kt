package com.quranku.app.domain.repository

/**
 * Provides access to the Arabic Uthmani text for each ayat, loaded from
 * the bundled `arabic.json` asset file.
 *
 * The text is keyed by (surat, ayat) and intended for display above the
 * Indonesian translation in all translation views.
 */
interface ArabicTextRepository {

    /**
     * Returns the Uthmani Arabic text for the given [surat] (1..114) and [ayat] (≥ 1),
     * or null if the entry is not found.
     */
    suspend fun arabicText(surat: Int, ayat: Int): String?

    /**
     * Pre-loads the entire arabic.json into memory.
     * Safe to call multiple times — subsequent calls are no-ops.
     */
    suspend fun load()
}
