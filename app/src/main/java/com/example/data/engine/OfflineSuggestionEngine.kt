package com.example.data.engine

import com.example.data.model.FoodItem
import com.example.data.model.MealSuggestion
import com.example.data.model.MealType
import com.example.data.model.SuggestionPortion
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 100% Offline Rule-Based Suggestion Engine.
 * Uses only the user's saved foods to generate realistic 2-item Egyptian meal combos
 * and sensible single-food portions without ever suggesting absurd gram amounts.
 *
 * Scales cleanly to 250+ catalog foods by prioritizing favorites/most-used items and
 * excluding plain unsweetened low-calorie drinks from meal suggestions.
 */
object OfflineSuggestionEngine {

    private val NICE_MULTIPLIERS = listOf(0.5, 1.0, 1.5, 2.0, 2.5)
    private const val MAX_COMBO_POOL_PER_BUCKET = 30
    private const val MAX_SINGLES_POOL = 80

    fun generateSuggestions(
        savedFoods: List<FoodItem>,
        remainingKcal: Int,
        mealFilter: MealType?
    ): List<MealSuggestion> {
        if (savedFoods.isEmpty()) return emptyList()

        val mealFoods = savedFoods
            .filterNot { it.isSugarAdjustable && it.kcal100 <= 15 }
            .ifEmpty { savedFoods }

        val targetMeal = mealFilter ?: MealType.defaultForCurrentHour()
        val eligible = (if (mealFilter != null) {
            mealFoods.filter { mealFilter in it.mealTypes }.ifEmpty { mealFoods }
        } else {
            mealFoods
        }).sortedWith(
            compareByDescending<FoodItem> { it.isFavorite }
                .thenByDescending { it.usageCount }
                .thenBy { it.id }
        )

        // If user already reached or exceeded daily goal, suggest light options (<= 180 kcal)
        val effectiveBudget = when {
            remainingKcal <= 60 -> 150
            remainingKcal > 900 -> 650 // single meal realistic cap
            else -> remainingKcal
        }

        val minTarget = (effectiveBudget * 0.50).roundToInt().coerceAtLeast(80)
        val maxTarget = effectiveBudget.coerceAtLeast(150)

        val combos = buildCombos(eligible, minTarget, maxTarget, targetMeal)
        val singles = buildSingles(eligible.take(MAX_SINGLES_POOL), minTarget, maxTarget, targetMeal)

        return (combos.take(4) + singles.take(4))
    }

    private fun buildCombos(
        foods: List<FoodItem>,
        minTarget: Int,
        maxTarget: Int,
        mealType: MealType
    ): List<MealSuggestion> {
        if (foods.size < 2) return emptyList()

        val proteins = foods.filter { it.protein100 >= 8.5f }.take(MAX_COMBO_POOL_PER_BUCKET)
        val sidesOrCarbs = foods.filter { it.protein100 < 12.0f || it.kcal100 >= 120 }
            .take(MAX_COMBO_POOL_PER_BUCKET)

        val candidatePairs = mutableListOf<Pair<FoodItem, FoodItem>>()
        val seenKeys = mutableSetOf<String>()

        fun addPair(a: FoodItem, b: FoodItem) {
            if (a.id == b.id) return
            val key = if (a.id < b.id) "${a.id}_${b.id}" else "${b.id}_${a.id}"
            if (seenKeys.add(key)) {
                candidatePairs.add(a to b)
            }
        }

        // Prefer protein + carb/side pairings first
        for (p in proteins) {
            for (s in sidesOrCarbs) {
                addPair(p, s)
            }
        }
        // Fallback: any two distinct eligible foods
        if (candidatePairs.size < 4) {
            val fallbackPool = foods.take(MAX_COMBO_POOL_PER_BUCKET)
            for (i in fallbackPool.indices) {
                for (j in i + 1 until fallbackPool.size) {
                    addPair(fallbackPool[i], fallbackPool[j])
                }
            }
        }

        val results = mutableListOf<Pair<Int, MealSuggestion>>()

        for ((mainFood, sideFood) in candidatePairs) {
            val mainPortions = realisticPortionsFor(mainFood, isCombo = true)
            val sidePortions = realisticPortionsFor(sideFood, isCombo = true)

            var bestCombo: MealSuggestion? = null
            var bestScore = Int.MAX_VALUE

            val idealKcal = ((minTarget + maxTarget) * 0.55).roundToInt().coerceIn(minTarget, maxTarget)

            for (mp in mainPortions) {
                for (sp in sidePortions) {
                    val totalKcal = mp.kcal + sp.kcal
                    if (totalKcal in minTarget..maxTarget) {
                        val totalProtein = ((mp.protein + sp.protein) * 10f).roundToInt() / 10f
                        val distance = abs(totalKcal - idealKcal)
                        // Reward higher protein and favorite/frequently-used foods slightly
                        val familiarityBonus = (if (mainFood.isFavorite) 12 else 0) +
                            (if (sideFood.isFavorite) 12 else 0) +
                            min(mainFood.usageCount + sideFood.usageCount, 20)
                        val score = distance - (totalProtein * 2.5f).roundToInt() - familiarityBonus
                        if (score < bestScore) {
                            bestScore = score
                            bestCombo = MealSuggestion(
                                id = "combo_${mainFood.id}_${sideFood.id}_${mp.grams}_${sp.grams}",
                                title = "${mainFood.name} + ${sideFood.name}",
                                subtitle = "${mp.portionLabel} + ${sp.portionLabel}",
                                isCombo = true,
                                mealType = mealType,
                                items = listOf(mp, sp),
                                totalKcal = totalKcal,
                                totalProtein = totalProtein
                            )
                        }
                    }
                }
            }

            if (bestCombo != null) {
                results.add(bestScore to bestCombo)
            }
        }

        return results.sortedBy { it.first }.map { it.second }
    }

