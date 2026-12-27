package com.quranku.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Language
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quranku.app.R
import com.quranku.app.domain.model.PackDownloadState
import com.quranku.app.domain.model.TranslationOption
import com.quranku.app.viewmodel.SetupPhase
import com.quranku.app.viewmodel.SetupUiState

// ── Design tokens ─────────────────────────────────────────────────────────────

private val SetupHeaderGreen      = Color(0xFF1B5E35)
private val SetupHeaderLightGreen = Color(0xFF2E7D52)

// ── Public entry point ────────────────────────────────────────────────────────

/**
 * First-run setup screen, rendered in two sequential phases:
 *
 * 1. **DOWNLOAD_ASSETS** – mandatory Quran page images + bbox.json download.
 *    Shows a progress bar; user cannot skip this step.
 *
 * 2. **SELECT_TRANSLATIONS** – translation checklist.
 *    User checks desired languages; at least one must be installed to proceed.
 *
 * The [SetupPhase.CHECKING] phase is handled by the parent (shows nothing or a brief
 * splash), and [SetupPhase.DONE] triggers navigation in the parent — this composable
 * renders nothing for those two phases.
 *
 * @param uiState Current setup state from [SetupViewModel].
 * @param onToggleTranslation Called when the user checks/unchecks a translation row.
 * @param onRetryAssets Called when the user taps "Retry" after a failed assets download.
 * @param onProceed Called when the user taps "Continue" in the translation phase.
 */
@Composable
fun SetupScreen(
    uiState: SetupUiState,
    onToggleTranslation: (packName: String, selected: Boolean) -> Unit,
    onRetryAssets: () -> Unit,
    onProceed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        when (uiState.phase) {
            SetupPhase.CHECKING -> CheckingContent()

            SetupPhase.DOWNLOAD_ASSETS -> DownloadAssetsContent(
                state   = uiState.assetsState,
                onRetry = onRetryAssets,
            )

            SetupPhase.SELECT_TRANSLATIONS -> SelectTranslationsContent(
                translations      = uiState.availableTranslations,
                selectedPacks     = uiState.selectedPacks,
                translationStates = uiState.translationStates,
                canProceed        = uiState.canProceed,
                onToggle          = onToggleTranslation,
                onProceed         = onProceed,
            )

            SetupPhase.DONE -> Unit // parent handles navigation
        }
    }
}

// ── CHECKING phase ────────────────────────────────────────────────────────────

@Composable
private fun CheckingContent() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = Icons.Default.AutoStories,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(24.dp))
            CircularProgressIndicator(
                modifier = Modifier.size(32.dp),
                strokeCap = StrokeCap.Round,
            )
        }
    }
}

// ── DOWNLOAD_ASSETS phase ─────────────────────────────────────────────────────

@Composable
private fun DownloadAssetsContent(
    state: PackDownloadState,
    onRetry: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {

        // ── Header ────────────────────────────────────────────────────────────
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(SetupHeaderGreen, SetupHeaderLightGreen),
                    )
                ),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Image(
                    painter = painterResource(R.drawable.logo_transp),
                    contentDescription = "Quranku logo",
                    modifier = Modifier.size(96.dp),
                    contentScale = ContentScale.Fit,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Quranku",
                    color = Color.White,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        // ── Content ───────────────────────────────────────────────────────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = when (state) {
                    is PackDownloadState.Failed  -> "Download failed"
                    PackDownloadState.Installed  -> "Download complete"
                    else                         -> "Setting up your Quran"
                },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text = "Downloading page images. This is required and happens only once.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(32.dp))

            // ── Progress area ─────────────────────────────────────────────────
            when (state) {
                is PackDownloadState.Downloading -> {
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        strokeCap = StrokeCap.Round,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = formatBytes(state.bytesDownloaded),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "${(state.progress * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = formatBytes(state.totalBytes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                PackDownloadState.Pending, PackDownloadState.NotInstalled -> {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        strokeCap = StrokeCap.Round,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = if (state == PackDownloadState.Pending)
                            "Waiting for download to start…"
                        else
                            "Starting download…",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                is PackDownloadState.Failed -> {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(48.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Could not download the page images. Please check your connection and try again.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = onRetry) {
                        Icon(
                            imageVector = Icons.Default.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Retry")
                    }
                }

                PackDownloadState.Installed -> {
                    // Should not render here — ViewModel transitions to SELECT_TRANSLATIONS
                    CircularProgressIndicator(modifier = Modifier.size(32.dp))
                }
            }
        }
    }
}

