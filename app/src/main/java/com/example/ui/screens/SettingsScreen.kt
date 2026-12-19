package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.ai.ApiTestState
import com.example.data.model.AiProviderType
import com.example.data.model.EgyptianFoodCatalog
import com.example.data.model.UserSettings
import com.example.ui.SettingsDraft
import com.example.ui.components.AklatyCard
import com.example.ui.components.AklatyConfirmDialog
import com.example.ui.theme.LocalAklatyColors

@Composable
fun SettingsScreen(
    settings: UserSettings,
    draft: SettingsDraft,
    apiTestState: ApiTestState,
    onUpdateDraft: ((SettingsDraft) -> SettingsDraft) -> Unit,
    onSaveGoals: (kcal: Int, protein: Int) -> Unit,
    onApplyCalculator: (
        gender: String,
        age: Int,
        weightKg: Float,
        heightCm: Float,
        activity: String,
        goal: String,
        weeklyRateKg: Float,
        targetKcal: Int,
        targetProtein: Int
    ) -> Unit,
    onSelectAiProvider: (AiProviderType) -> Unit,
    onSaveGeminiConfig: (apiKey: String, model: String) -> Unit,
    onTestGeminiKey: (apiKey: String, model: String) -> Unit,
    onSaveCustomAiConfig: (baseUrl: String, apiKey: String, model: String) -> Unit,
    onTestCustomAiConfig: (baseUrl: String, apiKey: String, model: String) -> Unit,
    onSetBigVisualMode: (Boolean) -> Unit,
    onSetShowProtein: (Boolean) -> Unit,
    onSetShowWater: (Boolean) -> Unit,
    onExportJsonClick: () -> Unit,
    onImportJsonClick: () -> Unit,
    onClearTodayLog: () -> Unit,
    selectedDateLabel: String,
    onResetDefaultFoods: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalAklatyColors.current

    var showClearTodayConfirm by remember { mutableStateOf(false) }
    var showResetFoodsConfirm by remember { mutableStateOf(false) }
    var showImportConfirm by remember { mutableStateOf(false) }

    // BUG-02: restoring a backup replaces all current foods & logs, so confirm first.
    if (showImportConfirm) {
        AklatyConfirmDialog(
            title = "استعادة نسخة احتياطية؟",
            // DATA-03: list everything a restore replaces (see AklatyRepository.importBackupJson).
            message = "الاستعادة هتستبدل بيانات الملف مكان: أكلاتك، وسجل وجباتك، وأكواب المية، والوجبات الجاهزة، وأهدافك وإعدادات العرض. مفاتيح الذكاء الاصطناعي مش هتتأثر.\n\nالأحسن تعمل «تصدير JSON» الأول عشان تحتفظ بنسخة من بياناتك الحالية.",
            confirmLabel = "اختار الملف",
            onConfirm = onImportJsonClick,
            onDismiss = { showImportConfirm = false }
        )
    }

    if (showClearTodayConfirm) {
        AklatyConfirmDialog(
            // UX-01: name the exact day being cleared (it is the day selected on the Today tab).
            title = "مسح سجل $selectedDateLabel؟",
            message = "هيتحذف كل الوجبات وأكواب المياه المسجلة ليوم «$selectedDateLabel». الأيام التانية مش هتتأثر.",
            confirmLabel = "مسح السجل",
            onConfirm = onClearTodayLog,
            onDismiss = { showClearTodayConfirm = false }
        )
    }

    if (showResetFoodsConfirm) {
        val catalogCount = remember { EgyptianFoodCatalog.allFoods().size }
        AklatyConfirmDialog(
            title = "استعادة الأكلات الافتراضية؟",
            // DATA-02: custom foods are deleted, and ready-made meals lose them.
            message = "قائمة أكلاتك هتتستبدل بكتالوج الأكلات المصرية الافتراضية ($catalogCount أكلة ومشروب)، وأي أكلة ضفتها بنفسك هتتمسح.\n\nسجل وجباتك اليومي مش هيتمسح. الوجبات الجاهزة هتفضل، بس أي أكلة ضفتها بنفسك جواها هتتشال منها.",
            confirmLabel = "استعادة",
            onConfirm = onResetDefaultFoods,
            onDismiss = { showResetFoodsConfirm = false }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "daily_targets") {
            DailyTargetsCard(
                settings = settings,
                draft = draft,
                onUpdateDraft = onUpdateDraft,
                onSaveGoals = onSaveGoals
            )
        }

        item(key = "calorie_calculator") {
            SettingsCalorieCalculatorCard(
                settings = settings,
                draft = draft,
                onUpdateDraft = onUpdateDraft,
                onApplyCalculator = onApplyCalculator
            )
        }

        item(key = "gemini_byok") {
            SettingsGeminiConfigCard(
                settings = settings,
                draft = draft,
                apiTestState = apiTestState,
                onUpdateDraft = onUpdateDraft,
                onSelectAiProvider = onSelectAiProvider,
                onSaveGeminiConfig = onSaveGeminiConfig,
                onTestGeminiKey = onTestGeminiKey,
                onSaveCustomAiConfig = onSaveCustomAiConfig,
                onTestCustomAiConfig = onTestCustomAiConfig
            )
        }

        item(key = "accessibility_toggles") {
            AklatyCard {
                Text(
                    text = stringResource(R.string.settings_accessibility_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(10.dp))

                SettingSwitchRow(
                    title = stringResource(R.string.settings_big_mode_title),
                    subtitle = stringResource(R.string.settings_big_mode_subtitle),
                    checked = settings.bigVisualMode,
                    onCheckedChange = onSetBigVisualMode,
                    testTag = "toggle_big_visual_mode"
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = semantic.cardBorder)
                SettingSwitchRow(
                    title = stringResource(R.string.settings_show_protein_title),
                    subtitle = stringResource(R.string.settings_show_protein_subtitle),
                    checked = settings.showProtein,
                    onCheckedChange = onSetShowProtein,
                    testTag = "toggle_show_protein"
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp), color = semantic.cardBorder)
                SettingSwitchRow(
                    title = stringResource(R.string.settings_show_water_title),
                    subtitle = stringResource(R.string.settings_show_water_subtitle),
                    checked = settings.showWater,
                    onCheckedChange = onSetShowWater,
                    testTag = "toggle_show_water"
                )
            }
        }

        item(key = "backup_restore") {
            SettingsBackupCard(
                onExportJsonClick = onExportJsonClick,
                onImportJsonClick = { showImportConfirm = true },
                onRequestClearToday = { showClearTodayConfirm = true },
                clearDayLabel = selectedDateLabel,
                onRequestResetFoods = { showResetFoodsConfirm = true }
            )
        }

        item(key = "developer_credit") {
            Text(
                text = stringResource(R.string.app_developer_credit),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 20.dp)
                    .testTag("developer_credit")
            )
        }
    }
}

