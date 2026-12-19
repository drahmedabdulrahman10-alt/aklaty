package com.example

import com.example.data.engine.CalorieCalculator
import com.example.data.engine.SugarCalculator
import com.example.data.model.FoodItem
import com.example.util.ArabicTextUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CalorieAndSugarTest {

    @Test
    fun calorieCalculator_dailyDeltaMatches7700KcalPerKgRule() {
        assertEquals(275, CalorieCalculator.dailyDeltaForRate(0.25f))
        assertEquals(550, CalorieCalculator.dailyDeltaForRate(0.5f))
        assertEquals(825, CalorieCalculator.dailyDeltaForRate(0.75f))
        assertEquals(1100, CalorieCalculator.dailyDeltaForRate(1.0f))
    }

    @Test
    fun calorieCalculator_moderateMaleHalfKgLoseHasNoSafetyWarnings() {
        // Male, 30y, 90kg, 178cm, moderate -> BMR = 900 + 1112.5 - 150 + 5 = 1867.5, TDEE ≈ 2895
        // Lose 0.5 kg/wk = -550 kcal (~19% of TDEE, 0.56% body weight), target ≈ 2345 >= 1500
        val res = CalorieCalculator.calculate(
            gender = "male",
            age = 30,
            weightKg = 90f,
            heightCm = 178f,
            activity = "moderate",
            goal = "lose",
            weeklyRateKg = 0.5f
        )
        assertEquals(-550, res.rawDailyDelta)
        assertEquals(-550, res.actualDailyDelta)
        assertEquals(res.tdee - 550, res.targetKcal)
        assertFalse(res.wasClampedToSafeMinimum)
        assertTrue("Expected no warnings for healthy 0.5kg/wk deficit", res.warnings.isEmpty())
        assertEquals(-0.5, res.expectedWeeklyChangeKg, 0.02)
    }

    @Test
    fun calorieCalculator_clampsMaleBelow1500AndRaisesDangerAlert() {
        // Male, 45y, 65kg, 168cm, sedentary -> BMR = 650 + 1050 - 225 + 5 = 1480, TDEE = 1776
        // Lose 1.0 kg/wk = -1100 -> raw target 676 < 1500 -> clamped to 1500 + DANGER alert + >1% BW + >25% TDEE
        val res = CalorieCalculator.calculate(
            gender = "male",
            age = 45,
            weightKg = 65f,
            heightCm = 168f,
            activity = "sedentary",
            goal = "lose",
            weeklyRateKg = 1.0f
        )
        assertEquals(1500, res.minSafeKcal)
        assertEquals(1500, res.targetKcal)
        assertTrue(res.wasClampedToSafeMinimum)
        assertTrue(res.warnings.any {
            it.code == CalorieCalculator.WarningCode.BELOW_SAFE_MINIMUM &&
                it.severity == CalorieCalculator.WarningSeverity.DANGER
        })
        assertTrue(res.warnings.any { it.code == CalorieCalculator.WarningCode.RATE_EXCEEDS_ONE_PERCENT_BODY_WEIGHT })
        assertTrue(res.warnings.any { it.code == CalorieCalculator.WarningCode.DEFICIT_EXCEEDS_25_PERCENT_TDEE })
    }

    @Test
    fun calorieCalculator_clampsFemaleBelow1200AndRaisesDangerAlert() {
        // Female, 35y, 55kg, 158cm, sedentary -> BMR = 550 + 987.5 - 175 - 161 = 1201.5, TDEE = 1442
        // Lose 0.5 kg/wk = -550 -> raw target 892 < 1200 -> clamped to 1200
        val res = CalorieCalculator.calculate(
            gender = "female",
            age = 35,
            weightKg = 55f,
            heightCm = 158f,
            activity = "sedentary",
            goal = "lose",
            weeklyRateKg = 0.5f
        )
        assertEquals(1200, res.minSafeKcal)
        assertEquals(1200, res.targetKcal)
        assertTrue(res.wasClampedToSafeMinimum)
        assertTrue(res.warnings.any { it.code == CalorieCalculator.WarningCode.BELOW_SAFE_MINIMUM })
    }

    @Test
    fun calorieCalculator_warnsWhenLoseRateExceedsOnePercentBodyWeight() {
        // 60kg female, active -> TDEE high enough not to hit 1200 floor, but 0.75 kg/wk > 0.60 kg (1%)
        val res = CalorieCalculator.calculate(
            gender = "female",
            age = 25,
            weightKg = 60f,
            heightCm = 165f,
            activity = "active",
            goal = "lose",
            weeklyRateKg = 0.75f
        )
        assertFalse(res.wasClampedToSafeMinimum)
        assertTrue(res.warnings.any { it.code == CalorieCalculator.WarningCode.RATE_EXCEEDS_ONE_PERCENT_BODY_WEIGHT })
    }

    @Test
    fun calorieCalculator_gainRecommendsUpToHalfKgAndWarnsAbove() {
        val leanGain = CalorieCalculator.calculate(
            gender = "male",
            age = 25,
            weightKg = 70f,
            heightCm = 175f,
            activity = "moderate",
            goal = "gain",
            weeklyRateKg = 0.5f
        )
        assertEquals(leanGain.tdee + 550, leanGain.targetKcal)
        assertTrue(leanGain.warnings.isEmpty())

        val aggressiveGain = CalorieCalculator.calculate(
            gender = "male",
            age = 25,
            weightKg = 70f,
            heightCm = 175f,
            activity = "moderate",
            goal = "gain",
            weeklyRateKg = 0.75f
        )
        assertEquals(aggressiveGain.tdee + 825, aggressiveGain.targetKcal)
        assertTrue(aggressiveGain.warnings.any {
            it.code == CalorieCalculator.WarningCode.GAIN_RATE_ABOVE_LEAN_RECOMMENDED
        })
    }

    @Test
    fun calorieCalculator_maintainProducesZeroDeltaAndNoWarnings() {
        val res = CalorieCalculator.calculate(
            gender = "male",
            age = 30,
            weightKg = 78f,
            heightCm = 172f,
            activity = "moderate",
            goal = "maintain",
            weeklyRateKg = 1.0f
        )
        assertEquals(0, res.rawDailyDelta)
        assertEquals(res.tdee, res.targetKcal)
        assertTrue(res.warnings.isEmpty())
    }

    @Test
    fun sugarCalculator_computesSmallAndLargeSpoonsAndTotalDrinkCalories() {
        assertEquals(0, SugarCalculator.sugarKcal(0, SugarCalculator.SugarSpoonSize.SMALL))
        assertEquals(20, SugarCalculator.sugarKcal(1, SugarCalculator.SugarSpoonSize.SMALL))
        assertEquals(40, SugarCalculator.sugarKcal(2, SugarCalculator.SugarSpoonSize.SMALL))
        assertEquals(120, SugarCalculator.sugarKcal(6, SugarCalculator.SugarSpoonSize.SMALL))
        // Clamped at MAX_SUGAR_SPOONS = 6
        assertEquals(120, SugarCalculator.sugarKcal(10, SugarCalculator.SugarSpoonSize.SMALL))
        assertEquals(0, SugarCalculator.sugarKcal(-2, SugarCalculator.SugarSpoonSize.SMALL))

        assertEquals(48, SugarCalculator.sugarKcal(1, SugarCalculator.SugarSpoonSize.LARGE))
        assertEquals(96, SugarCalculator.sugarKcal(2, SugarCalculator.SugarSpoonSize.LARGE))
        assertEquals(10, SugarCalculator.sugarGrams(2, SugarCalculator.SugarSpoonSize.SMALL))
        assertEquals(24, SugarCalculator.sugarGrams(2, SugarCalculator.SugarSpoonSize.LARGE))

        val tea = FoodItem(
            name = "شاي أحمر (بدون سكر)",
            emoji = "🫖",
            kcal100 = 1,
            protein100 = 0f,
            unitName = "كوباية",
            unitGrams = 200,
            mealsCsv = "breakfast",
            isSugarAdjustable = true
        )
        // 200g tea (2 kcal) + 2 small spoons (40 kcal) = 42 kcal
        assertEquals(42, SugarCalculator.totalDrinkKcal(tea, 200, 2, SugarCalculator.SugarSpoonSize.SMALL))
        assertEquals("شاي أحمر (بدون سكر)", SugarCalculator.formatDrinkLogName(tea.name, 0))
        assertEquals("شاي أحمر + معلقتين سكر", SugarCalculator.formatDrinkLogName(tea.name, 2))
        assertEquals(
            "شاي أحمر + معلقة كبيرة سكر",
            SugarCalculator.formatDrinkLogName(tea.name, 1, SugarCalculator.SugarSpoonSize.LARGE)
        )
    }

    @Test
    fun arabicTextUtils_normalizesHamzaTaaMarbutaAndDiacritics() {
        assertEquals(
            ArabicTextUtils.normalizeForSearch("أرز أبيض"),
            ArabicTextUtils.normalizeForSearch("ارز ابيض")
        )
        assertEquals(
            ArabicTextUtils.normalizeForSearch("طعمية مقلية"),
            ArabicTextUtils.normalizeForSearch("طعميه مقليه")
        )
        assertEquals(
            ArabicTextUtils.normalizeForSearch("شُوربَة عَدَس"),
            ArabicTextUtils.normalizeForSearch("شوربه عدس")
        )
        assertEquals(
            ArabicTextUtils.normalizeForSearch("إسكندراني"),
            ArabicTextUtils.normalizeForSearch("اسكندراني")
        )
    }
}
