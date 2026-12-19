package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.ai.ApiTestState
import com.example.data.ai.GeminiRestService
import com.example.data.engine.OfflineSuggestionEngine
import com.example.data.engine.SugarCalculator
import com.example.data.model.AiAutoFillResult
import com.example.data.model.AiDetectedFoodItem
import com.example.data.model.AiMealIdea
import com.example.data.model.AiProviderType
import com.example.data.model.DailyLogEntry
import com.example.data.model.FoodItem
import com.example.data.model.MealSuggestion
import com.example.data.model.MealType
import com.example.data.model.SavedMealPortion
import com.example.data.model.SavedMealUi
import com.example.data.model.UserSettings
import com.example.data.repository.AklatyRepository
import com.example.util.DateUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class AklatyTab {
    TODAY, MY_FOODS, SUGGESTIONS, SETTINGS
}

data class ToastBanner(
    val id: Long = System.currentTimeMillis(),
    val message: String,
    val isError: Boolean = false,
    val actionLabel: String? = null
)

data class SettingsDraft(
    val kcalGoalText: String? = null,
    val proteinGoalText: String? = null,
    val aiProvider: AiProviderType? = null,
    val apiKeyText: String? = null,
    val modelText: String? = null,
    val customBaseUrlText: String? = null,
    val customApiKeyText: String? = null,
    val customModelText: String? = null,
    val calcGender: String? = null,
    val calcAgeText: String? = null,
    val calcWeightText: String? = null,
    val calcHeightText: String? = null,
    val calcActivity: String? = null,
    val calcGoal: String? = null,
    val calcWeeklyRateKg: Float? = null
)

data class AklatyUiState(
    val selectedDate: String = DateUtils.todayKey(),
    val loggedDates: List<String> = emptyList(),
    val settings: UserSettings = UserSettings(),
    val foods: List<FoodItem> = emptyList(),
    val dayLogs: List<DailyLogEntry> = emptyList(),
    val waterCups: Int = 0,
    val suggestionMealFilter: MealType? = null,
    val offlineSuggestions: List<MealSuggestion> = emptyList()
) {
    val consumedKcal: Int get() = dayLogs.sumOf { it.kcal }
    val consumedProtein: Float get() = (dayLogs.sumOf { it.protein.toDouble() } * 10.0).roundToInt() / 10f
    val remainingKcal: Int get() = settings.dailyCalorieGoal - consumedKcal
    val remainingProtein: Int get() = (settings.dailyProteinGoal - consumedProtein.roundToInt()).coerceAtLeast(0)
    val caloriePercent: Int
        get() = if (settings.dailyCalorieGoal <= 0) 0
        else ((consumedKcal.toDouble() / settings.dailyCalorieGoal.toDouble()) * 100.0).roundToInt()

    val quickLogFoods: List<FoodItem>
        get() = foods
            .sortedWith(compareByDescending<FoodItem> { it.isFavorite }.thenByDescending { it.usageCount })
            .take(8)
}