    private fun buildSingles(
        foods: List<FoodItem>,
        minTarget: Int,
        maxTarget: Int,
        mealType: MealType
    ): List<MealSuggestion> {
        val idealKcal = (maxTarget * 0.75).roundToInt().coerceAtLeast(100)

        return foods.mapNotNull { food ->
            val options = realisticPortionsFor(food, isCombo = false)
            val fitting = options.filter { it.kcal in 40..maxTarget }
            val chosen = fitting.minByOrNull { abs(it.kcal - idealKcal) }
                ?: options.minByOrNull { it.kcal }
                ?: return@mapNotNull null

            val familiarityBonus = (if (food.isFavorite) 15 else 0) + min(food.usageCount, 15)
            val score = if (chosen.kcal in minTarget..maxTarget) {
                abs(chosen.kcal - idealKcal) - familiarityBonus
            } else {
                abs(chosen.kcal - idealKcal) + 250 - familiarityBonus
            }

            score to MealSuggestion(
                id = "single_${food.id}_${chosen.grams}",
                title = food.name,
                subtitle = "${chosen.portionLabel} (${chosen.grams} جم)",
                isCombo = false,
                mealType = mealType,
                items = listOf(chosen),
                totalKcal = chosen.kcal,
                totalProtein = chosen.protein
            )
        }.sortedBy { it.first }.map { it.second }
    }

    private fun realisticPortionsFor(food: FoodItem, isCombo: Boolean): List<SuggestionPortion> {
        val maxGramsCap = realisticMaxGrams(food, isCombo)
        val unitG = food.unitGrams.coerceAtLeast(20)
        val maxMult = if (isCombo) 2.0 else 2.5

        val portions = NICE_MULTIPLIERS
            .filter { it <= maxMult }
            .mapNotNull { mult ->
                val grams = (unitG * mult).roundToInt()
                if (grams < 25 || grams > maxGramsCap) return@mapNotNull null
                val kcal = food.kcalForGrams(grams)
                val protein = food.proteinForGrams(grams)
                SuggestionPortion(
                    food = food,
                    grams = grams,
                    portionLabel = formatUnitMultiplier(mult, food.unitName),
                    kcal = kcal,
                    protein = protein
                )
            }

        if (portions.isNotEmpty()) return portions

        // Fallback single safe portion
        val safeGrams = min(unitG, maxGramsCap).coerceAtLeast(30)
        return listOf(
            SuggestionPortion(
                food = food,
                grams = safeGrams,
                portionLabel = "$safeGrams جم",
                kcal = food.kcalForGrams(safeGrams),
                protein = food.proteinForGrams(safeGrams)
            )
        )
    }

    private fun realisticMaxGrams(food: FoodItem, isCombo: Boolean): Int {
        // Strict realistic caps so we never suggest absurd quantities like 500g of one item
        val baseCap = when {
            food.kcal100 >= 240 -> if (isCombo) 130 else 160 // e.g., bread, calorie-dense items
            food.unitGrams <= 70 -> if (isCombo) 150 else 180 // e.g., eggs, baladi bread
            else -> if (isCombo) 220 else 260 // e.g., chicken, rice, foul, lentils, yogurt
        }
        val byUnitCap = (food.unitGrams * if (isCombo) 2.0 else 2.5).roundToInt()
        return min(baseCap, byUnitCap).coerceAtLeast(food.unitGrams.coerceAtMost(200))
    }

    private fun formatUnitMultiplier(mult: Double, unitName: String): String {
        val unit = unitName.ifBlank { "حصة" }
        return when (mult) {
            0.5 -> "نص $unit"
            1.0 -> "1 $unit"
            1.5 -> "1.5 $unit"
            2.0 -> "2 $unit"
            2.5 -> "2.5 $unit"
            else -> "$mult $unit"
        }
    }
}
