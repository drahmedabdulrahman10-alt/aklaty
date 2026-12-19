package com.example.data.ai

import com.example.data.model.AiAutoFillResult
import com.example.data.model.AiDetectedFoodItem
import com.example.data.model.AiMealIdea
import com.example.data.model.AiProviderType
import com.example.data.model.FoodCatalogDefaults
import com.example.data.model.FoodItem
import com.example.data.model.MealType
import com.example.data.model.UserSettings
import org.json.JSONArray
import java.util.UUID
import kotlin.math.roundToInt

sealed class ApiTestState {
    data object Idle : ApiTestState()
    data object Testing : ApiTestState()
    data class Success(val message: String) : ApiTestState()
    data class Error(val message: String) : ApiTestState()
}

/**
 * High-level AI nutrition assistant service that routes every AI feature
 * (auto-fill food, voice/text meal log, photo meal analysis, AI meal coach, connectivity test)
 * through the unified [AiProvider] interface (Gemini or custom OpenAI-compatible).
 */
class GeminiRestService(
    private val providerFactory: (UserSettings) -> AiProvider = { defaultProviderFor(it) }
) {

    suspend fun testApiKey(apiKey: String, model: String): Result<String> {
        return GeminiAiProvider(apiKey = apiKey, model = model).testConnection()
    }

    suspend fun testCustomApiConfig(baseUrl: String, apiKey: String, model: String): Result<String> {
        return OpenAiCompatibleProvider(
            baseUrl = baseUrl,
            apiKey = apiKey,
            model = model
        ).testConnection()
    }

    suspend fun autoFillFood(
        settings: UserSettings,
        foodName: String
    ): Result<AiAutoFillResult> = autoFillFood(providerFactory(settings), foodName)

    suspend fun autoFillFood(
        apiKey: String,
        model: String,
        foodName: String
    ): Result<AiAutoFillResult> = autoFillFood(GeminiAiProvider(apiKey, model), foodName)

    suspend fun autoFillFood(
        provider: AiProvider,
        foodName: String
    ): Result<AiAutoFillResult> {
        val allowedEmojis = FoodCatalogDefaults.FOOD_EMOJIS.joinToString(" ")
        val prompt = """
            أنت خبير تغذية مصري. احسب القيم الغذائية التقريبية الواقعية للأكلة التالية: "$foodName".
            ارجع JSON فقط بهذا الشكل الدقيق بدون أي شرح إضافي:
            {
              "kcal100": رقم صحيح للسعرات لكل 100 جرام,
              "protein100": رقم عشري لجرامات البروتين لكل 100 جرام,
              "unitName": "اسم وحدة منزلية مصرية مناسبة مثل طبق أو رغيف أو قطعة أو كوب أو معلقة أو صباع",
              "unitGrams": رقم صحيح لوزن الوحدة الواحدة بالجرام,
              "meals": ["breakfast" أو "lunch" أو "dinner" أو "snack"],
              "emoji": "اختار إيموجي واحد فقط من القائمة دي: $allowedEmojis"
            }
        """.trimIndent()

        val request = AiRequest(
            prompt = prompt,
            jsonMode = true,
            maxOutputTokens = 512,
            temperature = 0.25
        )
        return provider.generateText(request).mapCatching { text ->
            val obj = AiHttpSupport.extractJsonObject(text)
            val kcal100 = obj.optInt("kcal100", 150).coerceIn(0, 950)
            val protein100 = obj.optDouble("protein100", 5.0).toFloat().coerceIn(0f, 100f)
            val unitName = obj.optString("unitName", "طبق").trim().ifEmpty { "طبق" }
            val unitGrams = obj.optInt("unitGrams", 150).coerceIn(5, 1000)
            val mealsArr = obj.optJSONArray("meals")
            val parsedMeals = buildSet {
                if (mealsArr != null) {
                    for (i in 0 until mealsArr.length()) {
                        add(MealType.fromId(mealsArr.optString(i)))
                    }
                }
            }.ifEmpty { setOf(MealType.LUNCH) }
            val rawEmoji = obj.optString("emoji", "🍽️").trim()
            val emoji = if (rawEmoji in FoodCatalogDefaults.FOOD_EMOJIS) rawEmoji else "🍽️"
            AiAutoFillResult(
                kcal100 = kcal100,
                protein100 = (protein100 * 10f).roundToInt() / 10f,
                unitName = unitName,
                unitGrams = unitGrams,
                meals = parsedMeals,
                emoji = emoji
            )
        }
    }

    suspend fun parseVoiceOrTextMeal(
        settings: UserSettings,
        audioBase64: String? = null,
        audioMimeType: String = "audio/mp4",
        textDescription: String? = null,
        savedFoods: List<FoodItem>
    ): Result<List<AiDetectedFoodItem>> = parseVoiceOrTextMeal(
        provider = providerFactory(settings),
        audioBase64 = audioBase64,
        audioMimeType = audioMimeType,
        textDescription = textDescription,
        savedFoods = savedFoods
    )

    suspend fun parseVoiceOrTextMeal(
        provider: AiProvider,
        audioBase64: String? = null,
        audioMimeType: String = "audio/mp4",
        textDescription: String? = null,
        savedFoods: List<FoodItem>
    ): Result<List<AiDetectedFoodItem>> {
        val catalogSummary = buildCompactCatalogSummary(savedFoods)

        val instruction = buildString {
            append(
                """
                أنت مساعد تغذية مصري ذكي لتطبيق أكلتي.
                استمع للتسجيل الصوتي (أو اقرأ النص بالعامية المصرية) واستخرج كل الأكلات اللي المستخدم قال إنه أكلها.
                قائمة أهم أكلات المستخدم المحفوظة بصيغة (id|name|kcal100|protein100|unit=grams|emoji):
                $catalogSummary

                لو الأكلة تطابق أكلة محفوظة في القائمة استخدم نفس matchedFoodId واحسب السعرات والبروتين بدقة من قيمها. لو أكلة جديدة، خلي matchedFoodId = null وقدّر القيم بدقة للمطبخ المصري.
                ارجع JSON فقط بهذا الشكل:
                {
                  "items": [
                    {
                      "name": "اسم الأكلة بالعربي",
                      "matchedFoodId": رقم أو null,
                      "emoji": "إيموجي واحد مناسب",
                      "grams": رقم صحيح بالجرام,
                      "kcal": رقم صحيح للسعرات للكمية دي,
                      "protein": رقم عشري للبروتين بالجرام للكمية دي,
                      "unitName": "طبق/رغيف/بيضة/قطعة/كوب",
                      "unitGrams": رقم صحيح لوزن الوحدة,
                      "meal": "breakfast" أو "lunch" أو "dinner" أو "snack"
                    }
                  ]
                }
                """.trimIndent()
            )
            if (!textDescription.isNullOrBlank()) {
                append("\n\nكلام المستخدم: ")
                append(textDescription.trim())
            }
        }

        val request = AiRequest(
            prompt = instruction,
            audio = audioBase64?.takeIf { it.isNotBlank() }?.let { AiMediaInput(audioMimeType, it) },
            jsonMode = true,
            maxOutputTokens = 1024,
            temperature = 0.3
        )
        return provider.generateText(request).mapCatching { text ->
            parseDetectedItems(text, savedFoods, isEstimated = false)
        }
    }

    suspend fun analyzeMealPhoto(
        settings: UserSettings,
        jpegBase64: String,
        savedFoods: List<FoodItem>
    ): Result<List<AiDetectedFoodItem>> = analyzeMealPhoto(
        provider = providerFactory(settings),
        jpegBase64 = jpegBase64,
        savedFoods = savedFoods
    )

    suspend fun analyzeMealPhoto(
        provider: AiProvider,
        jpegBase64: String,
        savedFoods: List<FoodItem>
    ): Result<List<AiDetectedFoodItem>> {
        val catalogSummary = buildCompactCatalogSummary(savedFoods)

        val instruction = """
            أنت خبير تغذية مصري. حلّل صورة الطبق دي وقدّر كل صنف أكل ظاهر في الصورة بواقعية بالعامية المصرية.
            قائمة أهم أكلات المستخدم المحفوظة بصيغة (id|name|kcal100|protein100|unit=grams|emoji):
            $catalogSummary

            ارجع JSON فقط بهذا الشكل:
            {
              "items": [
                {
                  "name": "اسم الأكلة بالعربي المصري",
                  "matchedFoodId": رقم أو null,
                  "emoji": "إيموجي مناسب",
                  "grams": رقم صحيح تقديري بالجرام,
                  "kcal": رقم صحيح تقديري للسعرات,
                  "protein": رقم عشري تقديري للبروتين,
                  "unitName": "طبق/قطعة/رغيف/كوب",
                  "unitGrams": رقم صحيح لوزن الوحدة,
                  "meal": "breakfast" أو "lunch" أو "dinner" أو "snack"
                }
              ]
            }
        """.trimIndent()

        val request = AiRequest(
            prompt = instruction,
            image = AiMediaInput("image/jpeg", jpegBase64),
            jsonMode = true,
            maxOutputTokens = 1024,
            temperature = 0.3
        )
        return provider.generateText(request).mapCatching { text ->
            parseDetectedItems(text, savedFoods, isEstimated = true)
        }
    }

    suspend fun suggestMealsWithAi(
        settings: UserSettings,
        remainingKcal: Int,
        remainingProtein: Int,
        mealFilter: MealType?,
        savedFoods: List<FoodItem>
    ): Result<List<AiMealIdea>> = suggestMealsWithAi(
        provider = providerFactory(settings),
        remainingKcal = remainingKcal,
        remainingProtein = remainingProtein,
        mealFilter = mealFilter,
        savedFoods = savedFoods
    )

    suspend fun suggestMealsWithAi(
        provider: AiProvider,
        remainingKcal: Int,
        remainingProtein: Int,
        mealFilter: MealType?,
        savedFoods: List<FoodItem>
    ): Result<List<AiMealIdea>> {
        val catalogSummary = buildCompactCatalogSummary(savedFoods)
        val mealText = mealFilter?.arabicLabel ?: "أي وجبة مناسبة دلوقتي"

        val prompt = """
            أنت كوتش تغذية مصري ودود. اقترح فكرتين عمليتين بالعامية المصرية لوجبة "$mealText".
            السعرات المتبقية اليوم: $remainingKcal سعر حراري.
            البروتين المتبقي اليوم: $remainingProtein جرام.
            يفضل تستخدم أكلات من أهم أكلات المستخدم المحفوظة بصيغة (id|name|kcal100|protein100|unit=grams|emoji):
            $catalogSummary

            ارجع JSON فقط بهذا الشكل الدقيق (فكرتين فقط):
            {
              "ideas": [
                {
                  "title": "عنوان جذاب ومختصر للوجبة بالمصري",
                  "prepTip": "نصيحة تحضير سريعة وودودة بالعامية المصرية في سطرين بالكتير",
                  "meal": "breakfast" أو "lunch" أو "dinner" أو "snack",
                  "items": [
                    {
                      "name": "اسم الصنف",
                      "matchedFoodId": رقم أو null,
                      "emoji": "إيموجي",
                      "grams": رقم صحيح,
                      "kcal": رقم صحيح,
                      "protein": رقم عشري,
                      "unitName": "طبق/رغيف/بيضة/قطعة",
                      "unitGrams": رقم صحيح
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val request = AiRequest(
            prompt = prompt,
            jsonMode = true,
            maxOutputTokens = 1536,
            temperature = 0.4
        )
        return provider.generateText(request).mapCatching { text ->
            val root = AiHttpSupport.extractJsonObject(text)
            val ideasArr = root.optJSONArray("ideas") ?: JSONArray()
            val foodsById = savedFoods.associateBy { it.id }

            buildList {
                for (i in 0 until ideasArr.length()) {
                    val obj = ideasArr.optJSONObject(i) ?: continue
                    val meal = mealFilter ?: MealType.fromId(obj.optString("meal"))
                    val itemsArr = obj.optJSONArray("items") ?: JSONArray()
                    val parsedItems = buildList {
                        for (j in 0 until itemsArr.length()) {
                            val itemObj = itemsArr.optJSONObject(j) ?: continue
                            val matchedId = if (itemObj.has("matchedFoodId") && !itemObj.isNull("matchedFoodId")) {
                                itemObj.optLong("matchedFoodId").takeIf { it > 0L && foodsById.containsKey(it) }
                            } else null
                            val matched = matchedId?.let { foodsById[it] }
                            val grams = itemObj.optInt("grams", matched?.unitGrams ?: 100).coerceIn(10, 600)
                            val kcal = matched?.kcalForGrams(grams)
                                ?: itemObj.optInt("kcal", 120).coerceIn(1, 1500)
                            val protein = matched?.proteinForGrams(grams)
                                ?: itemObj.optDouble("protein", 5.0).toFloat().coerceIn(0f, 150f)

                            add(
                                AiDetectedFoodItem(
                                    tempId = UUID.randomUUID().toString(),
                                    name = itemObj.optString("name").ifBlank { matched?.name ?: "صنف" },
                                    matchedFoodId = matchedId,
                                    emoji = matched?.emoji ?: itemObj.optString("emoji", "🍽️").ifBlank { "🍽️" },
                                    grams = grams,
                                    kcal = kcal,
                                    protein = (protein * 10f).roundToInt() / 10f,
                                    unitName = matched?.unitName ?: itemObj.optString("unitName", "حصة").ifBlank { "حصة" },
                                    unitGrams = matched?.unitGrams ?: itemObj.optInt("unitGrams", grams).coerceAtLeast(10),
                                    meal = meal,
                                    isEstimated = matched == null,
                                    baseKcalPer100 = matched?.kcal100?.toDouble() ?: ((kcal * 100.0) / grams.toDouble()),
                                    baseProteinPer100 = matched?.protein100?.toDouble() ?: ((protein * 100.0) / grams.toDouble())
                                )
                            )
                        }
                    }

                    if (parsedItems.isNotEmpty()) {
                        add(
                            AiMealIdea(
                                id = "ai_${i}_${System.currentTimeMillis()}",
                                title = obj.optString("title", "وجبة مقترحة").ifBlank { "وجبة مقترحة" },
                                prepTip = obj.optString("prepTip", "").trim(),
                                mealType = meal,
                                totalKcal = parsedItems.sumOf { it.kcal },
                                totalProtein = (parsedItems.sumOf { it.protein.toDouble() } * 10.0).roundToInt() / 10f,
                                items = parsedItems
                            )
                        )
                    }
                }
            }.also {
                if (it.isEmpty()) throw IllegalStateException("الذكاء الاصطناعي مرجعش اقتراحات، جرب تاني")
            }
        }
    }

    private fun parseDetectedItems(
        rawText: String,
        savedFoods: List<FoodItem>,
        isEstimated: Boolean
    ): List<AiDetectedFoodItem> {
        val root = AiHttpSupport.extractJsonObject(rawText)
        val itemsArr = root.optJSONArray("items") ?: JSONArray()
        val foodsById = savedFoods.associateBy { it.id }

        val list = buildList {
            for (i in 0 until itemsArr.length()) {
                val obj = itemsArr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isEmpty()) continue

                val matchedId = if (obj.has("matchedFoodId") && !obj.isNull("matchedFoodId")) {
                    obj.optLong("matchedFoodId").takeIf { it > 0L && foodsById.containsKey(it) }
                } else null
                val matched = matchedId?.let { foodsById[it] }
                val grams = obj.optInt("grams", matched?.unitGrams ?: 100).coerceIn(5, 1500)
                val kcal = if (matched != null) {
                    matched.kcalForGrams(grams)
                } else {
                    obj.optInt("kcal", 120).coerceIn(1, 2500)
                }
                val protein = if (matched != null) {
                    matched.proteinForGrams(grams)
                } else {
                    (obj.optDouble("protein", 4.0).toFloat().coerceIn(0f, 200f) * 10f).roundToInt() / 10f
                }

                add(
                    AiDetectedFoodItem(
                        tempId = UUID.randomUUID().toString(),
                        name = matched?.name ?: name,
                        matchedFoodId = matchedId,
                        emoji = matched?.emoji ?: obj.optString("emoji", "🍽️").ifBlank { "🍽️" },
                        grams = grams,
                        kcal = kcal,
                        protein = protein,
                        unitName = matched?.unitName ?: obj.optString("unitName", "حصة").ifBlank { "حصة" },
                        unitGrams = matched?.unitGrams ?: obj.optInt("unitGrams", grams).coerceAtLeast(10),
                        meal = MealType.fromId(obj.optString("meal")),
                        isEstimated = isEstimated || matched == null,
                        baseKcalPer100 = matched?.kcal100?.toDouble() ?: ((kcal * 100.0) / grams.toDouble()),
                        baseProteinPer100 = matched?.protein100?.toDouble() ?: ((protein * 100.0) / grams.toDouble())
                    )
                )
            }
        }

        if (list.isEmpty()) {
            throw IllegalStateException("مقدرتش أتعرف على أكلات واضحة — جرب تاني بصوت أو صورة أوضح")
        }
        return list
    }

    companion object {
        const val MAX_PROMPT_CATALOG_ITEMS = 40

        fun defaultProviderFor(settings: UserSettings): AiProvider = when (settings.aiProvider) {
            AiProviderType.GEMINI -> GeminiAiProvider(
                apiKey = settings.geminiApiKey,
                model = settings.geminiModel
            )
            AiProviderType.OPENAI_COMPATIBLE -> OpenAiCompatibleProvider(
                baseUrl = settings.customAiBaseUrl,
                apiKey = settings.customAiApiKey,
                model = settings.customAiModel
            )
        }

        fun buildCompactCatalogSummary(
            savedFoods: List<FoodItem>,
            limit: Int = MAX_PROMPT_CATALOG_ITEMS
        ): String {
            return savedFoods
                .sortedWith(
                    compareByDescending<FoodItem> { it.isFavorite }
                        .thenByDescending { it.usageCount }
                        .thenBy { it.name }
                )
                .take(limit.coerceAtLeast(1))
                .joinToString("\n") { f ->
                    "${f.id}|${f.name}|${f.kcal100}k|${f.protein100}p|${f.unitName}=${f.unitGrams}g|${f.emoji}"
                }
        }
    }
}
