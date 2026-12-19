package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.engine.CalorieCalculator
import com.example.data.model.UserSettings
import com.example.ui.SettingsDraft
import com.example.ui.components.AklatyCard
import com.example.ui.components.MealFilterPill
import com.example.ui.theme.LocalAklatyColors
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun SettingsCalorieCalculatorCard(
    settings: UserSettings,
    draft: SettingsDraft,
    onUpdateDraft: ((SettingsDraft) -> SettingsDraft) -> Unit,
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
    ) -> Unit
) {
    val semantic = LocalAklatyColors.current

    val gender = draft.calcGender ?: settings.calcGender
    val ageText = draft.calcAgeText ?: settings.calcAge.toString()
    val weightText = draft.calcWeightText ?: settings.calcWeightKg.roundToInt().toString()
    val heightText = draft.calcHeightText ?: settings.calcHeightCm.roundToInt().toString()
    val activity = draft.calcActivity ?: settings.calcActivity
    val dietGoal = draft.calcGoal ?: settings.calcGoal
    val weeklyRate = CalorieCalculator.sanitizeWeeklyRate(
        draft.calcWeeklyRateKg ?: settings.calcWeeklyRateKg
    )

    val parsedAge = ageText.toIntOrNull()
    val parsedWeight = weightText.toFloatOrNull()
    val parsedHeight = heightText.toFloatOrNull()

    val result = CalorieCalculator.calculate(
        gender = gender,
        age = parsedAge,
        weightKg = parsedWeight,
        heightCm = parsedHeight,
        activity = activity,
        goal = dietGoal,
        weeklyRateKg = weeklyRate
    )

    val safeAge = (parsedAge ?: 30).coerceIn(CalorieCalculator.MIN_AGE, CalorieCalculator.MAX_AGE)
    val safeWeight = (parsedWeight ?: 75f).coerceIn(CalorieCalculator.MIN_WEIGHT_KG, CalorieCalculator.MAX_WEIGHT_KG)
    val safeHeight = (parsedHeight ?: 170f).coerceIn(CalorieCalculator.MIN_HEIGHT_CM, CalorieCalculator.MAX_HEIGHT_CM)

    AklatyCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Calculate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = stringResource(R.string.settings_calculator_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MealFilterPill(
                label = "👨 ذكر",
                selected = gender == "male",
                onClick = { onUpdateDraft { it.copy(calcGender = "male") } },
                modifier = Modifier.weight(1f)
            )
            MealFilterPill(
                label = "👩 أنثى",
                selected = gender == "female",
                onClick = { onUpdateDraft { it.copy(calcGender = "female") } },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = ageText,
                onValueChange = { raw ->
                    onUpdateDraft { it.copy(calcAgeText = raw.filter { c -> c.isDigit() }.take(3)) }
                },
                label = { Text("العمر") },
                isError = result.ageOutOfRange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = weightText,
                onValueChange = { raw ->
                    onUpdateDraft { it.copy(calcWeightText = raw.filter { c -> c.isDigit() || c == '.' }.take(5)) }
                },
                label = { Text("الوزن كجم") },
                isError = result.weightOutOfRange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = heightText,
                onValueChange = { raw ->
                    onUpdateDraft { it.copy(calcHeightText = raw.filter { c -> c.isDigit() }.take(3)) }
                },
                label = { Text("الطول سم") },
                isError = result.heightOutOfRange,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.weight(1f)
            )
        }

        if (result.ageOutOfRange || result.weightOutOfRange || result.heightOutOfRange) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "تنبيه: الحاسبة بتشتغل في نطاق (العمر ${CalorieCalculator.MIN_AGE}–${CalorieCalculator.MAX_AGE}، الوزن ${CalorieCalculator.MIN_WEIGHT_KG.toInt()}–${CalorieCalculator.MAX_WEIGHT_KG.toInt()} كجم، الطول ${CalorieCalculator.MIN_HEIGHT_CM.toInt()}–${CalorieCalculator.MAX_HEIGHT_CM.toInt()} سم).",
                style = MaterialTheme.typography.bodySmall,
                color = semantic.amber
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "مستوى النشاط",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(6.dp))
        val activities = listOf(
            "sedentary" to "خامل",
            "light" to "خفيف",
            "moderate" to "متوسط",
            "active" to "نشيط"
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            activities.forEach { (id, label) ->
                MealFilterPill(
                    label = label,
                    selected = activity == id,
                    onClick = { onUpdateDraft { it.copy(calcActivity = id) } },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "هدفك",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MealFilterPill(
                label = "تخسيس",
                selected = dietGoal == "lose",
                onClick = { onUpdateDraft { it.copy(calcGoal = "lose") } },
                modifier = Modifier.weight(1f).testTag("calc_goal_lose")
            )
            MealFilterPill(
                label = "تثبيت",
                selected = dietGoal == "maintain",
                onClick = { onUpdateDraft { it.copy(calcGoal = "maintain") } },
                modifier = Modifier.weight(1f).testTag("calc_goal_maintain")
            )
            MealFilterPill(
                label = "زيادة",
                selected = dietGoal == "gain",
                onClick = { onUpdateDraft { it.copy(calcGoal = "gain") } },
                modifier = Modifier.weight(1f).testTag("calc_goal_gain")
            )
        }

        if (dietGoal == "lose" || dietGoal == "gain") {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = if (dietGoal == "lose") {
                    "معدل التخسيس في الأسبوع (الموصى به: نص كيلو)"
                } else {
                    "معدل الزيادة في الأسبوع (الموصى به: ربع أو نص كيلو)"
                },
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(6.dp))
            val rateRow1 = listOf(0.25f, 0.5f)
            val rateRow2 = listOf(0.75f, 1.0f)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(rateRow1, rateRow2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        pair.forEach { rate ->
                            val label = "${CalorieCalculator.rateArabicLabel(rate)} في الأسبوع"
                            MealFilterPill(
                                label = label,
                                selected = abs(weeklyRate - rate) < 0.01f,
                                onClick = { onUpdateDraft { it.copy(calcWeeklyRateKg = rate) } },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("calc_rate_${(rate * 100).roundToInt()}")
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        val deltaText = when {
            result.actualDailyDelta < 0 -> "${result.actualDailyDelta} سعر/يوم"
            result.actualDailyDelta > 0 -> "+${result.actualDailyDelta} سعر/يوم"
            else -> "ثبات (0)"
        }
        val expectedChangeText = when {
            dietGoal == "maintain" || abs(result.expectedWeeklyChangeKg) < 0.02 ->
                "التغيير المتوقع: ثبات في الوزن"
            result.expectedWeeklyChangeKg < 0 ->
                "متوقع نزول ~${String.format(Locale.US, "%.2f", abs(result.expectedWeeklyChangeKg))} كجم في الأسبوع"
            else ->
                "متوقع زيادة ~${String.format(Locale.US, "%.2f", result.expectedWeeklyChangeKg)} كجم في الأسبوع"
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = semantic.tealSoftTint,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "احتياجك اليومي المقترح",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "${result.targetKcal} ${stringResource(R.string.today_kcal_unit)} • ${result.targetProtein} ${stringResource(R.string.settings_gram_unit)} بروتين",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.testTag("calc_result_target")
                )
                Text(
                    text = "سعرات الثبات (TDEE): ${result.tdee} ${stringResource(R.string.today_kcal_unit)} • الفرق اليومي: $deltaText",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = expectedChangeText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        result.warnings.forEach { warning ->
            val isDanger = warning.severity == CalorieCalculator.WarningSeverity.DANGER
            val bgColor = if (isDanger) semantic.roseBg else semantic.amberBg
            val fgColor = if (isDanger) semantic.rose else semantic.amber
            Spacer(modifier = Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = bgColor,
                border = BorderStroke(1.dp, fgColor.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("calc_warning_${warning.code.name}")
            ) {
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(12.dp)
                ) {
                    Icon(
                        imageVector = if (isDanger) Icons.Rounded.ErrorOutline else Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = fgColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = warning.messageAr,
                        style = MaterialTheme.typography.bodySmall,
                        color = fgColor,
                        fontWeight = if (isDanger) FontWeight.SemiBold else FontWeight.Normal
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = {
                onApplyCalculator(
                    gender,
                    safeAge,
                    safeWeight,
                    safeHeight,
                    activity,
                    dietGoal,
                    weeklyRate,
                    result.targetKcal,
                    result.targetProtein
                )
            },
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("apply_calculator_button")
        ) {
            Text(stringResource(R.string.settings_apply_calculator))
        }
    }
}
