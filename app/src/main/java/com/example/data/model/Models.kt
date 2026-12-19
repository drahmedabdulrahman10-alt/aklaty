package com.example.data.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.data.engine.CalorieCalculator
import java.net.URI
import java.util.Calendar
import kotlin.math.roundToInt

enum class MealType(val id: String, val arabicLabel: String, val emoji: String) {
    BREAKFAST("breakfast", "فطار", "☀️"),
    LUNCH("lunch", "غداء", "🍽️"),
    DINNER("dinner", "عشاء", "🌙"),
    SNACK("snack", "سناك", "🍎");

    companion object {
        fun fromId(raw: String?): MealType {
            val cleaned = raw?.trim()?.lowercase() ?: return LUNCH
            return entries.firstOrNull {
                it.id == cleaned || it.arabicLabel == raw.trim()
            } ?: when {
                cleaned.contains("فطار") || cleaned.contains("breakfast") -> BREAKFAST
                cleaned.contains("غداء") || cleaned.contains("غدا") || cleaned.contains("lunch") -> LUNCH
                cleaned.contains("عشاء") || cleaned.contains("عشا") || cleaned.contains("dinner") -> DINNER
                cleaned.contains("سناك") || cleaned.contains("snack") -> SNACK
                else -> defaultForCurrentHour()
            }
        }

        fun defaultForCurrentHour(): MealType {
            val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            return when (hour) {
                in 5..11 -> BREAKFAST
                in 12..17 -> LUNCH
                in 18..23 -> DINNER
                else -> SNACK
            }
        }
    }
}

enum class AiProviderType(val id: String, val arabicLabel: String) {
    GEMINI("gemini", "Gemini"),
    OPENAI_COMPATIBLE("openai_compatible", "OpenAI-compatible (مخصص)");

    companion object {
        fun fromId(raw: String?): AiProviderType {
            val cleaned = raw?.trim()?.lowercase()
            return entries.firstOrNull { it.id == cleaned } ?: GEMINI
        }
    }
}

@Entity(tableName = "foods")
data class FoodItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val emoji: String,
    val kcal100: Int,
    val protein100: Float,
    val unitName: String,
    val unitGrams: Int,
    val mealsCsv: String,
    val isFavorite: Boolean = false,
    val usageCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0")
    val isSugarAdjustable: Boolean = false
) {
    val mealTypes: Set<MealType>
        get() = mealsCsv.split(",")
            .mapNotNull { token -> MealType.entries.firstOrNull { it.id == token.trim() } }
            .toSet()
            .ifEmpty { setOf(MealType.LUNCH) }

    fun kcalForGrams(grams: Int): Int = ((grams.coerceAtLeast(0) / 100.0) * kcal100).roundToInt()

    fun proteinForGrams(grams: Int): Float =
        ((((grams.coerceAtLeast(0) / 100.0) * protein100) * 10.0).roundToInt() / 10.0).toFloat()

    fun unitKcal(): Int = kcalForGrams(unitGrams)
}

@Entity(tableName = "daily_logs")
data class DailyLogEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val date: String,
    val foodId: Long? = null,
    val foodName: String,
    val emoji: String,
    val mealType: String,
    val grams: Int,
    val unitName: String,
    val unitGrams: Int,
    val kcal: Int,
    val protein: Float,
    val isEstimated: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
) {
    val meal: MealType get() = MealType.fromId(mealType)

    fun householdPortionLabel(): String {
        if (unitGrams <= 0 || unitName.isBlank()) return "$grams جم"
        val ratio = grams.toDouble() / unitGrams.toDouble()
        val nice = when {
            ratio in 0.42..0.58 -> "نص $unitName"
            ratio in 0.92..1.08 -> "1 $unitName"
            ratio in 1.42..1.58 -> "1.5 $unitName"
            ratio in 1.92..2.08 -> "2 $unitName"
            ratio in 2.42..2.58 -> "2.5 $unitName"
            ratio in 2.92..3.08 -> "3 $unitName"
            else -> {
                val rounded = ((ratio * 10.0).roundToInt() / 10.0)
                if (rounded == rounded.toInt().toDouble()) "${rounded.toInt()} $unitName"
                else "$rounded $unitName"
            }
        }
        return "$grams جم • $nice"
    }
}

