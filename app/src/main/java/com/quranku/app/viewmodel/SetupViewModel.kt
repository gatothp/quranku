package com.quranku.app.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.quranku.app.domain.model.PackDownloadState
import com.quranku.app.domain.model.TranslationOption
import com.quranku.app.domain.repository.AssetPackRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ── Phase ─────────────────────────────────────────────────────────────────────

/**
 * Sequential phases of the first-run setup flow.
 *
 * [CHECKING] is a brief transient state while the ViewModel queries Play Asset
 * Delivery for the current pack status. For users who have already completed setup
 * this phase resolves to [DONE] in under a second without showing any visible UI.
 */
enum class SetupPhase {
    /** Querying PAD pack status; show a minimal loading indicator. */
    CHECKING,
    /** Mandatory assets pack (images + bbox.json) is not yet installed. */
    DOWNLOAD_ASSETS,
    /** Assets ready; user must select and download at least one translation. */
    SELECT_TRANSLATIONS,
    /** Setup complete; parent should navigate to the main app. */
    DONE,
}

// ── UI state ──────────────────────────────────────────────────────────────────

/**
 * Snapshot of the entire setup flow, consumed by [SetupScreen].
 *
 * @param phase Current step in the flow.
 * @param assetsState PAD download state for the mandatory Quran assets pack.
 * @param availableTranslations Ordered list of translation packs the user can choose from.
 * @param selectedPacks Pack names the user has explicitly checked for download.
 * @param translationStates Per-pack download state, keyed by pack name.
 * @param canProceed True when at least one translation pack is fully installed.
 */
data class SetupUiState(
    val phase: SetupPhase = SetupPhase.CHECKING,
    val assetsState: PackDownloadState = PackDownloadState.NotInstalled,
    val availableTranslations: List<TranslationOption> = emptyList(),
    val selectedPacks: Set<String> = emptySet(),
    val translationStates: Map<String, PackDownloadState> = emptyMap(),
    val canProceed: Boolean = false,
)

// ── ViewModel ─────────────────────────────────────────────────────────────────

/**
 * State machine for the first-run setup flow.
 *
 * **Phase transitions:**
 * ```
 * CHECKING → DONE                     (assets + translation already installed)
 * CHECKING → SELECT_TRANSLATIONS       (assets installed, no translation yet)
 * CHECKING → DOWNLOAD_ASSETS           (assets not installed)
 * DOWNLOAD_ASSETS → SELECT_TRANSLATIONS (assets become Installed)
 * SELECT_TRANSLATIONS → DONE           (user taps Continue with ≥1 translation ready)
 * ```
 *
 * The mandatory assets download is triggered automatically; the user has no choice.
 * Translation downloads are user-initiated via [toggleTranslation].
 */
class SetupViewModel(
    private val assetPackRepository: AssetPackRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(SetupUiState())
    val uiState: StateFlow<SetupUiState> = _uiState.asStateFlow()

    init {
        checkSetupState()
    }

    // ── Initialisation ────────────────────────────────────────────────────────

    private fun checkSetupState() {
        viewModelScope.launch {
            val assetsOk      = assetPackRepository.areAssetsInstalled()
            val translationOk = assetPackRepository.isAnyTranslationInstalled()

            if (assetsOk && translationOk) {
                _uiState.update { it.copy(phase = SetupPhase.DONE) }
                return@launch
            }

            val translations   = assetPackRepository.availableTranslations
            val initialStates  = translations.associate { t ->
                t.packName to PackDownloadState.NotInstalled
            }

            if (assetsOk) {
                // Assets ready — go straight to translation selection
                _uiState.update {
                    it.copy(
                        phase                = SetupPhase.SELECT_TRANSLATIONS,
                        availableTranslations = translations,
                        translationStates    = initialStates,
                    )
                }
                observeTranslationStates(translations)
            } else {
                // Need to download assets first (mandatory, auto-triggered)
                _uiState.update {
                    it.copy(
                        phase                = SetupPhase.DOWNLOAD_ASSETS,
                        availableTranslations = translations,
                        translationStates    = initialStates,
                    )
                }
                observeAssetsState()
                triggerAssetsDownload()
            }
        }
    }

    // ── Asset download handling ───────────────────────────────────────────────

    private fun observeAssetsState() {
        viewModelScope.launch {
            assetPackRepository.assetsPackState.collect { state ->
                _uiState.update { it.copy(assetsState = state) }

                // Transition to translation phase once assets are ready.
                // Guard prevents re-entering if the flow emits Installed more than once.
                if (state is PackDownloadState.Installed &&
                    _uiState.value.phase == SetupPhase.DOWNLOAD_ASSETS
                ) {
                    _uiState.update { it.copy(phase = SetupPhase.SELECT_TRANSLATIONS) }
                    observeTranslationStates(_uiState.value.availableTranslations)
                }
            }
        }
    }

    private fun triggerAssetsDownload() {
        viewModelScope.launch {
            runCatching { assetPackRepository.downloadAssetsPack() }
            // Errors surface via assetsPackState (Failed state); no extra handling needed.
        }
    }

    /** Called from the UI when the user taps "Retry" after a failed assets download. */
    fun retryAssetsDownload() = triggerAssetsDownload()

    // ── Translation download handling ─────────────────────────────────────────

    private fun observeTranslationStates(translations: List<TranslationOption>) {
        translations.forEach { option ->
            viewModelScope.launch {
                assetPackRepository.translationPackState(option.packName).collect { state ->
                    _uiState.update { current ->
                        val updatedStates = current.translationStates + (option.packName to state)
                        val canProceed = updatedStates.values.any { it is PackDownloadState.Installed }
                        current.copy(translationStates = updatedStates, canProceed = canProceed)
                    }
                }
            }
        }
    }

    /**
     * Called when the user checks or unchecks a translation in the checklist.
     *
     * Checking starts the download immediately. Unchecking removes the selection
     * but does not cancel an in-progress download (PAD cancellation can be added
     * in a future iteration).
     */
    fun toggleTranslation(packName: String, selected: Boolean) {
        _uiState.update { current ->
            val newSelected = if (selected) current.selectedPacks + packName
                              else current.selectedPacks - packName
            current.copy(selectedPacks = newSelected)
        }
        if (selected) {
            viewModelScope.launch {
                runCatching { assetPackRepository.downloadTranslation(packName) }
            }
        }
    }

    /** Called when the user taps "Continue" after at least one translation is installed. */
    fun proceed() {
        _uiState.update { it.copy(phase = SetupPhase.DONE) }
    }
}
