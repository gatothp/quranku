package com.quranku.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.quranku.app.domain.model.RangePlaybackConfig
import com.quranku.app.domain.model.RangePlaybackState

/**
 * The ayat range that spans a single Quran page — used to pre-fill [AudioRangeSheet].
 *
 * @param fromSurat First surat on the page.
 * @param fromAyat  First ayat on the page (within [fromSurat]).
 * @param toSurat   Last surat on the page.
 * @param toAyat    Last ayat on the page (within [toSurat]).
 */
data class PageAyatRange(
    val fromSurat: Int,
    val fromAyat: Int,
    val toSurat: Int,
    val toAyat: Int,
)

/**
 * Modal bottom sheet for configuring and controlling range-based Quran recitation.
 *
 * The user selects:
 * - **From** surat (1–114) and ayat
 * - **To** surat (≥ from surat) and ayat
 * - **Loop count** — 1, 2, 3, 5, 10, or ∞ (infinite)
 *
 * While a session is active the sheet shows a live status banner and a Stop button.
 *
 * @param suratNames         Map of surat number → display name (e.g. 1 → "Al-Fatihah").
 * @param maxAyatForSurat    Returns the maximum ayat number for a given surat number.
 * @param currentPage        Currently displayed Quran page — used to pre-fill from/to defaults.
 * @param pageAyatRange      Returns (fromSurat, fromAyat, toSurat, toAyat) for the page:
 *                           first ayat on the page as the "from" end, last ayat as the "to" end.
 *                           Returns null when the index is not yet loaded.
 * @param rangePlaybackState Live state from [AudioViewModel.rangePlaybackState].
 * @param onPlay             Called with a valid [RangePlaybackConfig] when Play is tapped.
 * @param onStop             Called when the Stop button is tapped.
 * @param onDismiss          Called when the sheet is dismissed.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioRangeSheet(
    suratNames: Map<Int, String>,
    maxAyatForSurat: (Int) -> Int,
    currentPage: Int,
    pageAyatRange: (Int) -> PageAyatRange?,
    rangePlaybackState: RangePlaybackState,
    onPlay: (RangePlaybackConfig) -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    // ── Pre-fill from current page ────────────────────────────────────────────
    val pageRange   = pageAyatRange(currentPage)
    val defaultFromSurat = pageRange?.fromSurat ?: 1
    val defaultFromAyat  = pageRange?.fromAyat  ?: 1
    val defaultToSurat   = pageRange?.toSurat   ?: defaultFromSurat
    val defaultToAyat    = pageRange?.toAyat    ?: maxAyatForSurat(defaultToSurat).coerceAtLeast(1)

    // ── Local form state ──────────────────────────────────────────────────────
    var fromSurat by rememberSaveable { mutableStateOf(defaultFromSurat) }
    var fromAyat  by rememberSaveable { mutableStateOf(defaultFromAyat) }
    var toSurat   by rememberSaveable { mutableStateOf(defaultToSurat) }
    var toAyat    by rememberSaveable { mutableStateOf(defaultToAyat) }
    var loopCount by rememberSaveable { mutableStateOf(1) }  // Slider: 1-10

    val isSessionActive = rangePlaybackState is RangePlaybackState.Playing

    // Derived validation
    val fromMaxAyat = maxAyatForSurat(fromSurat).coerceAtLeast(1)
    val toMaxAyat   = maxAyatForSurat(toSurat).coerceAtLeast(1)
    val fromAyatClamped = fromAyat.coerceIn(1, fromMaxAyat)
    val toAyatClamped   = toAyat.coerceIn(1, toMaxAyat)

    // Range is valid when "from" position ≤ "to" position in Quran order
    val isRangeValid = fromSurat < toSurat ||
        (fromSurat == toSurat && fromAyatClamped <= toAyatClamped)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState       = sheetState,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // ── Title ─────────────────────────────────────────────────────────
            Text(
                text  = "Play Recitation",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )

            // ── Live status banner ────────────────────────────────────────────
            if (rangePlaybackState is RangePlaybackState.Playing) {
                RangeStatusBanner(
                    state        = rangePlaybackState,
                    suratNames   = suratNames,
                    onStop       = onStop,
                )
                HorizontalDivider()
            }

            if (rangePlaybackState is RangePlaybackState.Error) {
                Text(
                    text  = rangePlaybackState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            // ── From section ──────────────────────────────────────────────────
            Text(
                text  = "From",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(
                modifier            = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SuratDropdown(
                    label        = "Surat",
                    selected     = fromSurat,
                    suratNames   = suratNames,
                    onSelected   = { s ->
                        fromSurat = s
                        fromAyat  = 1
                        // Auto-fix: toSurat must be ≥ fromSurat
                        if (toSurat < s) { toSurat = s; toAyat = maxAyatForSurat(s) }
                    },
                    modifier     = Modifier.weight(1f),
                )
                AyatNumberField(
                    label    = "Ayat",
                    value    = fromAyat,
                    maxAyat  = fromMaxAyat,
                    onChange = { fromAyat = it },
                    modifier = Modifier.width(100.dp),
                )
            }

            // ── To section ────────────────────────────────────────────────────
            Text(
                text  = "To",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SuratDropdown(
                    label      = "Surat",
                    selected   = toSurat,
                    suratNames = suratNames,
                    onSelected = { s ->
                        toSurat = s
                        toAyat  = maxAyatForSurat(s)
                        // Auto-fix: fromSurat must be ≤ toSurat
                        if (fromSurat > s) { fromSurat = s; fromAyat = 1 }
                    },
                    modifier   = Modifier.weight(1f),
                )
                AyatNumberField(
                    label    = "Ayat",
                    value    = toAyat,
                    maxAyat  = toMaxAyat,
                    onChange = { toAyat = it },
                    modifier = Modifier.width(100.dp),
                )
            }

            if (!isRangeValid) {
                Text(
                    text  = "\"From\" must come before or equal \"To\" in the Quran.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            // ── Loop count ────────────────────────────────────────────────────
            Text(
                text  = "Repeat",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            LoopCountSelector(
                selected  = loopCount,
                onSelect  = { loopCount = it },
            )

            HorizontalDivider()

            // ── Action buttons ────────────────────────────────────────────────
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment     = Alignment.CenterVertically,
            ) {
                if (isSessionActive) {
                    OutlinedButton(
                        onClick  = onStop,
                        modifier = Modifier.weight(1f),
                        colors   = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Stop")
                    }
                } else {
                    TextButton(
                        onClick  = onDismiss,
                        modifier = Modifier.weight(1f),
                    ) { Text("Cancel") }
                }

                Button(
                    onClick  = {
                        val config = RangePlaybackConfig(
                            fromSurat  = fromSurat,
                            fromAyat   = fromAyatClamped,
                            toSurat    = toSurat,
                            toAyat     = toAyatClamped,
                            loopCount  = loopCount,
                        )
                        onPlay(config)
                    },
                    enabled  = isRangeValid,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Play")
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}

// ── Live status banner ────────────────────────────────────────────────────────

@Composable
private fun RangeStatusBanner(
    state: RangePlaybackState.Playing,
    suratNames: Map<Int, String>,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val suratName = suratNames[state.currentSurat] ?: "Surat ${state.currentSurat}"
    val loopLabel = "${state.currentLoop} / ${state.config.loopCount}"

    Row(
        modifier              = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment     = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text  = if (state.isDownloading) "Downloading…" else "▶ Playing",
                style = MaterialTheme.typography.labelSmall,
                color = if (state.isDownloading)
                    MaterialTheme.colorScheme.onSurfaceVariant
                else
                    MaterialTheme.colorScheme.primary,
            )
            Text(
                text  = "$suratName  ${state.currentSurat}:${state.currentAyat}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text  = "Loop $loopLabel",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(
            onClick = onStop,
            colors  = ButtonDefaults.outlinedButtonColors(
                contentColor = MaterialTheme.colorScheme.error,
            ),
        ) {
            Icon(Icons.Default.Stop, contentDescription = "Stop")
        }
    }
}

// ── Surat dropdown ────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SuratDropdown(
    label: String,
    selected: Int,
    suratNames: Map<Int, String>,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val displayName = suratNames[selected] ?: "Surat $selected"

    ExposedDropdownMenuBox(
        expanded        = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier        = modifier,
    ) {
        OutlinedTextField(
            value         = "$selected. $displayName",
            onValueChange = {},
            readOnly      = true,
            label         = { Text(label) },
            trailingIcon  = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            colors        = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
            modifier      = Modifier.menuAnchor(androidx.compose.material3.MenuAnchorType.PrimaryNotEditable).fillMaxWidth(),
            singleLine    = true,
        )
        ExposedDropdownMenu(
            expanded        = expanded,
            onDismissRequest = { expanded = false },
        ) {
            for (number in 1..114) {
                val name = suratNames[number] ?: "Surat $number"
                DropdownMenuItem(
                    text     = { Text("$number. $name") },
                    onClick  = { onSelected(number); expanded = false },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

// ── Ayat number field ─────────────────────────────────────────────────────────

@Composable
private fun AyatNumberField(
    label: String,
    value: Int,
    maxAyat: Int,
    onChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value         = value.toString(),
        onValueChange = { text ->
            val n = text.trim().toIntOrNull()
            if (n != null) onChange(n.coerceIn(1, maxAyat.coerceAtLeast(1)))
        },
        label         = { Text(label) },
        singleLine    = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        supportingText = { Text("1–$maxAyat") },
        modifier      = modifier,
    )
}

// ── Loop count selector (slider 1-10) ───────────────────────────────────────

@Composable
private fun LoopCountSelector(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier            = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // ── Display value ─────────────────────────────────────────────────────
        Text(
            text  = "${selected}x",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )

        // ── Slider ────────────────────────────────────────────────────────────
        Slider(
            value         = selected.toFloat(),
            onValueChange = { onSelect(it.toInt()) },
            valueRange    = 1f..10f,
            steps         = 8,  // 1, 2, 3, 4, 5, 6, 7, 8, 9, 10
            modifier      = Modifier.fillMaxWidth(),
        )

        // ── Range labels ──────────────────────────────────────────────────────
        Row(
            modifier            = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text  = "1",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text  = "10",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