@Composable
private fun DailyTargetsCard(
    settings: UserSettings,
    draft: SettingsDraft,
    onUpdateDraft: ((SettingsDraft) -> SettingsDraft) -> Unit,
    onSaveGoals: (kcal: Int, protein: Int) -> Unit
) {
    val semantic = LocalAklatyColors.current
    val kcalRangeError = stringResource(R.string.settings_error_kcal_range)
    val proteinRangeError = stringResource(R.string.settings_error_protein_range)

    val kcalGoalText = draft.kcalGoalText ?: settings.dailyCalorieGoal.toString()
    val proteinGoalText = draft.proteinGoalText ?: settings.dailyProteinGoal.toString()
    val hasUnsaved = kcalGoalText != settings.dailyCalorieGoal.toString() ||
        proteinGoalText != settings.dailyProteinGoal.toString()
    var goalsError by remember { mutableStateOf<String?>(null) }

    AklatyCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.settings_daily_targets_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (hasUnsaved) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = semantic.amberBg,
                    modifier = Modifier.testTag("settings_goals_unsaved_badge")
                ) {
                    Text(
                        text = stringResource(R.string.settings_unsaved_changes),
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.amber,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = kcalGoalText,
                onValueChange = { raw ->
                    val filtered = raw.filter { c -> c.isDigit() }.take(4)
                    onUpdateDraft { it.copy(kcalGoalText = filtered) }
                    goalsError = null
                },
                label = { Text(stringResource(R.string.settings_kcal_label)) },
                suffix = { Text(stringResource(R.string.today_kcal_unit)) },
                isError = goalsError != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("settings_kcal_input")
            )
            OutlinedTextField(
                value = proteinGoalText,
                onValueChange = { raw ->
                    val filtered = raw.filter { c -> c.isDigit() }.take(3)
                    onUpdateDraft { it.copy(proteinGoalText = filtered) }
                    goalsError = null
                },
                label = { Text(stringResource(R.string.settings_protein_label)) },
                suffix = { Text(stringResource(R.string.settings_gram_unit)) },
                isError = goalsError != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("settings_protein_input")
            )
        }
        goalsError?.let { err ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = err,
                style = MaterialTheme.typography.bodySmall,
                color = semantic.rose,
                modifier = Modifier.testTag("settings_goals_error")
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Button(
            onClick = {
                val k = kcalGoalText.toIntOrNull()
                val p = proteinGoalText.toIntOrNull()
                when {
                    k == null || k !in 800..6000 -> goalsError = kcalRangeError
                    p == null || p !in 20..400 -> goalsError = proteinRangeError
                    else -> {
                        goalsError = null
                        onSaveGoals(k, p)
                    }
                }
            },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("save_goals_button")
        ) {
            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(stringResource(R.string.settings_save_goals))
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}
