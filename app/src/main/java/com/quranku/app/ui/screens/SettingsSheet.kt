package com.quranku.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SheetState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quranku.app.domain.model.ReciterOption

/** Range for font size sliders — continuous, no steps. */
private const val FONT_SIZE_MIN = 10f
private const val FONT_SIZE_MAX = 36f

/**
 * A full-screen [ModalBottomSheet] displaying app settings.
 *
 * Settings:
 * - Translation: choose between Indonesian (Kemenag) and English (Yusuf Ali)
 * - Dark mode: enable/disable dark reading mode
 * - Font size: independent sliders for Arabic text and translation text
 * - Audio: dropdown to choose the active reciter
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    translationLanguage: String,
    darkModeEnabled: Boolean,
    arabicFontSize: Float,
    translationFontSize: Float,
    reciterKey: String = ReciterOption.ALAFASY.urlKey,
    targetPagesPerDay: Int = 10,
    onTranslationLanguageChanged: (String) -> Unit,
    onDarkModeChanged: (Boolean) -> Unit,
    onArabicFontSizeChanged: (Float) -> Unit,
    onTranslationFontSizeChanged: (Float) -> Unit,
    onReciterKeyChanged: (String) -> Unit = {},
    onTargetPagesPerDayChanged: (Int) -> Unit = {},
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
    ),
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState       = sheetState,
        modifier         = modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(top = 8.dp, bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            // Title
            Text(
                text = "Settings",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = 4.dp),
            )

            // ── Translation section ───────────────────────────────────────
            Text(
                text = "Translation",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 0.dp, top = 4.dp),
            )

            // Indonesian (Kemenag)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onTranslationLanguageChanged("id") }
                    .padding(vertical = 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = translationLanguage == "id",
                    onClick = { onTranslationLanguageChanged("id") },
                )
                Text(
                    text = "Indonesian (Kemenag)",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }

            // English (Yusuf Ali)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onTranslationLanguageChanged("en") }
                    .padding(vertical = 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(
                    selected = translationLanguage == "en",
                    onClick = { onTranslationLanguageChanged("en") },
                )
                Text(
                    text = "English (Yusuf Ali)",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // ── Appearance section ─────────────────────────────────────────
            Text(
                text = "Appearance",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 0.dp, top = 4.dp),
            )

            // Dark Mode checkbox
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onDarkModeChanged(!darkModeEnabled) }
                    .padding(vertical = 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = darkModeEnabled,
                    onCheckedChange = onDarkModeChanged,
                )
                Text(
                    text = "Dark Mode",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // ── Font size section ─────────────────────────────────────────
            Text(
                text = "Font size",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 4.dp, top = 4.dp),
            )

            // Arabic text font size
            FontSizeSlider(
                label = "بِسْمِ ٱللَّهِ",
                value = arabicFontSize,
                onValueChange = onArabicFontSizeChanged,
                isArabic = true,
            )

            // Translation text font size
            FontSizeSlider(
                label = "Terjemahan",
                value = translationFontSize,
                onValueChange = onTranslationFontSizeChanged,
                isArabic = false,
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // ── Audio section ─────────────────────────────────────────
            Text(
                text = "Audio",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 4.dp, top = 4.dp),
            )

            ReciterDropdown(
                reciterKey = reciterKey,
                onReciterKeyChanged = onReciterKeyChanged,
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // ── Progres Tilawah section ───────────────────────────────────
            Text(
                text = "Progres Tilawah",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(bottom = 8.dp, top = 4.dp),
            )

            // Target halaman per hari
            var targetText by remember(targetPagesPerDay) {
                mutableStateOf(targetPagesPerDay.toString())
            }
            OutlinedTextField(
                value = targetText,
                onValueChange = { v ->
                    targetText = v
                    v.toIntOrNull()?.let { n ->
                        if (n > 0) onTargetPagesPerDayChanged(n)
                    }
                },
                label = { Text("Target halaman per hari") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
            )
        }
    }
}

/**
 * A simple font-size slider row.
 *
 * Shows a preview label at its live font size on the left, the sp value on the
 * right, and below them a continuous [Slider] with no step indicators — matching
 * the clean large-thumb style.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FontSizeSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    isArabic: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
    ) {
        // Preview row: live sample text (left) + sp readout (right)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                fontSize = value.sp,
                style = if (isArabic)
                    MaterialTheme.typography.bodyLarge
                else
                    MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${value.toInt()} sp",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // Continuous slider — no steps, slim track + small circle thumb
        val primaryColor = MaterialTheme.colorScheme.primary
        val trackColor   = MaterialTheme.colorScheme.surfaceVariant
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = FONT_SIZE_MIN..FONT_SIZE_MAX,
            steps = 0,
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
                    val fraction = (value - FONT_SIZE_MIN) / (FONT_SIZE_MAX - FONT_SIZE_MIN)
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
    }
}

/**
 * An [ExposedDropdownMenuBox] letting the user choose a Quran reciter.
 *
 * Shows [ReciterOption.displayName] for each entry; calls [onReciterKeyChanged] with
 * the selected entry's [ReciterOption.urlKey].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReciterDropdown(
    reciterKey: String,
    onReciterKeyChanged: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedReciter = ReciterOption.entries.firstOrNull { it.urlKey == reciterKey }
        ?: ReciterOption.ALAFASY

    var expanded by remember { mutableStateOf(false) }

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = selectedReciter.displayName,
            onValueChange = {},
            readOnly = true,
            label = { Text("Reciter") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            colors = ExposedDropdownMenuDefaults.outlinedTextFieldColors(),
            modifier = Modifier
                .menuAnchor(androidx.compose.material3.MenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
        )

        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            ReciterOption.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.displayName) },
                    onClick = {
                        onReciterKeyChanged(option.urlKey)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}
