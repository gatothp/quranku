package com.quranku.app.domain.model

/**
 * One searchable ayat entry backed by the Indonesian Kemenag translation corpus.
 * Used by [TranslationRepository.corpus] and [TranslationRepository.search].
 *
 * [lowerText] is a precomputed lowercase copy of [text] stored at corpus-build time
 * to avoid repeated per-query normalization during search.
 */
data class AyatEntry(
    val surat: Int,       // 1..114
    val ayat: Int,        // >= 1
    val page: Int,        // 1..604
    val text: String,     // Indonesian Kemenag translation text (original casing)
    val lowerText: String = text.lowercase() // precomputed lowercase for search
)

/**
 * A single search hit from [TranslationRepository.search].
 * The [snippet] is the matched translation text (possibly truncated for display).
 */
data class SearchMatch(
    val surat: Int,
    val ayat: Int,
    val page: Int,
    val snippet: String
)

/**
 * The result of a full-text ayat search over the translation corpus.
 * Results are ordered ascending by surat number, then by ayat number.
 * At most 50 matches are returned; [truncated] is true when more than 50 matched.
 */
data class SearchResult(
    val matches: List<SearchMatch>,  // <= 50, ordered by surat then ayat
    val truncated: Boolean           // true if total matches > 50
)
