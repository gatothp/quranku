package com.quranku.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.quranku.app.R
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
    var showSuratWarning by rememberSaveable { mutableStateOf(false) }  // Warning flag

    val isSessionActive = rangePlaybackState is RangePlaybackState.Playing

    // Derived validation
    val fromMaxAyat = maxAyatForSurat(fromSurat).coerceAtLeast(1)
    val toMaxAyat   = maxAyatForSurat(toSurat).coerceAtLeast(1)
    val fromAyatClamped = fromAyat.coerceIn(1, fromMaxAyat)
    val toAyatClamped   = toAyat.coerceIn(1, toMaxAyat)

    // Check if ayat values are within valid bounds
    val isFromAyatValid = fromAyat in 1..fromMaxAyat
    val isToAyatValid = toAyat in 1..toMaxAyat

    // Check if surat ordering is valid: toSurat must be >= fromSurat
    val isSuratOrderValid = toSurat >= fromSurat

    // Range is valid when all conditions are met
    val isRangeValid = isSuratOrderValid &&
        (fromSurat < toSurat ||
            (fromSurat == toSurat && fromAyatClamped <= toAyatClamped)) &&
        isFromAyatValid && isToAyatValid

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
                text  = stringResource(R.string.audio_range_title),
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
                text  = stringResource(R.string.audio_range_from),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(
                modifier            = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SuratDropdown(
                    label        = stringResource(R.string.goto_surat_label),
                    selected     = fromSurat,
                    suratNames   = suratNames,
                    onSelected   = { s ->
                        fromSurat = s
                        fromAyat  = maxAyatForSurat(s)
                        // Auto-fix: toSurat must be ≥ fromSurat
                        if (toSurat < s) { toSurat = s; toAyat = maxAyatForSurat(s) }
                        // Clear warning if the order is now valid
                        showSuratWarning = false
                    },
                    modifier     = Modifier.weight(1f),
                )
                AyatNumberField(
                    label    = stringResource(R.string.goto_ayat_label),
                    value    = fromAyat,
                    maxAyat  = fromMaxAyat,
                    onChange = { fromAyat = it },
                    modifier = Modifier.width(100.dp),
                )
            }

            // ── To section ────────────────────────────────────────────────────
            Text(
                text  = stringResource(R.string.audio_range_to),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
            )
            Row(
                modifier              = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SuratDropdown(
                    label      = stringResource(R.string.goto_surat_label),
                    selected   = toSurat,
                    suratNames = suratNames,
                    onSelected = { s ->
                        toSurat = s
                        toAyat  = maxAyatForSurat(s)
                        // Show warning if toSurat < fromSurat (don't auto-fix)
                        showSuratWarning = s < fromSurat
                    },
                    modifier   = Modifier.weight(1f),
                )
                AyatNumberField(
                    label    = stringResource(R.string.goto_ayat_label),
                    value    = toAyat,
                    maxAyat  = toMaxAyat,
                    onChange = { toAyat = it },
                    modifier = Modifier.width(100.dp),
                )
            }

            // ── Warning if toSurat < fromSurat ────────────────────────────────
            if (showSuratWarning) {
                Text(
                    text  = stringResource(R.string.audio_range_surat_order_warning),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            // ── Loop count ────────────────────────────────────────────────────
            Text(
                text  = stringResource(R.string.audio_range_repeat),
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
                        Text(stringResource(R.string.audio_action_stop))
                    }
                } else {
                    TextButton(
                        onClick  = onDismiss,
                        modifier = Modifier.weight(1f),
                    ) { Text(stringResource(R.string.bookmark_action_cancel)) }
                }

                Button(
                    onClick  = {
                        val config = RangePlaybackConfig(
                            fromSurat  = fromSurat,
                            fromAyat   = fromAyat,
                            toSurat    = toSurat,
                            toAyat     = toAyat,
                            loopCount  = loopCount,
                        )
                        onPlay(config)
                    },
                    enabled  = isRangeValid,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.audio_action_play))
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
    val suratName = suratNames[state.currentSurat]
        ?: stringResource(R.string.audio_surat_number_fallback, state.currentSurat)
    val loopLabel = "${state.currentLoop} / ${state.config.loopCount}"

    Row(
        modifier              = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment     = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text  = if (state.isDownloading)
                    stringResource(R.string.audio_range_downloading)
                else
                    stringResource(R.string.audio_range_playing),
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
                text  = stringResource(R.string.audio_range_loop_label, loopLabel),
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
            Icon(Icons.Default.Stop, contentDescription = stringResource(R.string.audio_action_stop))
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
    val displayName = suratNames[selected] ?: stringResource(R.string.audio_surat_number_fallback, selected)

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
                val name = suratNames[number] ?: stringResource(R.string.audio_surat_number_fallback, number)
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
    var textValue by rememberSaveable { mutableStateOf(value.toString()) }
    
    // Sync textValue with parent value when it changes (e.g., when surat changes)
    LaunchedEffect(value) {
        textValue = value.toString()
    }
    
    OutlinedTextField(
        value         = textValue,
        onValueChange = { text ->
            // Allow user to clear the field or type any number
            textValue = text
            
            // Call onChange with the actual entered value (no clamping)
            // Validation will occur in the parent component
            val n = text.trim().toIntOrNull()
            if (n != null && n > 0) {
                onChange(n)  // ← Pass raw value, don't clamp here
            }
        },
        label         = { Text(label) },
        singleLine    = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        supportingText = { Text(stringResource(R.string.audio_range_ayat_bounds, maxAyat)) },
        modifier      = modifier,
    )
}

// ── Loop count selector (bullet slider 1-10) ─────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LoopCountSelector(
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        // ── Display value ─────────────────────────────────────────────────────
        Text(
            text  = "${selected}x",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )

        // Bullet slider — steps 1-10, slim track + small circle thumb
        val primaryColor = MaterialTheme.colorScheme.primary
        val trackColor   = MaterialTheme.colorScheme.surfaceVariant
        Slider(
            value = selected.toFloat(),
            onValueChange = { onSelect(it.toInt()) },
            valueRange = 1f..10f,
            steps = 8,  // 1, 2, 3, 4, 5, 6, 7, 8, 9, 10
            colors = SliderDefaults.colors(
                thumbColor        = primaryColor,
                activeTrackColor  = primaryColor,
                inactiveTrackColor = trackColor,
            ),
            thumb = {
                // 20dp circle — noticeably smaller than the default
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .background(color = primaryColor, shape = CircleShape)
                )
            },
            track = { sliderState ->
                // 3dp tall pill track — much slimmer than M3 default
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .size(height = 3.dp, width = 0.dp),  // height drives thickness
                ) {
                    // inactive (full width background)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .size(height = 3.dp, width = 0.dp)
                            .background(color = trackColor, shape = RoundedCornerShape(50))
                    )
                    // active (fraction of width)
                    val fraction = (selected.toFloat() - 1f) / (10f - 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(color = primaryColor, shape = RoundedCornerShape(50))
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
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
