package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.engine.CalorieCalculator
import com.example.data.model.AiProviderType
import com.example.data.model.UserSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import java.io.IOException

private val Context.aklatyDataStore: DataStore<Preferences> by preferencesDataStore(name = "aklaty_settings")

class SettingsStore(
    private val context: Context,
    private val secureKeyStorage: SecureKeyStorage = SecureKeyStorage(context)
) {

    // PERF-02: encrypted keys are NOT decrypted in the constructor; they are loaded on
    // Dispatchers.IO the first time settings are collected. null = not loaded yet.
    private val apiKeyFlow = MutableStateFlow<String?>(null)
    private val customApiKeyFlow = MutableStateFlow<String?>(null)

    private val loadedApiKeyFlow: Flow<String> = apiKeyFlow
        .onStart {
            if (apiKeyFlow.value == null) {
                val stored = withContext(Dispatchers.IO) { secureKeyStorage.readApiKey() }
                apiKeyFlow.compareAndSet(null, stored)
            }
        }
        .filterNotNull()

    private val loadedCustomApiKeyFlow: Flow<String> = customApiKeyFlow
        .onStart {
            if (customApiKeyFlow.value == null) {
                val stored = withContext(Dispatchers.IO) { secureKeyStorage.readCustomApiKey() }
                customApiKeyFlow.compareAndSet(null, stored)
            }
        }
        .filterNotNull()

    private object Keys {
        val DAILY_KCAL_GOAL = intPreferencesKey("daily_kcal_goal")
        val DAILY_PROTEIN_GOAL = intPreferencesKey("daily_protein_goal")
        val BIG_VISUAL_MODE = booleanPreferencesKey("big_visual_mode")
        val SHOW_PROTEIN = booleanPreferencesKey("show_protein")
        val SHOW_WATER = booleanPreferencesKey("show_water")
        val AI_PROVIDER = stringPreferencesKey("ai_provider")
        val GEMINI_API_KEY = stringPreferencesKey("gemini_api_key")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val CUSTOM_AI_BASE_URL = stringPreferencesKey("custom_ai_base_url")
        val CUSTOM_AI_MODEL = stringPreferencesKey("custom_ai_model")
        val STARTER_SEEDED = booleanPreferencesKey("starter_seeded")
        val CATALOG_VERSION = intPreferencesKey("catalog_version")
        val CALC_GENDER = stringPreferencesKey("calc_gender")
        val CALC_AGE = intPreferencesKey("calc_age")
        val CALC_WEIGHT = floatPreferencesKey("calc_weight")
        val CALC_HEIGHT = floatPreferencesKey("calc_height")
        val CALC_ACTIVITY = stringPreferencesKey("calc_activity")
        val CALC_GOAL = stringPreferencesKey("calc_goal")
        val CALC_WEEKLY_RATE = floatPreferencesKey("calc_weekly_rate")
    }

    val settingsFlow: Flow<UserSettings> = combine(
        context.aklatyDataStore.data.catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        },
        loadedApiKeyFlow,
        loadedCustomApiKeyFlow
    ) { prefs, secureKey, secureCustomKey ->
        val legacyKey = prefs[Keys.GEMINI_API_KEY].orEmpty().trim()
        val effectiveKey = if (secureKey.isEmpty() && legacyKey.isNotEmpty()) {
            // BUG-05 + PERF-03: migrate legacy plaintext key on IO dispatcher.
            val migrated = withContext(Dispatchers.IO) { secureKeyStorage.saveApiKey(legacyKey) }
            if (migrated) {
                apiKeyFlow.value = legacyKey
                quietEdit { it.remove(Keys.GEMINI_API_KEY) }
            }
            legacyKey
        } else {
            if (legacyKey.isNotEmpty()) {
                quietEdit { it.remove(Keys.GEMINI_API_KEY) }
            }
            secureKey
        }

        val rawBaseUrl = prefs[Keys.CUSTOM_AI_BASE_URL].orEmpty()
        val safeBaseUrl = if (UserSettings.isValidCustomBaseUrl(rawBaseUrl)) {
            UserSettings.normalizeCustomBaseUrl(rawBaseUrl)
        } else {
            ""
        }
        val rawCustomModel = prefs[Keys.CUSTOM_AI_MODEL].orEmpty().trim()
        val safeCustomModel = if (UserSettings.isValidCustomModel(rawCustomModel)) rawCustomModel else UserSettings.DEFAULT_CUSTOM_MODEL

        UserSettings(
            dailyCalorieGoal = prefs[Keys.DAILY_KCAL_GOAL] ?: 1800,
            dailyProteinGoal = prefs[Keys.DAILY_PROTEIN_GOAL] ?: 90,
            bigVisualMode = prefs[Keys.BIG_VISUAL_MODE] ?: false,
            showProtein = prefs[Keys.SHOW_PROTEIN] ?: true,
            showWater = prefs[Keys.SHOW_WATER] ?: true,
            aiProvider = AiProviderType.fromId(prefs[Keys.AI_PROVIDER]),
            geminiApiKey = effectiveKey,
            geminiModel = UserSettings.sanitizeGeminiModel(
                prefs[Keys.GEMINI_MODEL].orEmpty()
            ),
            customAiBaseUrl = safeBaseUrl,
            customAiApiKey = secureCustomKey,
            customAiModel = safeCustomModel,
            calcGender = prefs[Keys.CALC_GENDER] ?: "male",
            calcAge = prefs[Keys.CALC_AGE] ?: 30,
            calcWeightKg = prefs[Keys.CALC_WEIGHT] ?: 78f,
            calcHeightCm = prefs[Keys.CALC_HEIGHT] ?: 172f,
            calcActivity = prefs[Keys.CALC_ACTIVITY] ?: "moderate",
            calcGoal = prefs[Keys.CALC_GOAL] ?: "lose",
            calcWeeklyRateKg = CalorieCalculator.sanitizeWeeklyRate(
                prefs[Keys.CALC_WEEKLY_RATE] ?: CalorieCalculator.DEFAULT_WEEKLY_RATE_KG
            )
        )
    }

    suspend fun getSnapshot(): UserSettings {
        return try {
            settingsFlow.first()
        } catch (_: Exception) {
            UserSettings()
        }
    }

    suspend fun isStarterSeeded(): Boolean {
        return try {
            context.aklatyDataStore.data.first()[Keys.STARTER_SEEDED] ?: false
        } catch (_: Exception) {
            false
        }
    }

    suspend fun markStarterSeeded() {
        saveOrThrow { it[Keys.STARTER_SEEDED] = true }
    }

    suspend fun getCatalogVersion(): Int {
        return try {
            context.aklatyDataStore.data.first()[Keys.CATALOG_VERSION] ?: 0
        } catch (_: Exception) {
            0
        }
    }

    suspend fun setCatalogVersion(version: Int) {
        saveOrThrow {
            it[Keys.CATALOG_VERSION] = version
            it[Keys.STARTER_SEEDED] = true
        }
    }

    suspend fun updateGoals(kcalGoal: Int, proteinGoal: Int) {
        saveOrThrow {
            it[Keys.DAILY_KCAL_GOAL] = kcalGoal.coerceIn(800, 6000)
            it[Keys.DAILY_PROTEIN_GOAL] = proteinGoal.coerceIn(20, 400)
        }
    }

    suspend fun setBigVisualMode(enabled: Boolean) {
        saveOrThrow { it[Keys.BIG_VISUAL_MODE] = enabled }
    }

    /** BUG-08: flip the flag inside a single DataStore transaction; returns the new value. */
    suspend fun toggleBigVisualMode(): Boolean {
        var newValue = false
        saveOrThrow {
            newValue = !(it[Keys.BIG_VISUAL_MODE] ?: false)
            it[Keys.BIG_VISUAL_MODE] = newValue
        }
        return newValue
    }

    suspend fun setShowProtein(show: Boolean) {
        saveOrThrow { it[Keys.SHOW_PROTEIN] = show }
    }

    suspend fun setShowWater(show: Boolean) {
        saveOrThrow { it[Keys.SHOW_WATER] = show }
    }

    suspend fun updateAiProvider(provider: AiProviderType) {
        saveOrThrow { it[Keys.AI_PROVIDER] = provider.id }
    }

    /** Returns false when the API key could not be stored securely (BUG-05). */
    suspend fun updateGeminiConfig(apiKey: String, model: String): Boolean {
        val cleanKey = apiKey.trim()
        val safeModel = UserSettings.sanitizeGeminiModel(model)
        val keySaved = withContext(Dispatchers.IO) { secureKeyStorage.saveApiKey(cleanKey) }
        if (keySaved) {
            apiKeyFlow.value = cleanKey
        }
        saveOrThrow {
            if (keySaved) it.remove(Keys.GEMINI_API_KEY)
            it[Keys.GEMINI_MODEL] = safeModel
            it[Keys.AI_PROVIDER] = AiProviderType.GEMINI.id
        }
        return keySaved
    }

    /** Returns false when the custom API key could not be stored securely. */
    suspend fun updateCustomAiConfig(baseUrl: String, apiKey: String, model: String): Boolean {
        val cleanBase = UserSettings.normalizeCustomBaseUrl(baseUrl)
        val cleanKey = apiKey.trim()
        val cleanModel = model.trim()
        val keySaved = withContext(Dispatchers.IO) { secureKeyStorage.saveCustomApiKey(cleanKey) }
        if (keySaved) {
            customApiKeyFlow.value = cleanKey
        }
        saveOrThrow {
            it[Keys.CUSTOM_AI_BASE_URL] = if (UserSettings.isValidCustomBaseUrl(cleanBase)) cleanBase else ""
            it[Keys.CUSTOM_AI_MODEL] = if (UserSettings.isValidCustomModel(cleanModel)) cleanModel else ""
            it[Keys.AI_PROVIDER] = AiProviderType.OPENAI_COMPATIBLE.id
        }
        return keySaved
    }

    suspend fun updateCalculatorParams(
        gender: String,
        age: Int,
        weightKg: Float,
        heightCm: Float,
        activity: String,
        goal: String,
        weeklyRateKg: Float = CalorieCalculator.DEFAULT_WEEKLY_RATE_KG
    ) {
        saveOrThrow {
            it[Keys.CALC_GENDER] = gender
            it[Keys.CALC_AGE] = age.coerceIn(12, 110)
            it[Keys.CALC_WEIGHT] = weightKg.coerceIn(25f, 300f)
            it[Keys.CALC_HEIGHT] = heightCm.coerceIn(100f, 240f)
            it[Keys.CALC_ACTIVITY] = activity
            it[Keys.CALC_GOAL] = goal
            it[Keys.CALC_WEEKLY_RATE] = CalorieCalculator.sanitizeWeeklyRate(weeklyRateKg)
        }
    }

    suspend fun applyImportedSettings(
        kcalGoal: Int,
        proteinGoal: Int,
        bigVisualMode: Boolean,
        showProtein: Boolean,
        showWater: Boolean,
        geminiModel: String,
        aiProvider: AiProviderType? = null,
        customAiBaseUrl: String? = null,
        customAiModel: String? = null,
        calcWeeklyRateKg: Float? = null
    ) {
        saveOrThrow {
            it[Keys.DAILY_KCAL_GOAL] = kcalGoal.coerceIn(800, 6000)
            it[Keys.DAILY_PROTEIN_GOAL] = proteinGoal.coerceIn(20, 400)
            it[Keys.BIG_VISUAL_MODE] = bigVisualMode
            it[Keys.SHOW_PROTEIN] = showProtein
            it[Keys.SHOW_WATER] = showWater
            if (geminiModel.isNotBlank() && UserSettings.isValidGeminiModel(geminiModel)) {
                it[Keys.GEMINI_MODEL] = geminiModel.trim()
            }
            if (aiProvider != null) {
                it[Keys.AI_PROVIDER] = aiProvider.id
            }
            if (customAiBaseUrl != null && UserSettings.isValidCustomBaseUrl(customAiBaseUrl)) {
                it[Keys.CUSTOM_AI_BASE_URL] = UserSettings.normalizeCustomBaseUrl(customAiBaseUrl)
            }
            if (customAiModel != null && UserSettings.isValidCustomModel(customAiModel)) {
                it[Keys.CUSTOM_AI_MODEL] = customAiModel.trim()
            }
            if (calcWeeklyRateKg != null) {
                it[Keys.CALC_WEEKLY_RATE] = CalorieCalculator.sanitizeWeeklyRate(calcWeeklyRateKg)
            }
        }
    }

    /**
     * BUG-06: user-initiated saves let storage errors propagate, so the ViewModel's
     * launchSafely can show an Arabic error toast instead of silently pretending it saved.
     */
    private suspend fun saveOrThrow(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.aklatyDataStore.edit(block)
    }

    /**
     * Used only for best-effort background cleanup inside settingsFlow (legacy key migration),
     * where throwing would kill the settings stream. Failure just means we retry next emission.
     */
    private suspend fun quietEdit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        try {
            context.aklatyDataStore.edit(block)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            // best-effort only
        }
    }
}
