package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.engine.CalorieCalculator
import com.example.data.local.AklatyDatabase
import com.example.data.local.SettingsStore
import com.example.data.model.AiProviderType
import com.example.data.model.DailyLogEntry
import com.example.data.model.DailyWaterEntry
import com.example.data.model.EgyptianFoodCatalog
import com.example.data.model.FoodItem
import com.example.data.model.MealType
import com.example.data.model.SavedMeal
import com.example.data.model.SavedMealItem
import com.example.data.model.SavedMealPortion
import com.example.data.model.SavedMealWithItems
import com.example.data.model.UserSettings
import com.example.util.ArabicTextUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Locale

class AklatyRepository(
    private val database: AklatyDatabase,
    private val settingsStore: SettingsStore
) {
    private val foodDao = database.foodDao()
    private val logDao = database.dailyLogDao()
    private val waterDao = database.waterDao()
    private val savedMealDao = database.savedMealDao()

    val foodsFlow: Flow<List<FoodItem>> = foodDao.observeAllFoods()
    val loggedDatesFlow: Flow<List<String>> = logDao.observeLoggedDates()
    val settingsFlow: Flow<UserSettings> = settingsStore.settingsFlow
    val savedMealsFlow: Flow<List<SavedMealWithItems>> = savedMealDao.observeMealsWithItems()

    // ---------------------------------------------------------------------------------------
    // Ready-made meals ("وجبات جاهزة")
    // ---------------------------------------------------------------------------------------

    /**
     * Creates (mealId == 0) or updates a ready-made meal and replaces its food list.
     * [items] are (foodId, grams) in display order. Returns the meal id.
     */
    suspend fun saveSavedMeal(
        mealId: Long,
        name: String,
        mealType: MealType,
        items: List<Pair<Long, Int>>
    ): Long = withContext(Dispatchers.IO) {
        val cleanName = name.trim().take(MAX_MEAL_NAME_LENGTH)
        require(cleanName.isNotEmpty()) { "اسم الوجبة فاضي" }
        require(items.isNotEmpty()) { "الوجبة لازم يكون فيها أكلة واحدة على الأقل" }
        database.withTransaction {
            val id = if (mealId == 0L) {
                savedMealDao.insertMeal(SavedMeal(name = cleanName, mealType = mealType.id))
            } else {
                savedMealDao.renameMeal(mealId, cleanName, mealType.id)
                savedMealDao.deleteItemsForMeal(mealId)
                mealId
            }
            savedMealDao.insertItems(
                items.mapIndexed { index, (foodId, grams) ->
                    SavedMealItem(
                        mealId = id,
                        foodId = foodId,
                        grams = grams.coerceIn(MIN_MEAL_ITEM_GRAMS, MAX_MEAL_ITEM_GRAMS),
                        position = index
                    )
                }
            )
            id
        }
    }

    suspend fun deleteSavedMeal(mealId: Long) = withContext(Dispatchers.IO) {
        // saved_meal_items rows are removed by ON DELETE CASCADE.
        savedMealDao.deleteMealById(mealId)
    }

    /** Logs every food of a ready-made meal (with the amounts the user confirmed) atomically. */
    suspend fun logSavedMeal(
        mealId: Long,
        date: String,
        mealType: MealType,
        portions: List<SavedMealPortion>
    ) = withContext(Dispatchers.IO) {
        if (portions.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        val entries = portions.mapIndexed { index, p ->
            val grams = p.grams.coerceIn(MIN_MEAL_ITEM_GRAMS, MAX_MEAL_ITEM_GRAMS)
            DailyLogEntry(
                date = date,
                foodId = p.food.id,
                foodName = p.food.name,
                emoji = p.food.emoji,
                mealType = mealType.id,
                grams = grams,
                unitName = p.food.unitName,
                unitGrams = p.food.unitGrams,
                kcal = p.food.kcalForGrams(grams),
                protein = p.food.proteinForGrams(grams),
                isEstimated = false,
                // keeps the meal's foods in their saved order on the Today list (newest first)
                timestamp = now - index
            )
        }
        database.withTransaction {
            logDao.insertAll(entries)
            entries.mapNotNull { it.foodId }.distinct().forEach { foodDao.incrementUsage(it) }
            savedMealDao.incrementUsage(mealId)
        }
    }

    /**
     * After the whole foods table was replaced (backup restore without meals, or "reset default
     * foods"), point saved-meal items at the new food rows by matching food names. Items whose
     * food no longer exists keep their old id and show up as "deleted food" in the UI
     * (AUTOINCREMENT ids are never reused, so they can't accidentally match another food).
     */
    private suspend fun remapSavedMealItemsByName(
        previousFoods: List<FoodItem>,
        nameToNewFoodId: Map<String, Long>
    ) {
        val oldIdToName = previousFoods.associate { it.id to normalizeName(it.name) }
        savedMealDao.getAllItems().forEach { item ->
            val newId = oldIdToName[item.foodId]?.let { nameToNewFoodId[it] }
            if (newId != null && newId != item.foodId) {
                savedMealDao.updateItemFood(item.id, newId)
            }
        }
    }

    private fun normalizeName(name: String): String = ArabicTextUtils.normalizeForSearch(name)

    fun observeLogsForDate(date: String): Flow<List<DailyLogEntry>> =
        logDao.observeLogsForDate(date)

    fun observeWaterCups(date: String): Flow<Int> =
        waterDao.observeWaterForDate(date).map { it?.cups ?: 0 }

    /**
     * Seeds or upgrades the built-in Egyptian food catalog non-destructively.
     * Whenever [EgyptianFoodCatalog.CATALOG_VERSION] increases, only catalog items whose
     * normalized Arabic name is not already present in `foods` are inserted; existing user
     * foods are never overwritten or duplicated, and once updated it does not run again.
     */
    suspend fun ensureStarterFoodsSeeded() = withContext(Dispatchers.IO) {
        val storedVersion = settingsStore.getCatalogVersion()
        if (storedVersion < EgyptianFoodCatalog.CATALOG_VERSION) {
            database.withTransaction {
                val existingNormalized = foodDao.getAllFoodsSnapshot()
                    .map { normalizeName(it.name) }
                    .toHashSet()
                val toInsert = EgyptianFoodCatalog.allFoods().filter { catalogItem ->
                    existingNormalized.add(normalizeName(catalogItem.name))
                }
                if (toInsert.isNotEmpty()) {
                    foodDao.insertAll(toInsert)
                }
            }
            settingsStore.setCatalogVersion(EgyptianFoodCatalog.CATALOG_VERSION)
        }
    }

    suspend fun saveFood(food: FoodItem): Long = withContext(Dispatchers.IO) {
        if (food.id == 0L) {
            foodDao.insertFood(food)
        } else {
            foodDao.updateFood(food)
            food.id
        }
    }

    suspend fun deleteFood(id: Long) = withContext(Dispatchers.IO) {
        foodDao.deleteFoodById(id)
    }

    suspend fun toggleFoodFavorite(food: FoodItem) = withContext(Dispatchers.IO) {
        foodDao.updateFood(food.copy(isFavorite = !food.isFavorite))
    }

    // BUG-09: every multi-step write below runs in ONE Room transaction, so a failure
    // half-way never leaves the database in a partial state.
    suspend fun logEntry(entry: DailyLogEntry) = withContext(Dispatchers.IO) {
        database.withTransaction {
            logDao.insertLog(entry)
            entry.foodId?.let { foodDao.incrementUsage(it) }
        }
    }

    suspend fun logEntries(entries: List<DailyLogEntry>) = withContext(Dispatchers.IO) {
        if (entries.isEmpty()) return@withContext
        database.withTransaction {
            logDao.insertAll(entries)
            entries.mapNotNull { it.foodId }.distinct().forEach { foodDao.incrementUsage(it) }
        }
    }

    /**
     * BUG-09: saves any new AI-detected foods to "My Foods" and logs all entries atomically.
     * Each pair is (food to create first or null, entry to log). When a food is created, the
     * entry's foodId is set to the new row id. Returns how many new foods were saved.
     */
    suspend fun logEntriesWithNewFoods(items: List<Pair<FoodItem?, DailyLogEntry>>): Int =
        withContext(Dispatchers.IO) {
            if (items.isEmpty()) return@withContext 0
            database.withTransaction {
                var savedCount = 0
                val entries = items.map { (newFood, entry) ->
                    if (newFood != null) {
                        savedCount++
                        entry.copy(foodId = foodDao.insertFood(newFood))
                    } else {
                        entry
                    }
                }
                logDao.insertAll(entries)
                entries.mapNotNull { it.foodId }.distinct().forEach { foodDao.incrementUsage(it) }
                savedCount
            }
        }

    suspend fun deleteLogEntry(id: Long) = withContext(Dispatchers.IO) {
        logDao.deleteLogById(id)
    }

    suspend fun restoreLogEntry(entry: DailyLogEntry) = withContext(Dispatchers.IO) {
        logDao.insertLog(entry.copy(id = 0L))
    }

    suspend fun clearLogsForDate(date: String) = withContext(Dispatchers.IO) {
        database.withTransaction {
            logDao.deleteLogsForDate(date)
            waterDao.upsertWater(DailyWaterEntry(date = date, cups = 0))
        }
    }

    suspend fun setWaterCups(date: String, cups: Int) = withContext(Dispatchers.IO) {
        waterDao.upsertWater(DailyWaterEntry(date = date, cups = cups.coerceIn(0, MAX_WATER_CUPS)))
    }

    /** BUG-08: atomic +/- so rapid taps are never lost to a stale read. */
    suspend fun adjustWaterCups(date: String, delta: Int) = withContext(Dispatchers.IO) {
        database.withTransaction {
            waterDao.ensureWaterRow(date)
            waterDao.addWaterCups(date, delta, MAX_WATER_CUPS)
        }
    }

    suspend fun resetDefaultFoods() = withContext(Dispatchers.IO) {
        database.withTransaction {
            val previousFoods = foodDao.getAllFoodsSnapshot()
            foodDao.deleteAllFoods()
            foodDao.insertAll(EgyptianFoodCatalog.allFoods())
            val nameToNewId = foodDao.getAllFoodsSnapshot()
                .associate { normalizeName(it.name) to it.id }
            remapSavedMealItemsByName(previousFoods, nameToNewId)
        }
        settingsStore.setCatalogVersion(EgyptianFoodCatalog.CATALOG_VERSION)
    }

    suspend fun updateGoals(kcalGoal: Int, proteinGoal: Int) =
        settingsStore.updateGoals(kcalGoal, proteinGoal)

    suspend fun setBigVisualMode(enabled: Boolean) =
        settingsStore.setBigVisualMode(enabled)

    /** BUG-08: returns the new value after an atomic flip. */
    suspend fun toggleBigVisualMode(): Boolean =
        settingsStore.toggleBigVisualMode()

    suspend fun setShowProtein(show: Boolean) =
        settingsStore.setShowProtein(show)

    suspend fun setShowWater(show: Boolean) =
        settingsStore.setShowWater(show)

    suspend fun updateAiProvider(provider: AiProviderType) =
        settingsStore.updateAiProvider(provider)

    suspend fun updateGeminiConfig(apiKey: String, model: String) =
        settingsStore.updateGeminiConfig(apiKey, model)

    suspend fun updateCustomAiConfig(baseUrl: String, apiKey: String, model: String) =
        settingsStore.updateCustomAiConfig(baseUrl, apiKey, model)

    suspend fun updateCalculatorParams(
        gender: String,
        age: Int,
        weightKg: Float,
        heightCm: Float,
        activity: String,
        goal: String,
        weeklyRateKg: Float = CalorieCalculator.DEFAULT_WEEKLY_RATE_KG
    ) = settingsStore.updateCalculatorParams(gender, age, weightKg, heightCm, activity, goal, weeklyRateKg)

    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        // DATA-07: read all Room tables inside one transaction for snapshot consistency.
        val (foods, logs, water, meals) = database.withTransaction {
            Quad(
                foodDao.getAllFoodsSnapshot(),
                logDao.getAllLogsSnapshot(),
                waterDao.getAllWaterSnapshot(),
                savedMealDao.getAllMealsWithItems()
            )
        }
        val settings = settingsStore.getSnapshot()
        val foodNameById = foods.associate { it.id to it.name }

        val root = JSONObject().apply {
            put("app", "Aklaty")
            put("version", BACKUP_VERSION)
            put("exportedAt", System.currentTimeMillis())

            // Security invariant: NEVER export geminiApiKey or customAiApiKey in backup JSON.
            put("settings", JSONObject().apply {
                put("dailyCalorieGoal", settings.dailyCalorieGoal)
                put("dailyProteinGoal", settings.dailyProteinGoal)
                put("bigVisualMode", settings.bigVisualMode)
                put("showProtein", settings.showProtein)
                put("showWater", settings.showWater)
                put("aiProvider", settings.aiProvider.id)
                put("geminiModel", settings.geminiModel)
                put("customAiBaseUrl", settings.customAiBaseUrl)
                put("customAiModel", settings.customAiModel)
                put("calcWeeklyRateKg", settings.calcWeeklyRateKg.toDouble())
            })

            put("foods", JSONArray().apply {
                foods.forEach { f ->
                    put(JSONObject().apply {
                        put("id", f.id)
                        put("name", f.name)
                        put("emoji", f.emoji)
                        put("kcal100", f.kcal100)
                        put("protein100", f.protein100.toDouble())
                        put("unitName", f.unitName)
                        put("unitGrams", f.unitGrams)
                        put("mealsCsv", f.mealsCsv)
                        put("isFavorite", f.isFavorite)
                        put("usageCount", f.usageCount)
                        put("isSugarAdjustable", f.isSugarAdjustable)
                    })
                }
            })

            put("logs", JSONArray().apply {
                logs.forEach { l ->
                    put(JSONObject().apply {
                        put("date", l.date)
                        if (l.foodId != null) put("foodId", l.foodId)
                        put("foodName", l.foodName)
                        put("emoji", l.emoji)
                        put("mealType", l.mealType)
                        put("grams", l.grams)
                        put("unitName", l.unitName)
                        put("unitGrams", l.unitGrams)
                        put("kcal", l.kcal)
                        put("protein", l.protein.toDouble())
                        put("isEstimated", l.isEstimated)
                        put("timestamp", l.timestamp)
                    })
                }
            })

            put("water", JSONArray().apply {
                water.forEach { w ->
                    put(JSONObject().apply {
                        put("date", w.date)
                        put("cups", w.cups)
                    })
                }
            })

            // Added in backup version 2. foodName lets import re-link items by name too.
            put("meals", JSONArray().apply {
                meals.forEach { m ->
                    put(JSONObject().apply {
                        put("name", m.meal.name)
                        put("mealType", m.meal.mealType)
                        put("usageCount", m.meal.usageCount)
                        put("items", JSONArray().apply {
                            m.items.sortedBy { it.position }.forEach { item ->
                                put(JSONObject().apply {
                                    put("foodId", item.foodId)
                                    foodNameById[item.foodId]?.let { put("foodName", it) }
                                    put("grams", item.grams)
                                })
                            }
                        })
                    })
                }
            })
        }
        root.toString(2)
    }

    suspend fun importBackupJson(rawJson: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val byteSize = rawJson.toByteArray(Charsets.UTF_8).size
            if (byteSize == 0) {
                throw IllegalArgumentException("ملف النسخة الاحتياطية فارغ")
            }
            if (byteSize > MAX_BACKUP_BYTES) {
                throw IllegalArgumentException("حجم ملف النسخة الاحتياطية كبير جداً (الحد الأقصى 5 ميجابايت)")
            }

            val root = JSONObject(rawJson)
            if (root.optString("app") != "Aklaty") {
                throw IllegalArgumentException("الملف المختار ليس نسخة احتياطية خاصة بتطبيق أكلتي")
            }

            // DATA-05: reject backups from newer app schema versions instead of silently dropping fields.
            val fileVersion = root.optInt("version", 1)
            if (fileVersion > BACKUP_VERSION) {
                throw IllegalArgumentException("الملف ده من إصدار أحدث من التطبيق — حدّث التطبيق الأول")
            }

            val foodsArr = root.optJSONArray("foods") ?: JSONArray()
            val logsArr = root.optJSONArray("logs") ?: JSONArray()
            val waterArr = root.optJSONArray("water") ?: JSONArray()

            data class ParsedFoodImport(val oldId: Long?, val item: FoodItem)

            val importedFoods = buildList {
                for (i in 0 until foodsArr.length()) {
                    val obj = foodsArr.optJSONObject(i) ?: continue
                    val name = obj.optString("name").trim()
                    if (name.isEmpty()) continue
                    val oldId = if (obj.has("id") && !obj.isNull("id")) {
                        obj.optLong("id", 0L).takeIf { it > 0L }
                    } else null
                    add(
                        ParsedFoodImport(
                            oldId = oldId,
                            item = FoodItem(
                                name = name,
                                emoji = obj.optString("emoji", "🍽️").ifBlank { "🍽️" },
                                kcal100 = obj.optInt("kcal100", 100).coerceIn(0, 1000),
                                protein100 = obj.optDouble("protein100", 0.0).toFloat().coerceIn(0f, 100f),
                                unitName = obj.optString("unitName", "طبق").ifBlank { "طبق" },
                                unitGrams = obj.optInt("unitGrams", 100).coerceIn(1, 2000),
                                mealsCsv = sanitizeMealsCsv(obj.optString("mealsCsv", "lunch")),
                                isFavorite = obj.optBoolean("isFavorite", false),
                                usageCount = obj.optInt("usageCount", 0).coerceAtLeast(0),
                                isSugarAdjustable = obj.optBoolean("isSugarAdjustable", false)
                            )
                        )
                    )
                }
            }

            val importedLogs = buildList {
                for (i in 0 until logsArr.length()) {
                    val obj = logsArr.optJSONObject(i) ?: continue
                    val date = obj.optString("date").trim()
                    val foodName = obj.optString("foodName").trim()
                    if (!isValidIsoDate(date) || foodName.isEmpty()) continue
                    val rawMeal = obj.optString("mealType", "lunch").trim().lowercase(Locale.US)
                    val safeMeal = MealType.entries.firstOrNull { it.id == rawMeal }?.id ?: MealType.LUNCH.id
                    add(
                        DailyLogEntry(
                            date = date,
                            foodId = if (obj.has("foodId") && !obj.isNull("foodId")) {
                                obj.optLong("foodId", 0L).takeIf { it > 0L }
                            } else null,
                            foodName = foodName,
                            emoji = obj.optString("emoji", "🍽️").ifBlank { "🍽️" },
                            mealType = safeMeal,
                            grams = obj.optInt("grams", 100).coerceIn(1, 5000),
                            unitName = obj.optString("unitName", "طبق").ifBlank { "طبق" },
                            unitGrams = obj.optInt("unitGrams", 100).coerceIn(1, 2000),
                            kcal = obj.optInt("kcal", 0).coerceIn(0, 10000),
                            protein = obj.optDouble("protein", 0.0).toFloat().coerceIn(0f, 500f),
                            isEstimated = obj.optBoolean("isEstimated", false),
                            timestamp = obj.optLong("timestamp", System.currentTimeMillis())
                        )
                    )
                }
            }

            val importedWater = buildList {
                for (i in 0 until waterArr.length()) {
                    val obj = waterArr.optJSONObject(i) ?: continue
                    val date = obj.optString("date").trim()
                    if (!isValidIsoDate(date)) continue
                    add(DailyWaterEntry(date = date, cups = obj.optInt("cups", 0).coerceIn(0, 16)))
                }
            }

            // Ready-made meals (backup version 2+). Absent or empty → keep current meals (DATA-04).
            data class ParsedMealItem(val oldFoodId: Long?, val foodName: String, val grams: Int)
            data class ParsedMeal(val name: String, val mealType: String, val usageCount: Int, val items: List<ParsedMealItem>)

            val mealsArr = root.optJSONArray("meals")
            val importedMeals = buildList {
                if (mealsArr != null) {
                    for (i in 0 until mealsArr.length()) {
                        val obj = mealsArr.optJSONObject(i) ?: continue
                        val name = obj.optString("name").trim().take(MAX_MEAL_NAME_LENGTH)
                        if (name.isEmpty()) continue
                        val itemsArr = obj.optJSONArray("items") ?: JSONArray()
                        val items = buildList {
                            for (j in 0 until itemsArr.length()) {
                                val it = itemsArr.optJSONObject(j) ?: continue
                                add(
                                    ParsedMealItem(
                                        oldFoodId = if (it.has("foodId") && !it.isNull("foodId")) {
                                            it.optLong("foodId", 0L).takeIf { id -> id > 0L }
                                        } else null,
                                        foodName = it.optString("foodName").trim(),
                                        grams = it.optInt("grams", 100)
                                            .coerceIn(MIN_MEAL_ITEM_GRAMS, MAX_MEAL_ITEM_GRAMS)
                                    )
                                )
                            }
                        }
                        val rawMeal = obj.optString("mealType", "lunch").trim().lowercase(Locale.US)
                        add(
                            ParsedMeal(
                                name = name,
                                mealType = MealType.entries.firstOrNull { it.id == rawMeal }?.id ?: MealType.LUNCH.id,
                                usageCount = obj.optInt("usageCount", 0).coerceAtLeast(0),
                                items = items
                            )
                        )
                    }
                }
            }
            var restoredMealsCount = 0

            database.withTransaction {
                val oldToNewFoodId = mutableMapOf<Long, Long>()
                val nameToNewFoodId = mutableMapOf<String, Long>()
                val previousFoods = foodDao.getAllFoodsSnapshot()

                if (importedFoods.isNotEmpty()) {
                    foodDao.deleteAllFoods()
                    importedFoods.forEach { parsed ->
                        val newId = foodDao.insertFood(parsed.item)
                        parsed.oldId?.let { oldToNewFoodId[it] = newId }
                        nameToNewFoodId[normalizeName(parsed.item.name)] = newId
                    }
                } else {
                    foodDao.getAllFoodsSnapshot().forEach { existing ->
                        oldToNewFoodId[existing.id] = existing.id
                        nameToNewFoodId[normalizeName(existing.name)] = existing.id
                    }
                }

                if (importedLogs.isNotEmpty()) {
                    val remappedLogs = importedLogs.map { log ->
                        val resolvedFoodId = log.foodId?.let { oldToNewFoodId[it] }
                            ?: nameToNewFoodId[normalizeName(log.foodName)]
                        log.copy(foodId = resolvedFoodId)
                    }
                    logDao.deleteAllLogs()
                    logDao.insertAll(remappedLogs)
                }

                if (importedWater.isNotEmpty()) {
                    waterDao.deleteAllWater()
                    waterDao.insertAll(importedWater)
                }

                if (importedMeals.isNotEmpty()) {
                    // The backup carries non-empty meals → they replace the current ones.
                    savedMealDao.deleteAllMeals()
                    importedMeals.forEach { parsed ->
                        val resolved = parsed.items.mapNotNull { item ->
                            val foodId = item.oldFoodId?.let { oldToNewFoodId[it] }
                                ?: nameToNewFoodId[normalizeName(item.foodName)]
                            foodId?.let { it to item.grams }
                        }
                        if (resolved.isEmpty()) return@forEach
                        val mealId = savedMealDao.insertMeal(
                            SavedMeal(name = parsed.name, mealType = parsed.mealType, usageCount = parsed.usageCount)
                        )
                        savedMealDao.insertItems(
                            resolved.mapIndexed { index, (foodId, grams) ->
                                SavedMealItem(mealId = mealId, foodId = foodId, grams = grams, position = index)
                            }
                        )
                        restoredMealsCount++
                    }
                } else if (importedFoods.isNotEmpty()) {
                    // Old (v1) backup or empty meals list replaced foods → keep current meals linked by name.
                    remapSavedMealItemsByName(previousFoods, nameToNewFoodId)
                }
            }

            root.optJSONObject("settings")?.let { s ->
                val safeModel = UserSettings.sanitizeGeminiModel(
                    s.optString("geminiModel", UserSettings.DEFAULT_GEMINI_MODEL)
                )
                val importedProvider = if (s.has("aiProvider")) {
                    AiProviderType.fromId(s.optString("aiProvider"))
                } else null
                val importedCustomBase = if (s.has("customAiBaseUrl")) {
                    s.optString("customAiBaseUrl")
                } else null
                val importedCustomModel = if (s.has("customAiModel")) {
                    s.optString("customAiModel")
                } else null
                val importedRate = if (s.has("calcWeeklyRateKg") && !s.isNull("calcWeeklyRateKg")) {
                    CalorieCalculator.sanitizeWeeklyRate(s.optDouble("calcWeeklyRateKg", 0.5).toFloat())
                } else {
                    CalorieCalculator.DEFAULT_WEEKLY_RATE_KG
                }

                settingsStore.applyImportedSettings(
                    kcalGoal = s.optInt("dailyCalorieGoal", 1800),
                    proteinGoal = s.optInt("dailyProteinGoal", 90),
                    bigVisualMode = s.optBoolean("bigVisualMode", false),
                    showProtein = s.optBoolean("showProtein", true),
                    showWater = s.optBoolean("showWater", true),
                    geminiModel = safeModel,
                    aiProvider = importedProvider,
                    customAiBaseUrl = importedCustomBase,
                    customAiModel = importedCustomModel,
                    calcWeeklyRateKg = importedRate
                )
            }
            val mealsPart = if (restoredMealsCount > 0) " و$restoredMealsCount وجبة جاهزة" else ""
            "تمت استعادة ${importedFoods.size} أكلة و${importedLogs.size} وجبة$mealsPart بنجاح ✓"
        }
    }

    private fun sanitizeMealsCsv(rawCsv: String): String {
        val valid = rawCsv.split(",")
            .map { it.trim().lowercase(Locale.US) }
            .filter { token -> MealType.entries.any { it.id == token } }
            .distinct()
        return if (valid.isEmpty()) MealType.LUNCH.id else valid.joinToString(",")
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    companion object {
        const val MAX_BACKUP_BYTES = 5 * 1024 * 1024
        const val MAX_WATER_CUPS = 16
        const val BACKUP_VERSION = 3
        const val MAX_MEAL_NAME_LENGTH = 40
        const val MIN_MEAL_ITEM_GRAMS = 5
        const val MAX_MEAL_ITEM_GRAMS = 1500
        /** Largest amount one "log food" entry may have — the sheet's input and the ViewModel share it. */
        const val MAX_LOG_ITEM_GRAMS = 2500
        private val ISO_DATE_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}$")

        fun isValidIsoDate(date: String): Boolean {
            if (!ISO_DATE_REGEX.matches(date)) return false
            return runCatching {
                val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }
                sdf.parse(date) != null
            }.getOrDefault(false)
        }
    }
}
