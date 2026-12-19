package com.example.data.engine

import com.example.data.model.FoodItem

/**
 * Pure calculation helper for drinks with user-selectable sugar spoons.
 * Base catalog drink entries are stored without sugar; sugar calories are added on log.
 */
object SugarCalculator {

    const val MAX_SUGAR_SPOONS = 6
    const val KCAL_PER_GRAM_SUGAR = 4

    enum class SugarSpoonSize(
        val id: String,
        val grams: Int,
        val kcalPerSpoon: Int,
        val arabicLabel: String
    ) {
        SMALL("small", grams = 5, kcalPerSpoon = 20, arabicLabel = "معلقة صغيرة"),
        LARGE("large", grams = 12, kcalPerSpoon = 48, arabicLabel = "معلقة كبيرة");

        companion object {
            fun fromId(id: String?): SugarSpoonSize =
                entries.firstOrNull { it.id == id } ?: SMALL
        }
    }

    fun sugarGrams(spoons: Int, size: SugarSpoonSize = SugarSpoonSize.SMALL): Int {
        val safeSpoons = spoons.coerceIn(0, MAX_SUGAR_SPOONS)
        return safeSpoons * size.grams
    }

    fun sugarKcal(spoons: Int, size: SugarSpoonSize = SugarSpoonSize.SMALL): Int {
        val safeSpoons = spoons.coerceIn(0, MAX_SUGAR_SPOONS)
        return safeSpoons * size.kcalPerSpoon
    }

    fun totalDrinkKcal(
        food: FoodItem,
        drinkGrams: Int,
        sugarSpoons: Int,
        size: SugarSpoonSize = SugarSpoonSize.SMALL
    ): Int {
        val base = food.kcalForGrams(drinkGrams)
        return base + sugarKcal(sugarSpoons, size)
    }

    /**
     * Formats the logged entry name so the user can see how much sugar was added
     * in their daily log without cluttering drinks logged without sugar.
     */
    fun formatDrinkLogName(
        baseName: String,
        sugarSpoons: Int,
        size: SugarSpoonSize = SugarSpoonSize.SMALL
    ): String {
        val safeSpoons = sugarSpoons.coerceIn(0, MAX_SUGAR_SPOONS)
        val cleanBase = baseName
            .replace("(بدون سكر)", "")
            .trim()
            .ifEmpty { baseName.trim() }
        if (safeSpoons == 0) return baseName.trim()

        val sugarPhrase = when (size) {
            SugarSpoonSize.SMALL -> when (safeSpoons) {
                1 -> "معلقة سكر"
                2 -> "معلقتين سكر"
                else -> "$safeSpoons معالق سكر"
            }
            SugarSpoonSize.LARGE -> when (safeSpoons) {
                1 -> "معلقة كبيرة سكر"
                2 -> "معلقتين كبار سكر"
                else -> "$safeSpoons معالق كبار سكر"
            }
        }
        return "$cleanBase + $sugarPhrase"
    }
}
