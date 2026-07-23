package com.quranku.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quranku.app.domain.model.ReciterOption
import kotlin.math.roundToInt

/** Range and step for font size sliders. */
private const val FONT_SIZE_MIN = 10f
private const val FONT_SIZE_MAX = 36f
private const val FONT_SIZE_STEPS = 25   // (36-10)/1 - 1 = 25 steps → 1sp increments

/**
 * A [ModalBottomSheet] displaying app settings.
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
    onTranslationLanguageChanged: (String) -> Unit,
    onDarkModeChanged: (Boolean) -> Unit,
    onArabicFontSizeChanged: (Float) -> Unit,
    onTranslationFontSizeChanged: (Float) -> Unit,
    onReciterKeyChanged: (String) -> Unit = {},
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState       = sheetState,
        modifier         = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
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
                value = arabicFontSize,
                onValueChange = onArabicFontSizeChanged,
                preview = {
                    Text(
                        text = "بِسْمِ ٱللَّهِ",
                        fontSize = arabicFontSize.sp,
                    )
                }
            )

            // Translation text font size
            FontSizeSlider(
                value = translationFontSize,
                onValueChange = onTranslationFontSizeChanged,
                preview = {
                    Text(
                        text = "Terjemahan",
                        fontSize = translationFontSize.sp,
                    )
                }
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
        }
    }
}

/**
 * A font-size slider row.
 *
 * Shows:
 * - A single row: live preview text (grows) + current size in sp (trailing)
 * - A [Slider] below, spanning [FONT_SIZE_MIN]..[FONT_SIZE_MAX] in 1sp steps
 */
@Composable
private fun FontSizeSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    preview: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Live preview text — aligned to the left, grows to fill remaining space
            androidx.compose.foundation.layout.Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                preview()
            }
            // sp value on the right, vertically centered with the preview
            Text(
                text = "${value.roundToInt()} sp",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = value,
            onValueChange = { onValueChange(it) },
            valueRange = FONT_SIZE_MIN..FONT_SIZE_MAX,
            steps = FONT_SIZE_STEPS,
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
                .menuAnchor()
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
