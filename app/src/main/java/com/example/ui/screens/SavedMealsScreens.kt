package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FoodItem
import com.example.data.model.MealType
import com.example.data.model.SavedMealPortion
import com.example.data.model.SavedMealUi
import com.example.ui.components.AklatyCard
import com.example.ui.components.AklatyConfirmDialog
import com.example.ui.components.MealBadge
import com.example.ui.components.MealFilterPill
import com.example.ui.theme.LocalAklatyColors
import com.example.util.ArabicTextUtils
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------------------------
// Ready-made meals ("وجبات جاهزة"): build a meal once from saved foods, log it with one tap.
// ---------------------------------------------------------------------------------------------

private const val MIN_PORTION_GRAMS = 5
private const val MAX_PORTION_GRAMS = 1500

/** Grams step for +/- buttons: half the food's household unit, at least 5 g. */
private fun stepFor(food: FoodItem): Int = (food.unitGrams / 2).coerceAtLeast(MIN_PORTION_GRAMS)

private fun portionText(food: FoodItem, grams: Int): String {
    if (food.unitGrams <= 0) return "$grams جم"
    val ratio = grams.toDouble() / food.unitGrams.toDouble()
    val rounded = (ratio * 10.0).roundToInt() / 10.0
    val count = if (rounded == rounded.toInt().toDouble()) rounded.toInt().toString() else rounded.toString()
    val units = when (rounded) {
        0.5 -> "نص ${food.unitName}"
        else -> "$count ${food.unitName}"
    }
    return "$grams جم • $units"
}

