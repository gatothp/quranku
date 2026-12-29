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
import androidx.compose.foundation.text.KeyboardActions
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quranku.app.R
import com.quranku.app.domain.model.AppLanguage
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
    appLanguage: AppLanguage = AppLanguage.SYSTEM_DEFAULT,
    translationLanguage: String,
    darkModeEnabled: Boolean,
    arabicFontSize: Float,
    translationFontSize: Float,
    reciterKey: String = ReciterOption.ALAFASY.urlKey,
    targetPagesPerDay: Int = 10,
    currentDailyProgress: Int = 0,
    currentWeeklyProgress: Int = 0,
    currentMonthlyProgress: Int = 0,
    onAppLanguageChanged: (AppLanguage) -> Unit = {},
    onTranslationLanguageChanged: (String) -> Unit,
    onDarkModeChanged: (Boolean) -> Unit,
    onArabicFontSizeChanged: (Float) -> Unit,
    onTranslationFontSizeChanged: (Float) -> Unit,
    onReciterKeyChanged: (String) -> Unit = {},
    onTargetPagesPerDayChanged: (Int) -> Unit = {},
    onCurrentDailyProgressChanged: (Int) -> Unit = {},
    onWeeklyProgressChanged: (Int) -> Unit = {},
    onMonthlyProgressChanged: (Int) -> Unit = {},
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
    ),
) {
    // Green color that matches Help screen
    val greenColor = if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) {
        androidx.compose.ui.graphics.Color(0xFF1B5E20) // Dark Green for light mode
    } else {
        androidx.compose.ui.graphics.Color(0xFF81C784) // Light Green for dark mode
    }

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
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(bottom = 4.dp),
            )

            // ── App language section ────────────────────────────────────────
            AppLanguageDropdown(
                appLanguage = appLanguage,
                onAppLanguageChanged = onAppLanguageChanged,
                greenColor = greenColor,
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // ── Translation section ───────────────────────────────────────
            Text(
                text = stringResource(R.string.settings_section_translation),
                style = MaterialTheme.typography.titleSmall,
                color = greenColor,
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
                    colors = androidx.compose.material3.RadioButtonDefaults.colors(
                        selectedColor = greenColor,
                        unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
                Text(
                    text = stringResource(R.string.settings_translation_indonesian),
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
                    colors = androidx.compose.material3.RadioButtonDefaults.colors(
                        selectedColor = greenColor,
                        unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
                Text(
                    text = stringResource(R.string.settings_translation_english),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // ── Appearance section ─────────────────────────────────────────
            Text(
                text = stringResource(R.string.settings_section_appearance),
                style = MaterialTheme.typography.titleSmall,
                color = greenColor,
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
                    colors = androidx.compose.material3.CheckboxDefaults.colors(
                        checkedColor = greenColor,
                        uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        checkmarkColor = MaterialTheme.colorScheme.surface,
                    ),
                )
                Text(
                    text = stringResource(R.string.settings_dark_mode),
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // ── Font size section ─────────────────────────────────────────
            Text(
                text = stringResource(R.string.settings_section_font_size),
                style = MaterialTheme.typography.titleSmall,
                color = greenColor,
                modifier = Modifier.padding(bottom = 4.dp, top = 4.dp),
            )

            // Arabic text font size
            FontSizeSlider(
                label = "بِسْمِ ٱللَّهِ",
                value = arabicFontSize,
                onValueChange = onArabicFontSizeChanged,
                isArabic = true,
                greenColor = greenColor,
            )

            // Translation text font size
            FontSizeSlider(
                label = stringResource(R.string.settings_font_preview_translation),
                value = translationFontSize,
                onValueChange = onTranslationFontSizeChanged,
                isArabic = false,
                greenColor = greenColor,
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // ── Audio section ─────────────────────────────────────────
            Text(
                text = stringResource(R.string.settings_section_audio),
                style = MaterialTheme.typography.titleSmall,
                color = greenColor,
                modifier = Modifier.padding(bottom = 4.dp, top = 4.dp),
            )

            ReciterDropdown(
                reciterKey = reciterKey,
                onReciterKeyChanged = onReciterKeyChanged,
                greenColor = greenColor,
            )

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // ── Progres Tilawah section ───────────────────────────────────
            Text(
                text = stringResource(R.string.settings_section_tilawah_progress),
                style = MaterialTheme.typography.titleSmall,
                color = greenColor,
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
                label = { Text(stringResource(R.string.settings_target_pages_per_day)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            )

            // Cross-field values for live validation
            var todayProgressText by rememberSaveable {
                mutableStateOf(currentDailyProgress.toString())
            }
            var weeklyProgressText by rememberSaveable {
                mutableStateOf(currentWeeklyProgress.toString())
            }
            var monthlyProgressText by rememberSaveable {
                mutableStateOf(currentMonthlyProgress.toString())
            }

            // Warn when daily ≤ weekly ≤ monthly is violated, based on what the
            // user has typed — does NOT block saving, just informs.
            val todayVal   = todayProgressText.toIntOrNull()
            val weeklyVal  = weeklyProgressText.toIntOrNull()
            val monthlyVal = monthlyProgressText.toIntOrNull()
            val weeklyBelowDaily   = todayVal  != null && weeklyVal  != null && weeklyVal  < todayVal
            val monthlyBelowWeekly = weeklyVal != null && monthlyVal != null && monthlyVal < weeklyVal

            // Today's progress
            // Callback fires on Done (not on every keystroke) to avoid corrupting
            // weekly/monthly during intermediate keystrokes while typing a value.
            OutlinedTextField(
                value = todayProgressText,
                onValueChange = { todayProgressText = it },
                label = { Text(stringResource(R.string.settings_today_progress)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction    = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = {
                    todayProgressText.toIntOrNull()?.let { n ->
                        if (n >= 0) onCurrentDailyProgressChanged(n)
                    }
                }),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            )

            // Weekly progress
            OutlinedTextField(
                value = weeklyProgressText,
                onValueChange = { weeklyProgressText = it },
                label = { Text(stringResource(R.string.settings_weekly_progress)) },
                isError = weeklyBelowDaily,
                supportingText = if (weeklyBelowDaily && todayVal != null) {
                    { Text(stringResource(R.string.settings_progress_error_min, todayVal)) }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction    = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = {
                    weeklyProgressText.toIntOrNull()?.let { n ->
                        if (n >= 0) onWeeklyProgressChanged(n)
                    }
                }),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
            )

            // Monthly progress
            OutlinedTextField(
                value = monthlyProgressText,
                onValueChange = { monthlyProgressText = it },
                label = { Text(stringResource(R.string.settings_monthly_progress)) },
                isError = monthlyBelowWeekly,
                supportingText = if (monthlyBelowWeekly && weeklyVal != null) {
                    { Text(stringResource(R.string.settings_progress_error_min, weeklyVal)) }
                } else null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction    = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = {
                    monthlyProgressText.toIntOrNull()?.let { n ->
                        if (n >= 0) onMonthlyProgressChanged(n)
                    }
                }),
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
    greenColor: androidx.compose.ui.graphics.Color,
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
        val trackColor   = MaterialTheme.colorScheme.surfaceVariant
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = FONT_SIZE_MIN..FONT_SIZE_MAX,
            steps = 0,
            colors = SliderDefaults.colors(
                thumbColor        = greenColor,
                activeTrackColor  = greenColor,
                inactiveTrackColor = trackColor,
            ),
            thumb = {
                // 20dp circle — noticeably smaller than the default
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .background(color = greenColor, shape = CircleShape)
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
                            .background(color = greenColor, shape = RoundedCornerShape(50))
                    )
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * An [ExposedDropdownMenuBox] letting the user choose the app's display language.
 *
 * This controls UI chrome language (buttons, labels, toasts) via
 * [com.quranku.app.util.LocaleManager] / [AppCompatDelegate.setApplicationLocales] — it
 * is independent from the Quran translation edition chosen in the Translation section
 * above.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppLanguageDropdown(
    appLanguage: AppLanguage,
    onAppLanguageChanged: (AppLanguage) -> Unit,
    greenColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }

    @Composable
    fun displayNameFor(language: AppLanguage): String = when (language) {
        AppLanguage.SYSTEM_DEFAULT -> stringResource(R.string.app_language_system_default)
        AppLanguage.ENGLISH -> stringResource(R.string.app_language_english)
        AppLanguage.INDONESIAN -> stringResource(R.string.app_language_indonesian)
    }
    
    // Only show English and Indonesian options (exclude System Default)
    val availableLanguages = listOf(AppLanguage.ENGLISH, AppLanguage.INDONESIAN)

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = modifier.fillMaxWidth(),
    ) {
        OutlinedTextField(
            value = displayNameFor(appLanguage),
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.settings_language_label)) },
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
            availableLanguages.forEach { option ->
                DropdownMenuItem(
                    text = { Text(displayNameFor(option)) },
                    onClick = {
                        onAppLanguageChanged(option)
                        expanded = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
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
    greenColor: androidx.compose.ui.graphics.Color,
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
            label = { Text(stringResource(R.string.settings_reciter_label)) },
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