// ── SELECT_TRANSLATIONS phase ─────────────────────────────────────────────────

@Composable
private fun SelectTranslationsContent(
    translations: List<TranslationOption>,
    selectedPacks: Set<String>,
    translationStates: Map<String, PackDownloadState>,
    canProceed: Boolean,
    onToggle: (packName: String, selected: Boolean) -> Unit,
    onProceed: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxSize()) {

        // ── Header ────────────────────────────────────────────────────────────
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(SetupHeaderGreen, SetupHeaderLightGreen),
                    )
                )
                .padding(horizontal = 24.dp, vertical = 28.dp),
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Language,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = "Choose a translation",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "At least one translation is required to continue.",
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        // ── Translation list ──────────────────────────────────────────────────
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Spacer(Modifier.height(8.dp)) }

            items(translations, key = { it.packName }) { option ->
                val packState = translationStates[option.packName] ?: PackDownloadState.NotInstalled
                val isSelected = option.packName in selectedPacks || packState is PackDownloadState.Installed
                val isCheckable = packState is PackDownloadState.NotInstalled || packState is PackDownloadState.Failed

                TranslationOptionCard(
                    option      = option,
                    packState   = packState,
                    isSelected  = isSelected,
                    isCheckable = isCheckable,
                    onToggle    = { checked -> onToggle(option.packName, checked) },
                )
            }

            item { Spacer(Modifier.height(8.dp)) }
        }

        // ── Bottom action area ────────────────────────────────────────────────
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            AnimatedVisibility(visible = !canProceed) {
                Text(
                    text = "Select at least one translation to continue",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            Button(
                onClick  = onProceed,
                enabled  = canProceed,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
            ) {
                Text("Continue", fontSize = 16.sp)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "You can download more translations later in Settings.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

// ── Translation option card ───────────────────────────────────────────────────

@Composable
private fun TranslationOptionCard(
    option: TranslationOption,
    packState: PackDownloadState,
    isSelected: Boolean,
    isCheckable: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                             else MaterialTheme.colorScheme.surfaceVariant,
        ),
        shape = RoundedCornerShape(12.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked  = isSelected,
                    onCheckedChange = onToggle,
                    enabled  = isCheckable || isSelected,
                )
                Spacer(Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = option.displayName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    Text(
                        text = option.sizeLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                PackStatusIndicator(state = packState)
            }

            // Inline download progress bar
            AnimatedVisibility(
                visible = packState is PackDownloadState.Downloading,
                enter   = fadeIn(),
                exit    = fadeOut(),
            ) {
                val downloadingState = packState as? PackDownloadState.Downloading
                if (downloadingState != null) {
                    Column(modifier = Modifier.padding(top = 10.dp)) {
                        LinearProgressIndicator(
                            progress = { downloadingState.progress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            strokeCap = StrokeCap.Round,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "${(downloadingState.progress * 100).toInt()}% — ${formatBytes(downloadingState.bytesDownloaded)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Pending state label
            AnimatedVisibility(visible = packState == PackDownloadState.Pending) {
                Text(
                    text = "Waiting to download…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }

            // Error state label
            AnimatedVisibility(visible = packState is PackDownloadState.Failed) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Download failed — tap the checkbox to retry",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

// ── Status indicator ──────────────────────────────────────────────────────────

@Composable
private fun PackStatusIndicator(state: PackDownloadState) {
    when (state) {
        PackDownloadState.Installed -> Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = "Installed",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        is PackDownloadState.Downloading, PackDownloadState.Pending -> CircularProgressIndicator(
            modifier = Modifier.size(24.dp),
            strokeWidth = 2.dp,
            strokeCap = StrokeCap.Round,
        )
        is PackDownloadState.Failed -> Icon(
            imageVector = Icons.Default.ErrorOutline,
            contentDescription = "Failed",
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(24.dp),
        )
        PackDownloadState.NotInstalled -> Icon(
            imageVector = Icons.Default.CloudDownload,
            contentDescription = "Available",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(24.dp),
        )
    }
}

// ── Utilities ─────────────────────────────────────────────────────────────────

private fun formatBytes(bytes: Long): String = when {
    bytes <= 0            -> "—"
    bytes < 1_024L        -> "$bytes B"
    bytes < 1_048_576L    -> "${bytes / 1_024} KB"
    else                  -> "${"%.1f".format(bytes / 1_048_576.0)} MB"
}
