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
     * Performs a case-insensitive word-AND search over [corpus].
     *
     * Behaviour:
     * - If [query] is blank, returns an empty [SearchResult] with [SearchResult.truncated] = false.
     * - Otherwise, lowercases [query] and splits it into individual words (on whitespace).
     *   An [AyatEntry] matches only when **all** words are present somewhere in its text
     *   (each as a substring, case-insensitive). Word order and adjacency are irrelevant —
     *   e.g. "allah batas" matches any ayat containing both "allah" and "batas".
     * - Single-word queries behave exactly as before (substring match).
     * - [corpus] is expected to be ordered ascending by surat then ayat (the order guaranteed
     *   by [com.quranku.app.data.TranslationRepositoryImpl.corpus]), so result ordering is
     *   automatically correct — no extra sort is needed.
     * - At most [MAX_RESULTS] (50) matches are returned.
     * - [SearchResult.truncated] is set to `true` when the total number of matches in [corpus]
     *   exceeds [MAX_RESULTS].
     *
     * Requirements: 6.2, 6.3, 6.4
     */
    fun search(query: String, corpus: List<AyatEntry>): SearchResult {
        val words = query.lowercase().trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return SearchResult(emptyList(), false)

        val collected = mutableListOf<SearchMatch>()
        var totalMatches = 0

        for (entry in corpus) {
            if (words.all { word -> entry.lowerText.contains(word) }) {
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
