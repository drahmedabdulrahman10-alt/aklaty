package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.AklatyUiState
import com.example.ui.components.AklatyCard
import com.example.ui.components.CalorieProgressRing
import com.example.ui.theme.LocalAklatyColors
import com.example.util.DateUtils
import kotlin.math.roundToInt

@Composable
internal fun DateSwitcherCard(
    selectedDate: String,
    loggedDates: List<String>,
    showHistory: Boolean,
    onToggleHistory: () -> Unit,
    onSelectDate: (String) -> Unit,
    onShiftDate: (Int) -> Unit
) {
    val isToday = DateUtils.isToday(selectedDate)
    val yesterday = DateUtils.yesterdayKey()

    AklatyCard(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = { onShiftDate(-1) },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("prev_day_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = stringResource(R.string.cd_previous_day),
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onToggleHistory)
                    .padding(vertical = 4.dp)
            ) {
                Text(
                    text = DateUtils.formatFriendlyArabicDate(selectedDate),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = DateUtils.formatFullSubtitleDate(selectedDate),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            IconButton(
                onClick = { onShiftDate(1) },
                enabled = !isToday,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("next_day_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.ChevronLeft,
                    contentDescription = stringResource(R.string.cd_next_day),
                    tint = if (isToday) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.primary
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DateQuickChip(
                label = stringResource(R.string.today_label_today),
                selected = isToday,
                onClick = { onSelectDate(DateUtils.todayKey()) }
            )
            DateQuickChip(
                label = stringResource(R.string.today_label_yesterday),
                selected = selectedDate == yesterday,
                onClick = { onSelectDate(yesterday) }
            )
            DateQuickChip(
                label = stringResource(
                    if (showHistory) R.string.today_label_hide_history else R.string.today_label_history
                ),
                selected = showHistory,
                showIcon = true,
                onClick = onToggleHistory
            )
        }

        if (showHistory) {
            val allDates = (listOf(DateUtils.todayKey(), yesterday) + loggedDates)
                .distinct()
                .sortedDescending()
                .take(14)

            Spacer(modifier = Modifier.height(10.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(allDates) { dateKey ->
                    DateQuickChip(
                        label = DateUtils.formatFriendlyArabicDate(dateKey),
                        selected = dateKey == selectedDate,
                        onClick = { onSelectDate(dateKey) }
                    )
                }
            }
        }
    }
}

@Composable
private fun DateQuickChip(
    label: String,
    selected: Boolean,
    showIcon: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(horizontal = 12.dp)
        ) {
            if (showIcon) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(15.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun CalorieHeroCard(
    state: AklatyUiState,
    bigVisualMode: Boolean,
    onSpeakRemaining: () -> Unit
) {
    val semantic = LocalAklatyColors.current
    val kcalUnit = stringResource(R.string.today_kcal_unit)

    AklatyCard(
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 20.dp)
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            CalorieProgressRing(
                consumedKcal = state.consumedKcal,
                dailyGoal = state.settings.dailyCalorieGoal,
                percent = state.caloriePercent,
                bigVisualMode = bigVisualMode,
                onSpeakClick = onSpeakRemaining
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CalorieStatPill(
                label = stringResource(R.string.today_goal),
                value = "${state.settings.dailyCalorieGoal}",
                unit = kcalUnit,
                bgColor = MaterialTheme.colorScheme.surfaceVariant,
                valueColor = MaterialTheme.colorScheme.onSurface,
                bigVisualMode = bigVisualMode,
                modifier = Modifier.weight(1f)
            )
            CalorieStatPill(
                label = stringResource(R.string.today_consumed),
                value = "${state.consumedKcal}",
                unit = kcalUnit,
                bgColor = semantic.tealSoftTint,
                valueColor = MaterialTheme.colorScheme.primary,
                bigVisualMode = bigVisualMode,
                modifier = Modifier.weight(1f)
            )
            val pctColor = when {
                state.caloriePercent > 100 -> semantic.rose
                state.caloriePercent >= 86 -> semantic.amber
                else -> semantic.emerald
            }
            val pctBg = when {
                state.caloriePercent > 100 -> semantic.roseBg
                state.caloriePercent >= 86 -> semantic.amberBg
                else -> semantic.emeraldBg
            }
            CalorieStatPill(
                label = stringResource(R.string.today_percent),
                value = "${state.caloriePercent}%",
                unit = stringResource(
                    if (state.remainingKcal >= 0) R.string.today_status_great else R.string.today_status_over
                ),
                bgColor = pctBg,
                valueColor = pctColor,
                bigVisualMode = bigVisualMode,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun CalorieStatPill(
    label: String,
    value: String,
    unit: String,
    bgColor: Color,
    valueColor: Color,
    bigVisualMode: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = bgColor
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                fontSize = if (bigVisualMode) 22.sp else 18.sp,
                fontWeight = FontWeight.Bold,
                color = valueColor
            )
            Text(
                text = unit,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun ProteinProgressCard(
    consumedProtein: Float,
    goalProtein: Int,
    bigVisualMode: Boolean
) {
    val semantic = LocalAklatyColors.current
    val ratio = if (goalProtein <= 0) 0f else (consumedProtein / goalProtein.toFloat()).coerceIn(0f, 1f)
    val pct = if (goalProtein <= 0) 0 else ((consumedProtein / goalProtein.toFloat()) * 100f).roundToInt()

    AklatyCard(contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "💪", fontSize = if (bigVisualMode) 24.sp else 20.sp)
                Column {
                    Text(
                        text = stringResource(R.string.today_protein_title),
                        style = if (bigVisualMode) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${consumedProtein.roundToInt()} جم من $goalProtein جم ($pct%)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = semantic.proteinBg
            ) {
                Text(
                    text = "باقي ${(goalProtein - consumedProtein.roundToInt()).coerceAtLeast(0)} جم",
                    style = MaterialTheme.typography.labelMedium,
                    color = semantic.protein,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { ratio },
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(50)),
            color = semantic.protein,
            trackColor = semantic.proteinBg
        )
    }
}

@Composable
internal fun WaterTrackerCard(
    cups: Int,
    bigVisualMode: Boolean,
    onAdjust: (Int) -> Unit,
    onSet: (Int) -> Unit
) {
    val semantic = LocalAklatyColors.current

    AklatyCard(contentPadding = PaddingValues(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(semantic.waterBg),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WaterDrop,
                        contentDescription = null,
                        tint = semantic.water,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column {
                    Text(
                        text = stringResource(R.string.today_water_title),
                        style = if (bigVisualMode) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "$cups / 8 أكواب",
                        style = if (bigVisualMode) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodySmall,
                        color = semantic.water,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("water_minus_button")
                        .clip(CircleShape)
                        .clickable(enabled = cups > 0) { onAdjust(-1) }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = stringResource(R.string.cd_water_minus),
                            tint = if (cups > 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outline
                        )
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = semantic.water,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("water_plus_button")
                        .clip(CircleShape)
                        .clickable { onAdjust(1) }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = stringResource(R.string.cd_water_plus),
                            tint = Color.White
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            for (i in 1..8) {
                val filled = i <= cups
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (filled) semantic.water else semantic.waterBg.copy(alpha = 0.65f),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 2.dp)
                        .height(if (bigVisualMode) 36.dp else 30.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable {
                            onSet(if (filled && cups == i) i - 1 else i)
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "💧",
                            fontSize = if (bigVisualMode) 16.sp else 13.sp,
                            color = if (filled) Color.White else semantic.water.copy(alpha = 0.35f)
                        )
                    }
                }
            }
        }
    }
}