/** List of the user's ready-made meals, shown inside the "أكلاتي" tab. */
@Composable
fun SavedMealsListScreen(
    meals: List<SavedMealUi>,
    hasFoods: Boolean,
    bigVisualMode: Boolean,
    onMealClick: (SavedMealUi) -> Unit,
    onEditMeal: (SavedMealUi) -> Unit,
    onAddMeal: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "meals_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "وجباتك الجاهزة (${meals.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "جهّز الوجبة مرة واحدة وسجّلها بضغطة",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Button(
                    onClick = onAddMeal,
                    enabled = hasFoods,
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                    modifier = Modifier.testTag("add_saved_meal_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("وجبة جديدة")
                }
            }
        }

        if (meals.isEmpty()) {
            item(key = "meals_empty") {
                AklatyCard(contentPadding = PaddingValues(24.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(text = "🍱", fontSize = 42.sp)
                        Text(
                            text = "لسه معملتش وجبات جاهزة",
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = if (hasFoods) {
                                "مثلاً «غدا العدس»: عدس + عيش + سلطة. اعملها مرة وبعد كده سجّلها بضغطة واحدة."
                            } else {
                                "ضيف أكلاتك الأول في «أكلات»، وبعدين تقدر تجمعهم في وجبة."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            items(meals, key = { it.meal.id }) { meal ->
                SavedMealCard(
                    meal = meal,
                    bigVisualMode = bigVisualMode,
                    onClick = { onMealClick(meal) },
                    onEdit = { onEditMeal(meal) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun SavedMealCard(
    meal: SavedMealUi,
    bigVisualMode: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit
) {
    val semantic = LocalAklatyColors.current
    AklatyCard(
        onClick = onClick,
        contentPadding = PaddingValues(16.dp),
        modifier = Modifier.testTag("saved_meal_card_${meal.meal.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = meal.meal.name,
                        style = if (bigVisualMode) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    MealBadge(mealType = meal.meal.meal)
                }
                Text(
                    text = meal.portions.joinToString(" • ") { "${it.food.emoji} ${it.food.name}" }
                        .ifEmpty { "الوجبة فاضية — اضغط تعديل وضيف أكلات" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${meal.totalKcal} سعر • ${meal.totalProtein} جم بروتين",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                if (meal.missingCount > 0) {
                    Text(
                        text = "⚠️ ${meal.missingCount} أكلة اتحذفت من أكلاتك",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.amber
                    )
                }
            }
            IconButton(onClick = onEdit, modifier = Modifier.testTag("edit_saved_meal_${meal.meal.id}")) {
                Icon(Icons.Rounded.Edit, contentDescription = "تعديل الوجبة", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Horizontal strip on the Today tab: tap a ready-made meal to log it. */
@Composable
internal fun SavedMealsStripSection(
    meals: List<SavedMealUi>,
    bigVisualMode: Boolean,
    onMealClick: (SavedMealUi) -> Unit,
    onManageMeals: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "🍱 وجباتك الجاهزة",
                style = if (bigVisualMode) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "إدارة",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onManageMeals)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("manage_saved_meals")
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(meals, key = { it.meal.id }) { meal ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, LocalAklatyColors.current.cardBorder),
                    shadowElevation = 1.dp,
                    modifier = Modifier
                        .widthIn(min = 150.dp, max = 220.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onMealClick(meal) }
                        .testTag("today_saved_meal_${meal.meal.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${meal.meal.meal.emoji} ${meal.meal.name}",
                            style = if (bigVisualMode) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = meal.portions.joinToString(" • ") { it.food.name },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${meal.totalKcal} سعر",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GramsStepper(
    food: FoodItem,
    grams: Int,
    onGramsChange: (Int) -> Unit,
    testTagPrefix: String
) {
    val step = stepFor(food)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        IconButton(
            onClick = { onGramsChange((grams - step).coerceAtLeast(MIN_PORTION_GRAMS)) },
            enabled = grams > MIN_PORTION_GRAMS,
            modifier = Modifier.size(36.dp).testTag("${testTagPrefix}_minus")
        ) {
            Icon(Icons.Rounded.Remove, contentDescription = "نقص الكمية")
        }
        Text(
            text = "$grams جم",
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(min = 56.dp)
        )
        IconButton(
            onClick = { onGramsChange((grams + step).coerceAtMost(MAX_PORTION_GRAMS)) },
            enabled = grams < MAX_PORTION_GRAMS,
            modifier = Modifier.size(36.dp).testTag("${testTagPrefix}_plus")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "زود الكمية")
        }
    }
}

@Composable
private fun PortionRow(
    food: FoodItem,
    grams: Int,
    onGramsChange: (Int) -> Unit,
    testTagPrefix: String,
    onRemove: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = food.emoji, fontSize = 26.sp)
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = food.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${portionText(food, grams)} • ${food.kcalForGrams(grams)} سعر",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        GramsStepper(food = food, grams = grams, onGramsChange = onGramsChange, testTagPrefix = testTagPrefix)
        if (onRemove != null) {
            IconButton(onClick = onRemove, modifier = Modifier.size(36.dp).testTag("${testTagPrefix}_remove")) {
                Icon(Icons.Rounded.Close, contentDescription = "شيل الأكلة من الوجبة", tint = LocalAklatyColors.current.rose)
            }
        }
    }
}

@Composable
private fun MealTypeSelector(selected: MealType, onSelect: (MealType) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(MealType.entries) { meal ->
            MealFilterPill(
                label = "${meal.emoji} ${meal.arabicLabel}",
                selected = selected == meal,
                onClick = { onSelect(meal) }
            )
        }
    }
}

@Composable
private fun TotalsBar(totalKcal: Int, totalProtein: Float) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = LocalAklatyColors.current.tealSoftTint,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "الإجمالي",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "$totalKcal سعر • $totalProtein جم بروتين",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.testTag("saved_meal_total")
            )
        }
    }
}

private fun sumProtein(portions: List<SavedMealPortion>): Float =
    ((portions.sumOf { it.protein.toDouble() } * 10.0).roundToInt() / 10.0).toFloat()

/** Bottom sheet that logs a ready-made meal; every amount can be tweaked before logging. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogSavedMealSheet(
    meal: SavedMealUi,
    bigVisualMode: Boolean,
    onConfirmLog: (mealType: MealType, portions: List<SavedMealPortion>) -> Unit,
    onEdit: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // BUG-02: rememberSaveable so edited amounts survive rotation / process death.
    val grams = rememberSaveable(meal.meal.id, saver = IntStateListSaver) {
        mutableStateListOf(*meal.portions.map { it.grams }.toTypedArray())
    }
    var mealType by rememberSaveable(meal.meal.id) { mutableStateOf(meal.meal.meal) }
    val current = meal.portions.mapIndexed { i, p -> p.copy(grams = grams.getOrElse(i) { p.grams }) }
    val totalKcal = current.sumOf { it.kcal }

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
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "🍱 ${meal.meal.name}",
                    style = if (bigVisualMode) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onEdit, modifier = Modifier.testTag("log_sheet_edit_meal")) {
                    Icon(Icons.Rounded.Edit, contentDescription = "تعديل الوجبة")
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "إغلاق")
                }
            }

            MealTypeSelector(selected = mealType, onSelect = { mealType = it })

            if (current.isEmpty()) {
                Text(
                    text = "الوجبة دي مفيهاش أكلات متاحة — اضغط تعديل وضيف أكلات.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Text(
                    text = "غيّر الكمية لو حابب، وبعدين سجّل الوجبة كلها مرة واحدة:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                current.forEachIndexed { index, portion ->
                    PortionRow(
                        food = portion.food,
                        grams = portion.grams,
                        onGramsChange = { grams[index] = it },
                        testTagPrefix = "log_meal_item_$index"
                    )
                    if (index < current.lastIndex) HorizontalDivider(color = LocalAklatyColors.current.cardBorder)
                }
            }

            if (meal.missingCount > 0) {
                Text(
                    text = "⚠️ ${meal.missingCount} أكلة في الوجبة دي اتحذفت من أكلاتك ومش هتتسجل.",
                    style = MaterialTheme.typography.labelMedium,
                    color = LocalAklatyColors.current.amber
                )
            }

            TotalsBar(totalKcal = totalKcal, totalProtein = sumProtein(current))

            Button(
                onClick = {
                    onConfirmLog(mealType, current)
                    onDismiss()
                },
                enabled = current.isNotEmpty(),
                shape = RoundedCornerShape(18.dp),
                contentPadding = PaddingValues(vertical = 16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("confirm_log_saved_meal")
            ) {
                Text("سجّل الوجبة ($totalKcal سعر)", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

private data class EditorPortion(val foodId: Long, val grams: Int)

/** Saves an editable Int list (log-sheet amounts) into a Bundle-friendly List<Int>. */
private val IntStateListSaver = listSaver<SnapshotStateList<Int>, Int>(
    save = { it.toList() },
    restore = { it.toMutableStateList() }
)

/** Saves editor portions as a flat [foodId, grams, foodId, grams, …] list of Longs. */
private val EditorPortionListSaver = listSaver<SnapshotStateList<EditorPortion>, Long>(
    save = { list -> list.flatMap { listOf(it.foodId, it.grams.toLong()) } },
    restore = { flat ->
        flat.chunked(2).map { (id, g) -> EditorPortion(id, g.toInt()) }.toMutableStateList()
    }
)

/** Create or edit a ready-made meal: name, meal type, foods and default amounts. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedMealEditorSheet(
    existing: SavedMealUi?,
    foods: List<FoodItem>,
    onSave: (mealId: Long, name: String, mealType: MealType, items: List<Pair<Long, Int>>) -> Unit,
    onDelete: (mealId: Long) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val key = existing?.meal?.id ?: 0L
    // BUG-02: rememberSaveable so a half-built meal survives rotation / process death.
    // (AklatyApp only shows this sheet once `existing` is loaded, so `key` never changes mid-edit.)
    var name by rememberSaveable(key) { mutableStateOf(existing?.meal?.name ?: "") }
    var mealType by rememberSaveable(key) { mutableStateOf(existing?.meal?.meal ?: MealType.defaultForCurrentHour()) }
    val portions = rememberSaveable(key, saver = EditorPortionListSaver) {
        mutableStateListOf(*(existing?.portions?.map { EditorPortion(it.food.id, it.grams) } ?: emptyList()).toTypedArray())
    }
    var showPicker by rememberSaveable(key) { mutableStateOf(existing == null) }
    var query by rememberSaveable(key) { mutableStateOf("") }
    var error by rememberSaveable(key) { mutableStateOf<String?>(null) }
    var showDeleteConfirm by rememberSaveable(key) { mutableStateOf(false) }
    val missingCount = existing?.missingCount ?: 0

    val foodsById = remember(foods) { foods.associateBy { it.id } }
    val resolved = portions.mapNotNull { p -> foodsById[p.foodId]?.let { SavedMealPortion(it, p.grams) } }

    if (showDeleteConfirm && existing != null) {
        AklatyConfirmDialog(
            title = "حذف الوجبة؟",
            message = "هتتحذف الوجبة الجاهزة «${existing.meal.name}» بس. أكلاتك وسجل وجباتك مش هيتأثروا.",
            confirmLabel = "حذف",
            onConfirm = {
                onDelete(existing.meal.id)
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
                    text = if (existing == null) "وجبة جاهزة جديدة" else "تعديل الوجبة",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "إغلاق")
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it.take(40)
                    error = null
                },
                label = { Text("اسم الوجبة (مثلاً: غدا العدس)") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("saved_meal_name_input")
            )

            MealTypeSelector(selected = mealType, onSelect = { mealType = it })

            Text(
                text = "أكلات الوجبة (${resolved.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )

            // DATA-01: saving replaces the item list, so foods that were deleted from "أكلاتي"
            // disappear from the meal — tell the user before that happens.
            if (missingCount > 0) {
                Text(
                    text = "⚠️ فيه $missingCount أكلة في الوجبة دي اتحذفت من أكلاتك، وهتتشال من الوجبة لما تحفظ.",
                    style = MaterialTheme.typography.labelMedium,
                    color = LocalAklatyColors.current.amber,
                    modifier = Modifier.testTag("saved_meal_missing_warning")
                )
            }

            if (resolved.isEmpty()) {
                Text(
                    text = "لسه مفيش أكلات — اختار من أكلاتك تحت.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                resolved.forEachIndexed { index, portion ->
                    PortionRow(
                        food = portion.food,
                        grams = portion.grams,
                        onGramsChange = { g ->
                            val i = portions.indexOfFirst { it.foodId == portion.food.id }
                            if (i >= 0) portions[i] = portions[i].copy(grams = g)
                        },
                        testTagPrefix = "editor_item_$index",
                        onRemove = { portions.removeAll { it.foodId == portion.food.id } }
                    )
                }
                TotalsBar(totalKcal = resolved.sumOf { it.kcal }, totalProtein = sumProtein(resolved))
            }

            OutlinedButton(
                onClick = { showPicker = !showPicker },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("saved_meal_toggle_picker")
            ) {
                Icon(
                    imageVector = if (showPicker) Icons.Rounded.Close else Icons.Rounded.Add,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (showPicker) "إخفاء قائمة الأكلات" else "ضيف أكلة من أكلاتي")
            }

            if (showPicker) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("ابحث في أكلاتك...") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("saved_meal_food_search")
                )
                val q = ArabicTextUtils.normalizeForSearch(query)
                val chosenIds = portions.map { it.foodId }.toSet()
                val candidates = foods
                    .filter {
                        it.id !in chosenIds &&
                            (q.isEmpty() || ArabicTextUtils.normalizeForSearch(it.name).contains(q))
                    }
                    .take(30)
                if (candidates.isEmpty()) {
                    Text(
                        text = if (foods.isEmpty()) "مفيش أكلات محفوظة لسه." else "مفيش أكلات تانية مطابقة.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                candidates.forEach { food ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                portions.add(EditorPortion(food.id, food.unitGrams.coerceIn(MIN_PORTION_GRAMS, MAX_PORTION_GRAMS)))
                                error = null
                            }
                            .testTag("saved_meal_pick_${food.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = food.emoji, fontSize = 22.sp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = food.name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "1 ${food.unitName} • ${food.unitKcal()} سعر",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "ضيف", tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            error?.let {
                Text(text = it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (existing != null) {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        shape = RoundedCornerShape(18.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = LocalAklatyColors.current.rose),
                        border = BorderStroke(1.dp, LocalAklatyColors.current.rose.copy(alpha = 0.45f)),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 15.dp),
                        modifier = Modifier.testTag("delete_saved_meal_button")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "حذف الوجبة")
                    }
                }
                Button(
                    onClick = {
                        val cleanName = name.trim()
                        when {
                            cleanName.isEmpty() -> error = "اكتب اسم للوجبة"
                            resolved.isEmpty() -> error = "ضيف أكلة واحدة على الأقل للوجبة"
                            else -> {
                                onSave(key, cleanName, mealType, resolved.map { it.food.id to it.grams })
                                onDismiss()
                            }
                        }
                    },
                    shape = RoundedCornerShape(18.dp),
                    contentPadding = PaddingValues(vertical = 15.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("save_saved_meal_button")
                ) {
                    Text(if (existing == null) "احفظ الوجبة" else "احفظ التعديلات", style = MaterialTheme.typography.titleMedium)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

/** Switch at the top of the "أكلاتي" tab between single foods and ready-made meals. */
@Composable
fun MyFoodsModeToggle(
    showMeals: Boolean,
    foodsCount: Int,
    mealsCount: Int,
    onSelect: (showMeals: Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        MealFilterPill(
            label = "🍽️ أكلات ($foodsCount)",
            selected = !showMeals,
            onClick = { onSelect(false) },
            modifier = Modifier
                .weight(1f)
                .testTag("my_foods_mode_foods")
        )
        MealFilterPill(
            label = "🍱 وجبات جاهزة ($mealsCount)",
            selected = showMeals,
            onClick = { onSelect(true) },
            modifier = Modifier
                .weight(1f)
                .testTag("my_foods_mode_meals")
        )
    }
}

/** Shown on Today when the user has no ready-made meals yet, to make the feature discoverable. */
@Composable
internal fun SavedMealsPromptCard(onCreateMeal: () -> Unit) {
    AklatyCard(
        onClick = onCreateMeal,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        modifier = Modifier.testTag("saved_meals_prompt")
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(text = "🍱", fontSize = 28.sp)
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "بتاكل نفس الوجبة كتير؟",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "اعملها «وجبة جاهزة» مرة واحدة وسجّلها بعد كده بضغطة.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(Icons.Rounded.Add, contentDescription = "اعمل وجبة جاهزة", tint = MaterialTheme.colorScheme.primary)
        }
    }
}
