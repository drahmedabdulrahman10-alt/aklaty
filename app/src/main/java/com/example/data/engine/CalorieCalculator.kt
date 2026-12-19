package com.example.data.engine

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure Mifflin-St Jeor calorie & protein calculator with weekly weight-change rate
 * and evidence-based medical safety guardrails.
 */
object CalorieCalculator {

    const val MIN_AGE = 14
    const val MAX_AGE = 100
    const val MIN_WEIGHT_KG = 30f
    const val MAX_WEIGHT_KG = 250f
    const val MIN_HEIGHT_CM = 120f
    const val MAX_HEIGHT_CM = 230f

    const val MIN_SAFE_KCAL_MALE = 1500
    const val MIN_SAFE_KCAL_FEMALE = 1200
    const val MAX_TARGET_KCAL = 4500

    const val KCAL_PER_KG_BODY_WEIGHT = 7700.0
    const val DEFAULT_WEEKLY_RATE_KG = 0.5f

    /** Supported weekly change rates in kg/week. */
    val SUPPORTED_WEEKLY_RATES_KG: List<Float> = listOf(0.25f, 0.5f, 0.75f, 1.0f)

    enum class WarningSeverity {
        CAUTION,
        DANGER
    }

    enum class WarningCode {
        BELOW_SAFE_MINIMUM,
        RATE_EXCEEDS_ONE_PERCENT_BODY_WEIGHT,
        DEFICIT_EXCEEDS_25_PERCENT_TDEE,
        GAIN_RATE_ABOVE_LEAN_RECOMMENDED
    }

    data class CalculatorWarning(
        val severity: WarningSeverity,
        val code: WarningCode,
        val messageAr: String
    )

    data class CalculationResult(
        val bmr: Int,
        val tdee: Int,
        val rawDailyDelta: Int,
        val actualDailyDelta: Int,
        val targetKcal: Int,
        val targetProtein: Int,
        val minSafeKcal: Int,
        val wasClampedToSafeMinimum: Boolean,
        val expectedWeeklyChangeKg: Double,
        val warnings: List<CalculatorWarning>,
        val ageOutOfRange: Boolean,
        val weightOutOfRange: Boolean,
        val heightOutOfRange: Boolean
    )

    fun sanitizeWeeklyRate(rate: Float): Float {
        if (!rate.isFinite()) return DEFAULT_WEEKLY_RATE_KG
        return SUPPORTED_WEEKLY_RATES_KG.minByOrNull { abs(it - rate) } ?: DEFAULT_WEEKLY_RATE_KG
    }

    /** Daily kcal change for a given weekly rate in kg (rate * 7700 / 7). */
    fun dailyDeltaForRate(weeklyRateKg: Float): Int {
        val safeRate = sanitizeWeeklyRate(weeklyRateKg)
        return ((safeRate.toDouble() * KCAL_PER_KG_BODY_WEIGHT) / 7.0).roundToInt()
    }

    fun rateArabicLabel(weeklyRateKg: Float): String = when (sanitizeWeeklyRate(weeklyRateKg)) {
        0.25f -> "ربع كيلو"
        0.5f -> "نص كيلو"
        0.75f -> "٣ أرباع كيلو"
        else -> "كيلو"
    }

