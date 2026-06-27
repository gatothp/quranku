package com.quranku.app.domain

import com.quranku.app.domain.model.AyatEntry
import com.quranku.app.domain.model.SearchMatch
import com.quranku.app.domain.model.SearchResult

/**
 * Pure, stateless implementation of the ayat full-text search algorithm.
 *
 * Extracted into a standalone object so it can be:
 *  - Delegated to from [com.quranku.app.data.TranslationRepositoryImpl.search]
 *  - Property- and unit-tested on the JVM without any Android [Context] dependency
 *
 * Requirements: 6.2, 6.3, 6.4
 */
object TranslationSearch {

    /** Maximum number of results returned from a single search call. */
    const val MAX_RESULTS = 50

    /**
     * Performs a case-insensitive substring search over [corpus].
     *
     * Behaviour:
     * - If [query] is empty, returns an empty [SearchResult] with [SearchResult.truncated] = false.
     * - Otherwise, lowercases [query] once and scans [corpus] in iteration order.
     *   [corpus] is expected to be ordered ascending by surat then ayat (the order guaranteed
     *   by [com.quranku.app.data.TranslationRepositoryImpl.corpus]), so result ordering is
     *   automatically correct — no extra sort is needed.
     * - Each [AyatEntry] whose [AyatEntry.text] contains [query] (case-insensitive) produces
     *   a [SearchMatch] carrying the surat, ayat, page, and the full translation text as the
     *   snippet.
     * - At most [MAX_RESULTS] (50) matches are returned.
     * - [SearchResult.truncated] is set to `true` when the total number of matches in [corpus]
     *   exceeds [MAX_RESULTS].
     *
     * Requirements: 6.2, 6.3, 6.4
     */
    fun search(query: String, corpus: List<AyatEntry>): SearchResult {
        if (query.isEmpty()) return SearchResult(emptyList(), false)

        val lowerQuery = query.lowercase()
        val collected = mutableListOf<SearchMatch>()
        var totalMatches = 0

        for (entry in corpus) {
            if (entry.lowerText.contains(lowerQuery)) {
                totalMatches++
                // Collect one extra beyond the cap so we can detect truncation while
                // keeping the implementation a single linear pass.
                if (totalMatches <= MAX_RESULTS + 1) {
                    collected.add(
                        SearchMatch(
                            surat   = entry.surat,
                            ayat    = entry.ayat,
                            page    = entry.page,
                            snippet = entry.text
                        )
                    )
                }
                // Early exit: once we have confirmed more than MAX_RESULTS matches AND have
                // collected enough to set the truncated flag we can stop scanning.
                if (totalMatches > MAX_RESULTS && collected.size > MAX_RESULTS) break
            }
        }

        val truncated = totalMatches > MAX_RESULTS
        val matches = if (truncated) collected.take(MAX_RESULTS) else collected
        return SearchResult(matches = matches, truncated = truncated)
    }
}
