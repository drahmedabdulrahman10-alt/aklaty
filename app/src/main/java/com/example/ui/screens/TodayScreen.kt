package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.model.DailyLogEntry
import com.example.data.model.FoodItem
import com.example.data.model.SavedMealUi
import com.example.ui.AklatyUiState
import com.example.util.DateUtils

@Composable
fun TodayScreen(
    state: AklatyUiState,
    onSelectDate: (String) -> Unit,
    onShiftDate: (Int) -> Unit,
    onSpeakRemaining: () -> Unit,
    onAdjustWater: (Int) -> Unit,
    onSetWater: (Int) -> Unit,
    onQuickFoodClick: (FoodItem) -> Unit,
    savedMeals: List<SavedMealUi>,
    onSavedMealClick: (SavedMealUi) -> Unit,
    onManageSavedMeals: () -> Unit,
    onOpenVoiceLog: () -> Unit,
    onOpenSnapLog: () -> Unit,
    onOpenSettingsForAi: () -> Unit,
    onOpenMyFoods: () -> Unit,
    onDeleteLogEntry: (DailyLogEntry) -> Unit,
    modifier: Modifier = Modifier
) {
    val big = state.settings.bigVisualMode
    var showDateHistory by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "date_switcher") {
            DateSwitcherCard(
                selectedDate = state.selectedDate,
                loggedDates = state.loggedDates,
                showHistory = showDateHistory,
                onToggleHistory = { showDateHistory = !showDateHistory },
                onSelectDate = onSelectDate,
                onShiftDate = onShiftDate
            )
        }

        item(key = "calorie_hero") {
            CalorieHeroCard(
                state = state,
                bigVisualMode = big,
                onSpeakRemaining = onSpeakRemaining
            )
        }

        if (state.settings.showProtein) {
            item(key = "protein_bar") {
                ProteinProgressCard(
                    consumedProtein = state.consumedProtein,
                    goalProtein = state.settings.dailyProteinGoal,
                    bigVisualMode = big
                )
            }
        }

        if (state.settings.showWater) {
            item(key = "water_tracker") {
                WaterTrackerCard(
                    cups = state.waterCups,
                    bigVisualMode = big,
                    onAdjust = onAdjustWater,
                    onSet = onSetWater
                )
            }
        }

        if (state.quickLogFoods.isNotEmpty()) {
            item(key = "quick_log_strip") {
                QuickLogStripSection(
                    quickLogFoods = state.quickLogFoods,
                    bigVisualMode = big,
                    onQuickFoodClick = onQuickFoodClick,
                    onOpenMyFoods = onOpenMyFoods
                )
            }
        }

        // Ready-made meals: one tap logs the whole meal (amounts editable before logging).
        if (savedMeals.isNotEmpty()) {
            item(key = "saved_meals_strip") {
                SavedMealsStripSection(
                    meals = savedMeals,
                    bigVisualMode = big,
                    onMealClick = onSavedMealClick,
                    onManageMeals = onManageSavedMeals
                )
            }
        } else if (state.foods.isNotEmpty()) {
            item(key = "saved_meals_prompt") {
                SavedMealsPromptCard(onCreateMeal = onManageSavedMeals)
            }
        }

        item(key = "ai_quick_bar") {
            AiQuickBarSection(
                hasGeminiKey = state.settings.hasActiveAiConfig,
                bigVisualMode = big,
                onOpenVoiceLog = onOpenVoiceLog,
                onOpenSnapLog = onOpenSnapLog,
                onOpenSettingsForAi = onOpenSettingsForAi
            )
        }

        item(key = "meals_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val dateLabel = DateUtils.formatFriendlyArabicDate(state.selectedDate)
                Text(
                    text = "وجبات $dateLabel (${state.dayLogs.size})",
                    style = if (big) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                if (state.dayLogs.isNotEmpty()) {
                    Text(
                        text = "${state.consumedKcal} ${stringResource(R.string.today_kcal_unit)}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        if (state.dayLogs.isEmpty()) {
            item(key = "empty_meals") {
                EmptyMealsCard(onOpenMyFoods = onOpenMyFoods)
            }
        } else {
            items(state.dayLogs, key = { it.id }) { entry ->
                LoggedMealRowCard(
                    entry = entry,
                    bigVisualMode = big,
                    onDelete = { onDeleteLogEntry(entry) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