    fun calculate(
        gender: String,
        age: Int?,
        weightKg: Float?,
        heightCm: Float?,
        activity: String,
        goal: String,
        weeklyRateKg: Float = DEFAULT_WEEKLY_RATE_KG
    ): CalculationResult {
        val ageOut = age != null && age !in MIN_AGE..MAX_AGE
        val weightOut = weightKg != null && (weightKg < MIN_WEIGHT_KG || weightKg > MAX_WEIGHT_KG)
        val heightOut = heightCm != null && (heightCm < MIN_HEIGHT_CM || heightCm > MAX_HEIGHT_CM)

        val safeAge = (age ?: 30).coerceIn(MIN_AGE, MAX_AGE)
        val safeWeight = (weightKg ?: 75f).coerceIn(MIN_WEIGHT_KG, MAX_WEIGHT_KG)
        val safeHeight = (heightCm ?: 170f).coerceIn(MIN_HEIGHT_CM, MAX_HEIGHT_CM)
        val isFemale = gender == "female"

        val bmrFloat = if (isFemale) {
            (10f * safeWeight) + (6.25f * safeHeight) - (5f * safeAge) - 161f
        } else {
            (10f * safeWeight) + (6.25f * safeHeight) - (5f * safeAge) + 5f
        }
        val bmr = bmrFloat.roundToInt()

        val activityMultiplier = when (activity) {
            "sedentary" -> 1.2f
            "light" -> 1.375f
            "active" -> 1.725f
            else -> 1.55f
        }
        val tdee = (bmrFloat * activityMultiplier).roundToInt()
        val minSafeKcal = if (isFemale) MIN_SAFE_KCAL_FEMALE else MIN_SAFE_KCAL_MALE

        val safeRate = sanitizeWeeklyRate(weeklyRateKg)
        val deltaMag = dailyDeltaForRate(safeRate)

        val rawDailyDelta = when (goal) {
            "lose" -> -deltaMag
            "gain" -> deltaMag
            else -> 0
        }
        val rawTarget = tdee + rawDailyDelta

        val warnings = mutableListOf<CalculatorWarning>()
        var wasClamped = false

        val targetKcal = when (goal) {
            "lose" -> {
                if (rawTarget < minSafeKcal) {
                    wasClamped = true
                    warnings.add(
                        CalculatorWarning(
                            severity = WarningSeverity.DANGER,
                            code = WarningCode.BELOW_SAFE_MINIMUM,
                            messageAr = "المعدل ده هينزّل سعراتك تحت الحد الأدنى الآمن ($minSafeKcal سعر). ثبّتنا الهدف المقترح على $minSafeKcal سعر عشان سلامتك — المعدل المختار غير آمن حالياً، جرّب معدل أهدى أو استشير دكتور تغذية."
                        )
                    )
                    minSafeKcal
                } else {
                    rawTarget.coerceAtMost(MAX_TARGET_KCAL)
                }
            }
            "gain" -> rawTarget.coerceIn(minSafeKcal, MAX_TARGET_KCAL)
            else -> tdee.coerceIn(minSafeKcal, MAX_TARGET_KCAL)
        }

        if (goal == "lose") {
            val onePercentWeight = safeWeight * 0.01f
            if (safeRate > onePercentWeight + 0.001f) {
                val maxRecStr = String.format(java.util.Locale.US, "%.2f", onePercentWeight)
                warnings.add(
                    CalculatorWarning(
                        severity = WarningSeverity.CAUTION,
                        code = WarningCode.RATE_EXCEEDS_ONE_PERCENT_BODY_WEIGHT,
                        messageAr = "المعدل المختار (${rateArabicLabel(safeRate)}/أسبوع) أعلى من 1% من وزنك الحالي (الحد الموصى به لوزنك حوالي $maxRecStr كجم في الأسبوع). الأفضل نزول 0.5%–1% أسبوعياً للحفاظ على العضلات."
                    )
                )
            }
            val deficitRatio = if (tdee > 0) deltaMag.toDouble() / tdee.toDouble() else 0.0
            if (deficitRatio > 0.25) {
                val pct = (deficitRatio * 100.0).roundToInt()
                warnings.add(
                    CalculatorWarning(
                        severity = WarningSeverity.CAUTION,
                        code = WarningCode.DEFICIT_EXCEEDS_25_PERCENT_TDEE,
                        messageAr = "العجز اليومي ($deltaMag سعر ≈ $pct% من سعرات ثباتك) أكبر من 25% — ده ممكن يسبب إرهاق وجوع شديد. معدل نص كيلو في الأسبوع (أو أقل) أنسب للاستمرار."
                    )
                )
            }
        } else if (goal == "gain" && safeRate > 0.5f) {
            warnings.add(
                CalculatorWarning(
                    severity = WarningSeverity.CAUTION,
                    code = WarningCode.GAIN_RATE_ABOVE_LEAN_RECOMMENDED,
                    messageAr = "لزيادة وزن صحية (عضلات أكتر ودهون أقل)، يُنصح بمعدل ربع أو نص كيلو في الأسبوع. المعدلات الأعلى غالباً بتزود دهون أكتر."
                )
            )
        }

        val actualDailyDelta = targetKcal - tdee
        val expectedWeeklyChangeKg = ((actualDailyDelta * 7.0) / KCAL_PER_KG_BODY_WEIGHT)
            .let { (it * 100.0).roundToInt() / 100.0 }
        val targetProtein = (safeWeight * 1.6f).roundToInt().coerceIn(45, 240)

        return CalculationResult(
            bmr = bmr,
            tdee = tdee,
            rawDailyDelta = rawDailyDelta,
            actualDailyDelta = actualDailyDelta,
            targetKcal = targetKcal,
            targetProtein = targetProtein,
            minSafeKcal = minSafeKcal,
            wasClampedToSafeMinimum = wasClamped,
            expectedWeeklyChangeKg = expectedWeeklyChangeKg,
            warnings = warnings,
            ageOutOfRange = ageOut,
            weightOutOfRange = weightOut,
            heightOutOfRange = heightOut
        )
    }
}
