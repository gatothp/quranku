package com.quranku.app.viewmodel

import com.quranku.app.domain.model.FavoriteEntry

/**
 * Structured data for the one-shot "favorite added" snackbar message.
 *
 * Carries the raw display data rather than a pre-built sentence so the UI layer can
 * resolve the localized message via `stringResource(...)` — the ViewModel should not
 * own display text (Android string resources aren't available outside a Compose/
 * resource context).
 */
data class FavoriteAddedInfo(
    val suratDisplayName: String,
    val ayat: Int,
)

/**
 * Observable UI state for the FavoritesScreen.
 *
 * @param favorites List of all saved favorites, ordered by creation time (oldest first).
 *                  Requirement 2.3
 * @param addError true when the last add operation failed due to database error or invalid page.
 *                 The UI should display: "Could not save favorite. Please try again."
 *                 Requirement 1.7, 1.8
 * @param deleteError true when the last delete operation failed.
 *                    The UI should display: "Could not delete favorite. Please try again."
 *                    Requirement 4.6
 * @param nameTooLong true when the last rename was rejected due to name > 50 characters.
 *                    The UI should display inline: "Name must be 50 characters or fewer."
 *                    Requirement 5.6
 * @param successMessage One-shot data for the "added to favorites" snackbar (e.g. surat name
 *                       + ayat number). The UI formats the localized sentence from this.
 *                       Reset to null after the UI consumes it.
 *                       Requirement 7.5
 *
 * Requirements: 1.7, 1.8, 2.3, 2.4, 4.6, 5.6
 */
data class FavoritesUiState(
    val favorites: List<FavoriteEntry> = emptyList(),
    val addError: Boolean = false,
    val deleteError: Boolean = false,
    val nameTooLong: Boolean = false,
    val successMessage: FavoriteAddedInfo? = null
) {
    /**
     * True when no favorites are currently stored.
     * The UI should display the empty-state message: "No favorites yet."
     * Requirement 2.4
     */
    val isEmpty: Boolean get() = favorites.isEmpty()
}