@Entity(tableName = "daily_water")
data class DailyWaterEntry(
    @PrimaryKey val date: String,
    val cups: Int = 0
)

data class UserSettings(
    val dailyCalorieGoal: Int = 1800,
    val dailyProteinGoal: Int = 90,
    val bigVisualMode: Boolean = false,
    val showProtein: Boolean = true,
    val showWater: Boolean = true,
    val aiProvider: AiProviderType = AiProviderType.GEMINI,
    val geminiApiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val customAiBaseUrl: String = "",
    val customAiApiKey: String = "",
    val customAiModel: String = DEFAULT_CUSTOM_MODEL,
    val calcGender: String = "male",
    val calcAge: Int = 30,
    val calcWeightKg: Float = 78f,
    val calcHeightCm: Float = 172f,
    val calcActivity: String = "moderate",
    val calcGoal: String = "lose",
    val calcWeeklyRateKg: Float = CalorieCalculator.DEFAULT_WEEKLY_RATE_KG
) {
    val hasGeminiKey: Boolean get() = geminiApiKey.trim().isNotEmpty()

    val hasCustomAiConfig: Boolean
        get() = customAiApiKey.trim().isNotEmpty() &&
            isValidCustomBaseUrl(customAiBaseUrl) &&
            isValidCustomModel(customAiModel)

    val hasActiveAiConfig: Boolean
        get() = when (aiProvider) {
            AiProviderType.GEMINI -> hasGeminiKey
            AiProviderType.OPENAI_COMPATIBLE -> hasCustomAiConfig
        }

    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-3.8-flash"
        private val GEMINI_MODEL_REGEX = Regex("^[a-zA-Z0-9._-]{3,64}$")
        private val CUSTOM_MODEL_REGEX = Regex("^[a-zA-Z0-9._:/-]{2,128}$")
        private val LOCAL_HTTP_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2")
        const val DEFAULT_CUSTOM_MODEL = "auto"
        /** FreeLLMAPI router aliases: the router itself picks a model and fails over on quota. */
        val CUSTOM_MODEL_PRESETS: List<String> = listOf("auto", "auto:fast", "auto:smart", "auto:reliable")

        /**
         * Plain HTTP is only allowed to the phone itself or to a private LAN address
         * (e.g. a FreeLLMAPI router running on the user's PC at http://192.168.1.5:3001/v1).
         */
        fun isLocalOrPrivateHost(host: String): Boolean {
            val h = host.lowercase().trim('[', ']')
            if (h in LOCAL_HTTP_HOSTS || h.endsWith(".local")) return true
            val parts = h.split('.')
            if (parts.size != 4) return false
            val o = parts.map { it.toIntOrNull() ?: return false }
            if (o.any { it !in 0..255 }) return false
            return o[0] == 10 || o[0] == 127 ||
                (o[0] == 192 && o[1] == 168) ||
                (o[0] == 172 && o[1] in 16..31)
        }

        fun isValidGeminiModel(model: String): Boolean {
            val trimmed = model.trim()
            return GEMINI_MODEL_REGEX.matches(trimmed) && !trimmed.contains("..")
        }

        fun sanitizeGeminiModel(model: String): String {
            val trimmed = model.trim()
            return if (isValidGeminiModel(trimmed)) trimmed else DEFAULT_GEMINI_MODEL
        }

        fun isValidCustomModel(model: String): Boolean {
            val trimmed = model.trim()
            return CUSTOM_MODEL_REGEX.matches(trimmed) && !trimmed.contains("..")
        }

        fun normalizeCustomBaseUrl(url: String): String {
            var cleaned = url.trim().trimEnd('/')
            if (cleaned.endsWith("/chat/completions", ignoreCase = true)) {
                cleaned = cleaned.dropLast("/chat/completions".length).trimEnd('/')
            }
            return cleaned
        }

        /**
         * Validates a custom OpenAI-compatible base URL:
         * - Requires valid syntax with a non-empty host and no whitespace, credentials, query, or fragment.
         * - Requires HTTPS, except allows HTTP for the device itself and private LAN addresses.
         */
        fun isValidCustomBaseUrl(url: String): Boolean {
            val normalized = normalizeCustomBaseUrl(url)
            if (normalized.isEmpty() || normalized.length > 512) return false
            if (normalized.any { it.isWhitespace() || it.code < 32 }) return false
            val uri = runCatching { URI(normalized) }.getOrNull() ?: return false
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase()?.takeIf { it.isNotBlank() } ?: return false
            if (uri.userInfo != null || uri.query != null || uri.fragment != null) return false
            return when (scheme) {
                "https" -> host.contains('.') || host in LOCAL_HTTP_HOSTS
                "http" -> isLocalOrPrivateHost(host)
                else -> false
            }
        }
    }
}

