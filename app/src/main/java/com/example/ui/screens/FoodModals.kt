package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.engine.SugarCalculator
import com.example.data.model.AiAutoFillResult
import com.example.data.model.FoodCatalogDefaults
import com.example.data.model.FoodItem
import com.example.data.model.MealType
import com.example.data.repository.AklatyRepository
import com.example.ui.components.AklatyConfirmDialog
import com.example.ui.components.MealFilterPill
import com.example.ui.theme.LocalAklatyColors
import kotlin.math.roundToInt

private const val MIN_LOG_GRAMS = 5

/** Saves a set of meal types as their ids ("lunch,dinner") so it fits in a Bundle. */
private val MealTypeSetSaver = Saver<Set<MealType>, String>(
    save = { set -> set.joinToString(",") { it.id } },
    restore = { csv ->
        csv.split(",").mapNotNull { id -> MealType.entries.firstOrNull { it.id == id } }.toSet()
            .ifEmpty { setOf(MealType.LUNCH) }
    }
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LogFoodBottomSheet(
    food: FoodItem,
    bigVisualMode: Boolean,
    onConfirmLog: (grams: Int, meal: MealType, sugarSpoons: Int, sugarSize: SugarCalculator.SugarSpoonSize) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val semantic = LocalAklatyColors.current

    // BUG-02: rememberSaveable so the amount survives rotation / the app being killed in the background.
    var grams by rememberSaveable(food.id) { mutableIntStateOf(food.unitGrams.coerceAtLeast(10)) }
    var gramsText by rememberSaveable(food.id) { mutableStateOf(food.unitGrams.coerceAtLeast(10).toString()) }
    var selectedMeal by rememberSaveable(food.id) {
        val currentDefault = MealType.defaultForCurrentHour()
        mutableStateOf(
            if (currentDefault in food.mealTypes) currentDefault
            else food.mealTypes.firstOrNull() ?: currentDefault
        )
    }
    var sugarSpoons by rememberSaveable(food.id) { mutableIntStateOf(0) }
    var sugarSizeId by rememberSaveable(food.id) { mutableStateOf(SugarCalculator.SugarSpoonSize.SMALL.id) }
    val sugarSize = SugarCalculator.SugarSpoonSize.fromId(sugarSizeId)

    val drinkKcal = food.kcalForGrams(grams)
    val addedSugarKcal = if (food.isSugarAdjustable) SugarCalculator.sugarKcal(sugarSpoons, sugarSize) else 0
    val liveKcal = drinkKcal + addedSugarKcal
    val liveProtein = food.proteinForGrams(grams)

    fun setGramsValue(newVal: Int) {
        val clamped = newVal.coerceIn(MIN_LOG_GRAMS, AklatyRepository.MAX_LOG_ITEM_GRAMS)
        grams = clamped
        gramsText = clamped.toString()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header with Food Icon & Name
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(if (bigVisualMode) 72.dp else 60.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(semantic.tealSoftTint),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = food.emoji, fontSize = if (bigVisualMode) 38.sp else 32.sp)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = food.name,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${food.kcal100} سعر • ${food.protein100} جم بروتين لكل 100 جم",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
                }
            }

            // Live Calculated Calories & Protein Banner
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "$liveKcal",
                                fontSize = if (bigVisualMode) 34.sp else 28.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("log_food_live_kcal")
                            )
                            Text(
                                text = "سعر حراري",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(36.dp)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "$liveProtein جم",
                                fontSize = if (bigVisualMode) 26.sp else 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = semantic.protein
                            )
                            Text(
                                text = "بروتين",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    if (food.isSugarAdjustable && sugarSpoons > 0) {
                        Spacer(modifier = Modifier.height(6.dp))
                        val sugarG = SugarCalculator.sugarGrams(sugarSpoons, sugarSize)
                        Text(
                            text = "المشروب: $drinkKcal سعر + السكر ($sugarG جم): $addedSugarKcal سعر",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // Sugar spoons selector for sugar-adjustable drinks
            if (food.isSugarAdjustable) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.testTag("sugar_picker_section")
                ) {
                    Text(
                        text = "🍬 السكر (عدد المعالق)",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SugarCalculator.SugarSpoonSize.entries.forEach { sizeOption ->
                            MealFilterPill(
                                label = "${sizeOption.arabicLabel} (${sizeOption.kcalPerSpoon} سعر)",
                                selected = sugarSize == sizeOption,
                                onClick = { sugarSizeId = sizeOption.id },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sugar_size_${sizeOption.id}")
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (count in 0..SugarCalculator.MAX_SUGAR_SPOONS) {
                            val selected = sugarSpoons == count
                            val label = if (count == 0) "بدون سكر" else "$count"
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { sugarSpoons = count }
                                    .testTag("sugar_spoons_$count")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = if (count == 0) 14.dp else 16.dp)
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Quick Household Portion Buttons (no scale needed!)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "كمية سريعة (بدون ميزان)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                val halfUnit = (food.unitGrams * 0.5).roundToInt().coerceAtLeast(10)
                val oneUnit = food.unitGrams.coerceAtLeast(10)
                val twoUnits = (food.unitGrams * 2).coerceAtLeast(20)
                val quickPresets = listOf(
                    "نص ${food.unitName}" to halfUnit,
                    "1 ${food.unitName}" to oneUnit,
                    "2 ${food.unitName}" to twoUnits,
                    "50 جم" to 50,
                    "100 جم" to 100,
                    "200 جم" to 200
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickPresets.forEach { (label, g) ->
                        val isSelected = grams == g
                        val chipText = if (label.endsWith("جم")) label else "$label ($g جم)"
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .height(46.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { setGramsValue(g) }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp)
                            ) {
                                Text(
                                    text = chipText,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // Exact Grams Input + (-10g / +10g) Stepper
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "أو عدّل الجرامات بالظبط",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { setGramsValue(grams - 10) },
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                        modifier = Modifier.testTag("grams_minus_10")
                    ) {
                        Icon(Icons.Rounded.Remove, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(2.dp))
                        Text("10 جم")
                    }

                    OutlinedTextField(
                        value = gramsText,
                        onValueChange = { raw ->
                            // BUG-01: what is shown is always exactly what gets logged. Empty/0
                            // disables the log button; anything above the max snaps to the max.
                            val digits = raw.filter { it.isDigit() }.take(4)
                            val parsed = digits.toIntOrNull() ?: 0
                            if (parsed > AklatyRepository.MAX_LOG_ITEM_GRAMS) {
                                setGramsValue(parsed)
                            } else {
                                gramsText = digits
                                grams = parsed
                            }
                        },
                        isError = grams < MIN_LOG_GRAMS,
                        suffix = { Text("جم") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("exact_grams_input")
                    )

                    OutlinedButton(
                        onClick = { setGramsValue(grams + 10) },
                        shape = RoundedCornerShape(16.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
                        modifier = Modifier.testTag("grams_plus_10")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(2.dp))
                        Text("10 جم")
                    }
                }
            }

            // Meal Selector
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "الوجبة",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MealType.entries.forEach { meal ->
                        MealFilterPill(
                            label = "${meal.emoji} ${meal.arabicLabel}",
                            selected = selectedMeal == meal,
                            onClick = { selectedMeal = meal },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Huge Confirm Button
            Button(
                onClick = {
                    onConfirmLog(grams, selectedMeal, sugarSpoons, sugarSize)
                    onDismiss()
                },
                enabled = grams >= MIN_LOG_GRAMS,
                shape = RoundedCornerShape(20.dp),
                contentPadding = PaddingValues(vertical = 16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("confirm_log_food_button")
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "سجّل الأكلة — $liveKcal سعر",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddEditFoodModal(
    existingFood: FoodItem?,
    hasGeminiKey: Boolean,
    isAutoFilling: Boolean,
    onAutoFillClick: (foodName: String, onFilled: (AiAutoFillResult) -> Unit) -> Unit,
    onSaveFood: (FoodItem) -> Unit,
    onDeleteFood: (FoodItem) -> Unit,
    onDismiss: () -> Unit,
    usedInMealsCount: Int = 0
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val semantic = LocalAklatyColors.current

    // BUG-02: rememberSaveable so a half-typed food survives rotation / process death.
    val key = existingFood?.id
    var name by rememberSaveable(key) { mutableStateOf(existingFood?.name ?: "") }
    var kcal100 by rememberSaveable(key) { mutableStateOf(existingFood?.kcal100?.toString() ?: "") }
    var protein100 by rememberSaveable(key) {
        mutableStateOf(existingFood?.protein100?.toString() ?: "")
    }
    var unitName by rememberSaveable(key) { mutableStateOf(existingFood?.unitName ?: "طبق") }
    var unitGrams by rememberSaveable(key) {
        mutableStateOf(existingFood?.unitGrams?.toString() ?: "150")
    }
    var selectedEmoji by rememberSaveable(key) {
        mutableStateOf(existingFood?.emoji ?: "🥣")
    }
    var selectedMeals by rememberSaveable(key, stateSaver = MealTypeSetSaver) {
        mutableStateOf(existingFood?.mealTypes ?: setOf(MealType.LUNCH))
    }
    var isSugarAdjustable by rememberSaveable(key) {
        mutableStateOf(existingFood?.isSugarAdjustable ?: false)
    }
    var validationError by rememberSaveable { mutableStateOf<String?>(null) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }

    if (showDeleteConfirm && existingFood != null) {
        // DATA-02: say when the food is part of ready-made meals.
        val mealsNote = if (usedInMealsCount > 0) {
            "\n\n⚠️ الأكلة دي موجودة في $usedInMealsCount وجبة جاهزة، والوجبات دي هتنقص الأكلة دي بعد الحذف."
        } else {
            ""
        }
        AklatyConfirmDialog(
            title = "حذف الأكلة؟",
            message = "متأكد إنك عايز تحذف \"${existingFood.name}\" من أكلاتك المحفوظة؟$mealsNote",
            confirmLabel = "حذف",
            onConfirm = {
                onDeleteFood(existingFood)
                onDismiss()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (existingFood == null) "إضافة أكلة جديدة" else "تعديل الأكلة",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
                }
            }

            // Food Name Input
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    validationError = null
                },
                label = { Text("اسم الأكلة (مثلاً: كشري أو محشي ورق عنب)") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("food_name_input")
            )

            // AI Auto-Fill Button
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (hasGeminiKey) semantic.aiAccentBg else MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(
                    1.dp,
                    if (hasGeminiKey) semantic.aiAccent.copy(alpha = 0.35f) else semantic.cardBorder
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ai_autofill_food_button")
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(enabled = !isAutoFilling) {
                        onAutoFillClick(name) { filled ->
                            kcal100 = filled.kcal100.toString()
                            protein100 = filled.protein100.toString()
                            unitName = filled.unitName
                            unitGrams = filled.unitGrams.toString()
                            selectedMeals = filled.meals
                            selectedEmoji = filled.emoji
                            validationError = null
                        }
                    }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp)
                ) {
                    if (isAutoFilling) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.5.dp,
                            color = semantic.aiAccent
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "جاري حساب السعرات بالذكاء الاصطناعي...",
                            style = MaterialTheme.typography.labelLarge,
                            color = semantic.aiAccent
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = if (hasGeminiKey) semantic.aiAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "✨ املأ القيم بالذكاء الاصطناعي",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (hasGeminiKey) semantic.aiAccent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Calories & Protein per 100g
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = kcal100,
                    onValueChange = {
                        kcal100 = it.filter { ch -> ch.isDigit() }.take(4)
                        validationError = null
                    },
                    label = { Text("سعرات / 100 جم *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("food_kcal_input")
                )
                OutlinedTextField(
                    value = protein100,
                    onValueChange = { raw ->
                        protein100 = raw.filter { it.isDigit() || it == '.' }.take(5)
                    },
                    label = { Text("بروتين / 100 جم") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("food_protein_input")
                )
            }

            // Household Unit Name & Grams
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = unitName,
                    onValueChange = { unitName = it },
                    label = { Text("الوحدة (طبق/رغيف)") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("food_unit_name_input")
                )
                OutlinedTextField(
                    value = unitGrams,
                    onValueChange = { unitGrams = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text("وزن الوحدة (جم)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("food_unit_grams_input")
                )
            }

            // Adjustable sugar toggle for custom drinks
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { isSugarAdjustable = !isSugarAdjustable }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text(
                            text = "مشروب بسكر قابل للتعديل",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "يظهرلك اختيار معالق السكر وقت التسجيل (زي الشاي والقهوة)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isSugarAdjustable,
                        onCheckedChange = { isSugarAdjustable = it },
                        modifier = Modifier.testTag("food_sugar_adjustable_switch")
                    )
                }
            }

            // Suitable Meal Tags
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "مناسبة لوجبة إيه؟",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MealType.entries.forEach { meal ->
                        val isChosen = meal in selectedMeals
                        MealFilterPill(
                            label = meal.arabicLabel,
                            selected = isChosen,
                            onClick = {
                                selectedMeals = if (isChosen && selectedMeals.size > 1) {
                                    selectedMeals - meal
                                } else {
                                    selectedMeals + meal
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // 24-Icon Visual Picker
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "اختار أيقونة الأكلة",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    FoodCatalogDefaults.FOOD_EMOJIS.forEach { emoji ->
                        val isSelected = emoji == selectedEmoji
                        Surface(
                            shape = CircleShape,
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = if (isSelected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { selectedEmoji = emoji }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(text = emoji, fontSize = 24.sp, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }

            if (validationError != null) {
                Text(
                    text = validationError!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            // Action Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (existingFood != null) {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.rose),
                        border = BorderStroke(1.dp, semantic.rose.copy(alpha = 0.45f)),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 15.dp),
                        modifier = Modifier.testTag("delete_food_button")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف الأكلة")
                    }
                }

                Button(
                    onClick = {
                        val trimmedName = name.trim()
                        val parsedKcal = kcal100.toIntOrNull()
                        if (trimmedName.isEmpty()) {
                            validationError = "من فضلك اكتب اسم الأكلة"
                            return@Button
                        }
                        if (parsedKcal == null || parsedKcal < 0) {
                            validationError = "اكتب السعرات لكل 100 جرام بشكل صحيح"
                            return@Button
                        }
                        // UX-02: no real food exceeds ~900 kcal / 100 g (pure fat) or 100 g protein / 100 g.
                        if (parsedKcal > 950) {
                            validationError = "السعرات لكل 100 جرام لازم تكون بين 0 و 950 — راجع الرقم"
                            return@Button
                        }
                        val rawProtein = protein100.trim().takeIf { it.isNotEmpty() }?.toFloatOrNull()
                        if (protein100.isNotBlank() && (rawProtein == null || rawProtein < 0f || rawProtein > 100f)) {
                            validationError = "البروتين لكل 100 جرام لازم يكون بين 0 و 100 جرام"
                            return@Button
                        }
                        val parsedProtein = rawProtein ?: 0f
                        val parsedUnitGrams = unitGrams.toIntOrNull()?.coerceIn(5, 2000) ?: 100
                        val cleanUnit = unitName.trim().ifEmpty { "طبق" }

                        val updated = (existingFood ?: FoodItem(
                            name = trimmedName,
                            emoji = selectedEmoji,
                            kcal100 = parsedKcal,
                            protein100 = parsedProtein,
                            unitName = cleanUnit,
                            unitGrams = parsedUnitGrams,
                            mealsCsv = selectedMeals.joinToString(",") { it.id },
                            isSugarAdjustable = isSugarAdjustable
                        )).copy(
                            name = trimmedName,
                            emoji = selectedEmoji,
                            kcal100 = parsedKcal,
                            protein100 = parsedProtein,
                            unitName = cleanUnit,
                            unitGrams = parsedUnitGrams,
                            mealsCsv = selectedMeals.joinToString(",") { it.id },
                            isSugarAdjustable = isSugarAdjustable
                        )
                        onSaveFood(updated)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(vertical = 15.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("save_food_button")
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (existingFood == null) "حفظ الأكلة" else "حفظ التعديلات",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}