data class AiFeatureState(
    val apiTestState: ApiTestState = ApiTestState.Idle,
    val isAutoFillingFood: Boolean = false,
    val isLoadingAiSuggestions: Boolean = false,
    val aiMealIdeas: List<AiMealIdea> = emptyList(),
    val isAnalyzingVoice: Boolean = false,
    val voiceDetectedItems: List<AiDetectedFoodItem> = emptyList(),
    val isAnalyzingPhoto: Boolean = false,
    val photoDetectedItems: List<AiDetectedFoodItem> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
class AklatyViewModel(
    private val repository: AklatyRepository,
    private val geminiService: GeminiRestService = GeminiRestService()
) : ViewModel() {

    private var lastKnownToday: String = DateUtils.todayKey()
    private val _selectedDate = MutableStateFlow(lastKnownToday)
    private val _currentTab = MutableStateFlow(AklatyTab.TODAY)
    val currentTab: StateFlow<AklatyTab> = _currentTab.asStateFlow()

    private val _suggestionFilter = MutableStateFlow<MealType?>(null)

    private val _aiState = MutableStateFlow(AiFeatureState())
    val aiState: StateFlow<AiFeatureState> = _aiState.asStateFlow()

    private val _toast = MutableStateFlow<ToastBanner?>(null)
    val toast: StateFlow<ToastBanner?> = _toast.asStateFlow()

    private val _settingsDraft = MutableStateFlow(SettingsDraft())
    val settingsDraft: StateFlow<SettingsDraft> = _settingsDraft.asStateFlow()

    private var pendingToastAction: (() -> Unit)? = null
    private var voiceJob: Job? = null
    private var photoJob: Job? = null
    private var autoFillJob: Job? = null
    private var suggestionsJob: Job? = null
    private var testKeyJob: Job? = null

    // PERF-02: each Room / DataStore source is collected ONCE and shared between the offline
    // suggestions pipeline and uiState (previously foods, day logs and settings were each
    // queried twice in parallel).
    private val sharedFoods = repository.foodsFlow
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5000), replay = 1)

    private val sharedSettings = repository.settingsFlow
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5000), replay = 1)

    private val dayLogsFlow = _selectedDate
        .flatMapLatest { date -> repository.observeLogsForDate(date) }
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5000), replay = 1)

    private val waterCupsFlow = _selectedDate.flatMapLatest { date ->
        repository.observeWaterCups(date)
    }

    private data class SuggestionInput(
        val foods: List<FoodItem>,
        val remainingKcal: Int,
        val mealFilter: MealType?
    )

    // PERF-01: Recompute offline suggestions ONLY when foods, remainingKcal, or mealFilter change,
    // completely decoupled from waterCups / loggedDates / UI toggles, and off the Main thread.
    private val offlineSuggestionsFlow = combine(
        sharedFoods,
        dayLogsFlow.map { logs -> logs.sumOf { it.kcal } }.distinctUntilChanged(),
        sharedSettings.map { it.dailyCalorieGoal }.distinctUntilChanged(),
        _suggestionFilter
    ) { foods, consumedKcal, dailyGoal, filter ->
        SuggestionInput(
            foods = foods,
            remainingKcal = dailyGoal - consumedKcal,
            mealFilter = filter
        )
    }
        .distinctUntilChanged()
        .map { input ->
            OfflineSuggestionEngine.generateSuggestions(
                savedFoods = input.foods,
                remainingKcal = input.remainingKcal,
                mealFilter = input.mealFilter
            )
        }
        .flowOn(Dispatchers.Default)

    val uiState: StateFlow<AklatyUiState> = combine(
        combine(_selectedDate, repository.loggedDatesFlow, sharedSettings) { date, dates, settings ->
            Triple(date, dates, settings)
        },
        combine(
            sharedFoods,
            dayLogsFlow,
            waterCupsFlow,
            _suggestionFilter,
            offlineSuggestionsFlow
        ) { foods, logs, water, filter, suggestions ->
            Penta(foods, logs, water, filter, suggestions)
        }
    ) { (date, dates, settings), (foods, logs, water, filter, suggestions) ->
        AklatyUiState(
            selectedDate = date,
            loggedDates = dates,
            settings = settings,
            foods = foods,
            dayLogs = logs,
            waterCups = water,
            suggestionMealFilter = filter,
            offlineSuggestions = suggestions
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AklatyUiState()
    )

    /** Ready-made meals resolved against the live foods list (deleted foods are counted, not shown). */
    val savedMeals: StateFlow<List<SavedMealUi>> = combine(
        repository.savedMealsFlow,
        sharedFoods
    ) { meals, foods ->
        val foodsById = foods.associateBy { it.id }
        meals.map { SavedMealUi.resolve(it, foodsById) }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    init {
        launchSafely("تعذر تجهيز الأكلات الافتراضية") {
            repository.ensureStarterFoodsSeeded()
        }
    }

    /**
     * BUG-04: every local DB / DataStore action goes through here so a storage failure shows an
     * Arabic error toast instead of crashing the whole app. Cancellation is always rethrown.
     */
    private fun launchSafely(
        errorMessage: String = "حصل خطأ أثناء حفظ البيانات — جرب تاني",
        block: suspend () -> Unit
    ): Job = viewModelScope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            showToast(errorMessage, isError = true)
        }
    }

    fun selectTab(tab: AklatyTab) {
        _currentTab.value = tab
    }

    fun selectDate(dateKey: String) {
        if (!DateUtils.isFuture(dateKey)) {
            _selectedDate.value = dateKey
        }
    }

    fun shiftDate(deltaDays: Int) {
        val next = DateUtils.shiftDate(_selectedDate.value, deltaDays)
        if (!DateUtils.isFuture(next)) {
            _selectedDate.value = next
        }
    }

    fun refreshTodayIfRollover() {
        val currentToday = DateUtils.todayKey()
        if (currentToday != lastKnownToday) {
            val wasViewingOldToday = _selectedDate.value == lastKnownToday
            lastKnownToday = currentToday
            if (wasViewingOldToday) {
                _selectedDate.value = currentToday
            }
        }
    }

    fun setSuggestionMealFilter(mealType: MealType?) {
        _suggestionFilter.value = mealType
    }

    fun showToast(
        message: String,
        isError: Boolean = false,
        actionLabel: String? = null,
        durationMs: Long = if (actionLabel != null) 5000L else 3200L,
        onAction: (() -> Unit)? = null
    ) {
        val banner = ToastBanner(
            message = message,
            isError = isError,
            actionLabel = actionLabel
        )
        pendingToastAction = onAction
        _toast.value = banner
        viewModelScope.launch {
            delay(durationMs)
            if (_toast.value?.id == banner.id) {
                _toast.value = null
                pendingToastAction = null
            }
        }
    }

    fun triggerToastAction() {
        val action = pendingToastAction
        pendingToastAction = null
        _toast.value = null
        action?.invoke()
    }

    fun dismissToast() {
        pendingToastAction = null
        _toast.value = null
    }

    fun updateSettingsDraft(transform: (SettingsDraft) -> SettingsDraft) {
        _settingsDraft.update(transform)
    }

    fun logFood(
        food: FoodItem,
        grams: Int,
        meal: MealType,
        sugarSpoons: Int = 0,
        sugarSize: SugarCalculator.SugarSpoonSize = SugarCalculator.SugarSpoonSize.SMALL
    ) {
        refreshTodayIfRollover()
        val safeGrams = grams.coerceIn(1, AklatyRepository.MAX_LOG_ITEM_GRAMS)
        val effectiveSugarSpoons = if (food.isSugarAdjustable) {
            sugarSpoons.coerceIn(0, SugarCalculator.MAX_SUGAR_SPOONS)
        } else 0
        val totalKcal = if (effectiveSugarSpoons > 0) {
            SugarCalculator.totalDrinkKcal(food, safeGrams, effectiveSugarSpoons, sugarSize)
        } else {
            food.kcalForGrams(safeGrams)
        }
        val loggedName = if (effectiveSugarSpoons > 0) {
            SugarCalculator.formatDrinkLogName(food.name, effectiveSugarSpoons, sugarSize)
        } else {
            food.name
        }

        val entry = DailyLogEntry(
            date = _selectedDate.value,
            foodId = food.id,
            foodName = loggedName,
            emoji = food.emoji,
            mealType = meal.id,
            grams = safeGrams,
            unitName = food.unitName,
            unitGrams = food.unitGrams,
            kcal = totalKcal,
            protein = food.proteinForGrams(safeGrams),
            isEstimated = false
        )
        launchSafely("تعذر تسجيل الوجبة — جرب تاني") {
            repository.logEntry(entry)
            showToast("تم تسجيل $loggedName (${entry.kcal} سعر) ✓")
        }
    }

    fun logSuggestion(suggestion: MealSuggestion) {
        refreshTodayIfRollover()
        val date = _selectedDate.value
        val entries = suggestion.items.map { item ->
            DailyLogEntry(
                date = date,
                foodId = item.food.id,
                foodName = item.food.name,
                emoji = item.food.emoji,
                mealType = suggestion.mealType.id,
                grams = item.grams,
                unitName = item.food.unitName,
                unitGrams = item.food.unitGrams,
                kcal = item.kcal,
                protein = item.protein,
                isEstimated = false
            )
        }
        launchSafely("تعذر تسجيل الوجبة — جرب تاني") {
            repository.logEntries(entries)
            showToast("تم تسجيل \"${suggestion.title}\" (${suggestion.totalKcal} سعر) ✓")
        }
    }

    fun logAiItems(items: List<AiDetectedFoodItem>, successLabel: String? = null) {
        if (items.isEmpty()) return
        refreshTodayIfRollover()
        val date = _selectedDate.value
        launchSafely("تعذر تسجيل الأصناف — جرب تاني") {
            // BUG-09: new foods + their log entries are written in one transaction.
            val pairs = items.map { item ->
                val newFood = if (item.matchedFoodId == null && item.saveToMyFoods) {
                    item.toNewFoodItem()
                } else {
                    null
                }
                newFood to DailyLogEntry(
                    date = date,
                    foodId = item.matchedFoodId,
                    foodName = item.name,
                    emoji = item.emoji,
                    mealType = item.meal.id,
                    grams = item.grams,
                    unitName = item.unitName,
                    unitGrams = item.unitGrams,
                    kcal = item.kcal,
                    protein = item.protein,
                    isEstimated = item.isEstimated
                )
            }
            val totalKcal = pairs.sumOf { it.second.kcal }
            val savedToCatalogCount = repository.logEntriesWithNewFoods(pairs)
            val baseMsg = successLabel ?: "تم تسجيل ${pairs.size} أصناف ($totalKcal سعر)"
            val finalMsg = if (savedToCatalogCount > 0) {
                "$baseMsg وحفظ $savedToCatalogCount في أكلاتي ✓"
            } else {
                if (baseMsg.endsWith("✓")) baseMsg else "$baseMsg ✓"
            }
            showToast(finalMsg)
        }
    }

    // --- Ready-made meals ("وجبات جاهزة") -------------------------------------------------

    fun saveSavedMeal(mealId: Long, name: String, mealType: MealType, items: List<Pair<Long, Int>>) {
        launchSafely("تعذر حفظ الوجبة — جرب تاني") {
            repository.saveSavedMeal(mealId, name, mealType, items)
            showToast(
                if (mealId == 0L) "تم حفظ وجبة «${name.trim()}» ✓ — تقدر تسجلها بضغطة من صفحة اليوم"
                else "تم تحديث وجبة «${name.trim()}» ✓"
            )
        }
    }

    fun deleteSavedMeal(mealId: Long) {
        launchSafely("تعذر حذف الوجبة") {
            repository.deleteSavedMeal(mealId)
            showToast("تم حذف الوجبة الجاهزة")
        }
    }

    fun logSavedMeal(meal: SavedMealUi, mealType: MealType, portions: List<SavedMealPortion>) {
        if (portions.isEmpty()) return
        refreshTodayIfRollover()
        val date = _selectedDate.value
        val totalKcal = portions.sumOf { it.kcal }
        launchSafely("تعذر تسجيل الوجبة — جرب تاني") {
            repository.logSavedMeal(meal.meal.id, date, mealType, portions)
            showToast("تم تسجيل «${meal.meal.name}» ($totalKcal سعر) ✓")
        }
    }

    fun deleteLogEntry(entry: DailyLogEntry) {
        launchSafely("تعذر حذف الوجبة") {
            repository.deleteLogEntry(entry.id)
            showToast(
                message = "تم حذف ${entry.foodName}",
                actionLabel = "تراجع",
                onAction = {
                    launchSafely("تعذر استعادة الوجبة") {
                        repository.restoreLogEntry(entry)
                        showToast("تمت استعادة ${entry.foodName} ✓")
                    }
                }
            )
        }
    }

    fun saveFood(food: FoodItem) {
        launchSafely("تعذر حفظ الأكلة — جرب تاني") {
            val isNew = food.id == 0L
            repository.saveFood(food)
            showToast(if (isNew) "تمت إضافة ${food.name} لأكلاتك ✓" else "تم تحديث ${food.name} ✓")
        }
    }

    fun deleteFood(food: FoodItem) {
        launchSafely("تعذر حذف الأكلة") {
            repository.deleteFood(food.id)
            showToast("تم حذف ${food.name} من أكلاتك")
        }
    }

    fun toggleFoodFavorite(food: FoodItem) {
        launchSafely("تعذر تحديث المفضلة") {
            repository.toggleFoodFavorite(food)
        }
    }

    // BUG-08: both actions compute the new value inside the database/DataStore, never from a
    // possibly-stale uiState snapshot, so fast repeated taps are all counted.
    fun adjustWater(delta: Int) {
        refreshTodayIfRollover()
        val date = _selectedDate.value
        launchSafely("تعذر تحديث أكواب المياه") {
            repository.adjustWaterCups(date, delta)
        }
    }

    // BUG-03: direct droplet tap sets an exact cup count instead of applying a stale delta.
    fun setWater(cups: Int) {
        refreshTodayIfRollover()
        val date = _selectedDate.value
        launchSafely("تعذر تحديث أكواب المياه") {
            repository.setWaterCups(date, cups)
        }
    }

    fun toggleBigVisualMode() {
        launchSafely {
            val next = repository.toggleBigVisualMode()
            showToast(if (next) "تم تفعيل وضع الأيقونات الكبيرة" else "تم الرجوع للوضع العادي")
        }
    }

    fun setBigVisualMode(enabled: Boolean) {
        launchSafely { repository.setBigVisualMode(enabled) }
    }

    fun setShowProtein(show: Boolean) {
        launchSafely { repository.setShowProtein(show) }
    }

    fun setShowWater(show: Boolean) {
        launchSafely { repository.setShowWater(show) }
    }

    fun saveGoals(kcal: Int, protein: Int) {
        launchSafely("تعذر حفظ الأهداف — جرب تاني") {
            repository.updateGoals(kcal, protein)
            _settingsDraft.update { it.copy(kcalGoalText = null, proteinGoalText = null) }
            showToast("تم حفظ أهدافك اليومية ($kcal سعر • $protein جم بروتين) ✓")
        }
    }

    fun applyCalculatorGoals(
        gender: String,
        age: Int,
        weightKg: Float,
        heightCm: Float,
        activity: String,
        goal: String,
        weeklyRateKg: Float,
        targetKcal: Int,
        targetProtein: Int
    ) {
        launchSafely("تعذر تطبيق الأهداف المحسوبة — جرب تاني") {
            repository.updateCalculatorParams(gender, age, weightKg, heightCm, activity, goal, weeklyRateKg)
            repository.updateGoals(targetKcal, targetProtein)
            _settingsDraft.update {
                it.copy(
                    kcalGoalText = null,
                    proteinGoalText = null,
                    calcGender = null,
                    calcAgeText = null,
                    calcWeightText = null,
                    calcHeightText = null,
                    calcActivity = null,
                    calcGoal = null,
                    calcWeeklyRateKg = null
                )
            }
            showToast("تم تطبيق الهدف المحسوب: $targetKcal سعر و$targetProtein جم بروتين ✓")
        }
    }

    fun selectAiProvider(provider: AiProviderType) {
        _settingsDraft.update { it.copy(aiProvider = provider) }
        _aiState.update { it.copy(apiTestState = ApiTestState.Idle) }
        launchSafely("تعذر تغيير مزود الذكاء الاصطناعي") {
            repository.updateAiProvider(provider)
        }
    }

    fun saveGeminiConfig(apiKey: String, model: String) {
        val cleanModel = model.trim().ifEmpty { UserSettings.DEFAULT_GEMINI_MODEL }
        if (!UserSettings.isValidGeminiModel(cleanModel)) {
            showToast("اسم الموديل غير صالح — استخدم حروف إنجليزية وأرقام فقط مثل ${UserSettings.DEFAULT_GEMINI_MODEL}", isError = true)
            return
        }
        launchSafely("تعذر حفظ إعدادات الذكاء الاصطناعي — جرب تاني") {
            val keySaved = repository.updateGeminiConfig(apiKey, cleanModel)
            if (!keySaved) {
                // BUG-05: keep the draft so the user doesn't lose what they typed.
                showToast(KEY_NOT_SAVED_MSG, isError = true)
                return@launchSafely
            }
            _settingsDraft.update { it.copy(aiProvider = null, apiKeyText = null, modelText = null) }
            _aiState.update { it.copy(apiTestState = ApiTestState.Idle) }
            showToast("تم حفظ إعدادات Gemini المشفّرة على جهازك ✓")
        }
    }

    fun testGeminiApiKey(apiKey: String, model: String) {
        val cleanKey = apiKey.trim()
        val cleanModel = model.trim().ifEmpty { UserSettings.DEFAULT_GEMINI_MODEL }
        if (!UserSettings.isValidGeminiModel(cleanModel)) {
            val msg = "اسم الموديل غير صالح — استخدم حروف إنجليزية وأرقام فقط مثل ${UserSettings.DEFAULT_GEMINI_MODEL}"
            _aiState.update { it.copy(apiTestState = ApiTestState.Error(msg)) }
            showToast(msg, isError = true)
            return
        }
        testKeyJob?.cancel()
        // BUG-03: test the key FIRST and only save it when it works, so a typo never
        // overwrites a previously working key. On failure the draft stays for editing.
        testKeyJob = launchSafely("تعذر حفظ إعدادات الذكاء الاصطناعي — جرب تاني") {
            _aiState.update { it.copy(apiTestState = ApiTestState.Testing) }
            val result = geminiService.testApiKey(cleanKey, cleanModel)
            result.onSuccess { msg ->
                val keySaved = repository.updateGeminiConfig(cleanKey, cleanModel)
                if (keySaved) {
                    _settingsDraft.update { it.copy(aiProvider = null, apiKeyText = null, modelText = null) }
                    _aiState.update { it.copy(apiTestState = ApiTestState.Success("$msg — وتم حفظه")) }
                    showToast("$msg — وتم حفظه")
                } else {
                    _aiState.update { it.copy(apiTestState = ApiTestState.Error(KEY_NOT_SAVED_MSG)) }
                    showToast(KEY_NOT_SAVED_MSG, isError = true)
                }
            }.onFailure { err ->
                val msg = err.message ?: "فشل اختبار المفتاح"
                _aiState.update { it.copy(apiTestState = ApiTestState.Error(msg)) }
                showToast(msg, isError = true)
            }
        }
    }

    fun saveCustomAiConfig(baseUrl: String, apiKey: String, model: String) {
        val cleanBase = UserSettings.normalizeCustomBaseUrl(baseUrl)
        val cleanModel = model.trim()
        if (cleanBase.isNotEmpty() && !UserSettings.isValidCustomBaseUrl(cleanBase)) {
            showToast("رابط الـ API غير صالح — لازم يبدأ بـ https:// (مثلاً https://api.openai.com/v1)", isError = true)
            return
        }
        if (cleanModel.isNotEmpty() && !UserSettings.isValidCustomModel(cleanModel)) {
            showToast("اسم الموديل غير صالح — استخدم حروف إنجليزية وأرقام فقط", isError = true)
            return
        }
        launchSafely("تعذر حفظ إعدادات المزود المخصص — جرب تاني") {
            val keySaved = repository.updateCustomAiConfig(cleanBase, apiKey, cleanModel)
            if (!keySaved) {
                showToast(KEY_NOT_SAVED_MSG, isError = true)
                return@launchSafely
            }
            _settingsDraft.update {
                it.copy(
                    aiProvider = null,
                    customBaseUrlText = null,
                    customApiKeyText = null,
                    customModelText = null
                )
            }
            _aiState.update { it.copy(apiTestState = ApiTestState.Idle) }
            showToast("تم حفظ إعدادات المزود المخصص المشفّرة على جهازك ✓")
        }
    }

    fun testCustomAiConfig(baseUrl: String, apiKey: String, model: String) {
        val cleanBase = UserSettings.normalizeCustomBaseUrl(baseUrl)
        val cleanKey = apiKey.trim()
        val cleanModel = model.trim()
        if (!UserSettings.isValidCustomBaseUrl(cleanBase)) {
            val msg = "رابط الـ API غير صالح — لازم يبدأ بـ https:// (مثلاً https://api.openai.com/v1)"
            _aiState.update { it.copy(apiTestState = ApiTestState.Error(msg)) }
            showToast(msg, isError = true)
            return
        }
        if (!UserSettings.isValidCustomModel(cleanModel)) {
            val msg = "اكتب اسم الموديل بشكل صحيح (مثلاً gpt-4o-mini)"
            _aiState.update { it.copy(apiTestState = ApiTestState.Error(msg)) }
            showToast(msg, isError = true)
            return
        }
        testKeyJob?.cancel()
        testKeyJob = launchSafely("تعذر حفظ إعدادات المزود المخصص — جرب تاني") {
            _aiState.update { it.copy(apiTestState = ApiTestState.Testing) }
            val result = geminiService.testCustomApiConfig(cleanBase, cleanKey, cleanModel)
            result.onSuccess { msg ->
                val keySaved = repository.updateCustomAiConfig(cleanBase, cleanKey, cleanModel)
                if (keySaved) {
                    _settingsDraft.update {
                        it.copy(
                            aiProvider = null,
                            customBaseUrlText = null,
                            customApiKeyText = null,
                            customModelText = null
                        )
                    }
                    _aiState.update { it.copy(apiTestState = ApiTestState.Success("$msg — وتم حفظه")) }
                    showToast("$msg — وتم حفظه")
                } else {
                    _aiState.update { it.copy(apiTestState = ApiTestState.Error(KEY_NOT_SAVED_MSG)) }
                    showToast(KEY_NOT_SAVED_MSG, isError = true)
                }
            }.onFailure { err ->
                val msg = err.message ?: "فشل اختبار الاتصال"
                _aiState.update { it.copy(apiTestState = ApiTestState.Error(msg)) }
                showToast(msg, isError = true)
            }
        }
    }

    fun autoFillFoodWithAi(foodName: String, onSuccess: (AiAutoFillResult) -> Unit) {
        val settings = uiState.value.settings
        if (!settings.hasActiveAiConfig) {
            showToast("أضف إعدادات الذكاء الاصطناعي من الإعدادات لتفعيل الملء التلقائي", isError = true)
            return
        }
        val cleanName = foodName.trim()
        if (cleanName.isEmpty()) {
            showToast("اكتب اسم الأكلة الأول (مثلاً: كشري أو محشي)", isError = true)
            return
        }
        autoFillJob?.cancel()
        autoFillJob = viewModelScope.launch {
            _aiState.update { it.copy(isAutoFillingFood = true) }
            try {
                val result = geminiService.autoFillFood(settings, cleanName)
                if (!isActive) return@launch
                _aiState.update { it.copy(isAutoFillingFood = false) }
                result.onSuccess { filled ->
                    onSuccess(filled)
                    showToast("تم ملء القيم الغذائية تلقائياً — راجعها واضغط حفظ ✓")
                }.onFailure { err ->
                    showToast(err.message ?: "تعذر الملء التلقائي حالياً", isError = true)
                }
            } catch (e: CancellationException) {
                _aiState.update { it.copy(isAutoFillingFood = false) }
                throw e
            }
        }
    }

    fun cancelAutoFillFood() {
        autoFillJob?.cancel()
        autoFillJob = null
        _aiState.update { it.copy(isAutoFillingFood = false) }
    }

    fun requestAiMealSuggestions() {
        val state = uiState.value
        val settings = state.settings
        if (!settings.hasActiveAiConfig) {
            showToast("أضف إعدادات الذكاء الاصطناعي من الإعدادات لتفعيل الاقتراحات الذكية", isError = true)
            return
        }
        suggestionsJob?.cancel()
        suggestionsJob = viewModelScope.launch {
            _aiState.update { it.copy(isLoadingAiSuggestions = true) }
            try {
                val result = geminiService.suggestMealsWithAi(
                    settings = settings,
                    remainingKcal = state.remainingKcal.coerceAtLeast(150),
                    remainingProtein = state.remainingProtein,
                    mealFilter = state.suggestionMealFilter,
                    savedFoods = state.foods
                )
                if (!isActive) return@launch
                result.onSuccess { ideas ->
                    _aiState.update { it.copy(isLoadingAiSuggestions = false, aiMealIdeas = ideas) }
                    showToast("جهّزتلك اقتراحين عمليين بالذكاء الاصطناعي ✨")
                }.onFailure { err ->
                    _aiState.update { it.copy(isLoadingAiSuggestions = false) }
                    showToast(err.message ?: "تعذر جلب اقتراحات الذكاء الاصطناعي", isError = true)
                }
            } catch (e: CancellationException) {
                _aiState.update { it.copy(isLoadingAiSuggestions = false) }
                throw e
            }
        }
    }

    fun analyzeVoiceOrTextMeal(audioBase64: String? = null, textDescription: String? = null) {
        val state = uiState.value
        val settings = state.settings
        if (!settings.hasActiveAiConfig) {
            showToast("أضف إعدادات الذكاء الاصطناعي من الإعدادات الأول", isError = true)
            return
        }
        voiceJob?.cancel()
        voiceJob = viewModelScope.launch {
            _aiState.update { it.copy(isAnalyzingVoice = true) }
            try {
                val result = geminiService.parseVoiceOrTextMeal(
                    settings = settings,
                    audioBase64 = audioBase64,
                    textDescription = textDescription,
                    savedFoods = state.foods
                )
                if (!isActive) return@launch
                result.onSuccess { items ->
                    _aiState.update { it.copy(isAnalyzingVoice = false, voiceDetectedItems = items) }
                }.onFailure { err ->
                    _aiState.update { it.copy(isAnalyzingVoice = false) }
                    showToast(err.message ?: "تعذر تحليل الصوت", isError = true)
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun updateVoiceDetectedItems(items: List<AiDetectedFoodItem>) {
        _aiState.update { it.copy(voiceDetectedItems = items) }
    }

    fun clearVoiceDetectedItems() {
        voiceJob?.cancel()
        voiceJob = null
        _aiState.update { it.copy(voiceDetectedItems = emptyList(), isAnalyzingVoice = false) }
    }

    fun analyzeMealPhoto(jpegBase64: String) {
        val state = uiState.value
        val settings = state.settings
        if (!settings.hasActiveAiConfig) {
            showToast("أضف إعدادات الذكاء الاصطناعي من الإعدادات الأول", isError = true)
            return
        }
        photoJob?.cancel()
        photoJob = viewModelScope.launch {
            _aiState.update { it.copy(isAnalyzingPhoto = true) }
            try {
                val result = geminiService.analyzeMealPhoto(
                    settings = settings,
                    jpegBase64 = jpegBase64,
                    savedFoods = state.foods
                )
                if (!isActive) return@launch
                result.onSuccess { items ->
                    _aiState.update { it.copy(isAnalyzingPhoto = false, photoDetectedItems = items) }
                }.onFailure { err ->
                    _aiState.update { it.copy(isAnalyzingPhoto = false) }
                    showToast(err.message ?: "تعذر تحليل الصورة", isError = true)
                }
            } catch (e: CancellationException) {
                throw e
            }
        }
    }

    fun updatePhotoDetectedItems(items: List<AiDetectedFoodItem>) {
        _aiState.update { it.copy(photoDetectedItems = items) }
    }

    fun clearPhotoDetectedItems() {
        photoJob?.cancel()
        photoJob = null
        _aiState.update { it.copy(photoDetectedItems = emptyList(), isAnalyzingPhoto = false) }
    }

    fun clearSelectedDayLog() {
        val date = _selectedDate.value
        launchSafely("تعذر مسح سجل اليوم") {
            repository.clearLogsForDate(date)
            showToast("تم مسح سجل ${DateUtils.formatFriendlyArabicDate(date)}")
        }
    }

    fun resetDefaultFoods() {
        launchSafely("تعذر استعادة الأكلات الافتراضية") {
            repository.resetDefaultFoods()
            showToast("تمت استعادة كتالوج الأكلات المصرية الافتراضية ✓")
        }
    }

    suspend fun exportBackupJson(): String = repository.exportBackupJson()

    fun importBackupJson(rawJson: String) {
        launchSafely("تعذر استعادة النسخة الاحتياطية") {
            repository.importBackupJson(rawJson)
                .onSuccess { msg -> showToast(msg) }
                .onFailure { err ->
                    val detail = (err as? IllegalArgumentException)?.message
                    showToast(
                        detail ?: "ملف النسخة الاحتياطية غير صالح — تأكد إنه ملف أكلتي (.json)",
                        isError = true
                    )
                }
        }
    }

    private data class Penta<A, B, C, D, E>(
        val first: A,
        val second: B,
        val third: C,
        val fourth: D,
        val fifth: E
    )

    companion object {
        private const val KEY_NOT_SAVED_MSG =
            "مقدرتش أحفظ المفتاح مشفّر على الجهاز ده — جرب تاني أو أعد تشغيل التطبيق"
    }

    class Factory(private val repository: AklatyRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AklatyViewModel(repository) as T
        }
    }
}