data class AiAutoFillResult(
    val kcal100: Int,
    val protein100: Float,
    val unitName: String,
    val unitGrams: Int,
    val meals: Set<MealType>,
    val emoji: String
)

data class AiDetectedFoodItem(
    val tempId: String,
    val name: String,
    val matchedFoodId: Long? = null,
    val emoji: String = "🍽️",
    val grams: Int,
    val kcal: Int,
    val protein: Float,
    val unitName: String = "حصة",
    val unitGrams: Int = 100,
    val meal: MealType = MealType.defaultForCurrentHour(),
    val isEstimated: Boolean = false,
    val baseKcalPer100: Double = if (grams > 0) (kcal * 100.0) / grams.toDouble() else 0.0,
    val baseProteinPer100: Double = if (grams > 0) (protein * 100.0) / grams.toDouble() else 0.0,
    val saveToMyFoods: Boolean = false
) {
    fun withAdjustedGrams(newGrams: Int): AiDetectedFoodItem {
        val safeGrams = newGrams.coerceIn(10, 1500)
        if (baseKcalPer100 <= 0.0 && baseProteinPer100 <= 0.0) return copy(grams = safeGrams)
        return copy(
            grams = safeGrams,
            kcal = ((baseKcalPer100 * safeGrams) / 100.0).roundToInt().coerceAtLeast(1),
            protein = ((((baseProteinPer100 * safeGrams) / 100.0) * 10.0).roundToInt() / 10.0).toFloat()
        )
    }

    fun toNewFoodItem(): FoodItem {
        val safeKcal100 = baseKcalPer100.roundToInt().coerceIn(0, 950)
        val safeProtein100 = ((baseProteinPer100 * 10.0).roundToInt() / 10.0).toFloat().coerceIn(0f, 100f)
        return FoodItem(
            name = name.trim(),
            emoji = emoji.ifBlank { "🍽️" },
            kcal100 = safeKcal100,
            protein100 = safeProtein100,
            unitName = unitName.trim().ifEmpty { "حصة" },
            unitGrams = unitGrams.coerceIn(5, 2000),
            mealsCsv = meal.id,
            isFavorite = false,
            usageCount = 1
        )
    }
}

data class SuggestionPortion(
    val food: FoodItem,
    val grams: Int,
    val portionLabel: String,
    val kcal: Int,
    val protein: Float
)

data class MealSuggestion(
    val id: String,
    val title: String,
    val subtitle: String,
    val isCombo: Boolean,
    val mealType: MealType,
    val items: List<SuggestionPortion>,
    val totalKcal: Int,
    val totalProtein: Float
)

data class AiMealIdea(
    val id: String,
    val title: String,
    val prepTip: String,
    val mealType: MealType,
    val totalKcal: Int,
    val totalProtein: Float,
    val items: List<AiDetectedFoodItem>
)

object FoodCatalogDefaults {
    val FOOD_EMOJIS: List<String> = listOf(
        "🥣", "🫘", "🥚", "🍗", "🍚", "🫓",
        "🧀", "🥛", "🍌", "🥗", "🍲", "🥩",
        "🐟", "🍅", "🥒", "🍎", "🍊", "🥑",
        "🥜", "🍞", "🍝", "🥙", "🫖", "☕"
    )

    val GEMINI_MODEL_PRESETS: List<String> = listOf(
        "gemini-3.8-flash",
        // gemini-2.5-flash was removed: Google returns 404 "no longer available to new users".
        "gemini-3.5-flash-lite"
    )

    fun starterEgyptianFoods(): List<FoodItem> = EgyptianFoodCatalog.allFoods()
}
