package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.RestaurantMenu
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.RestaurantMenu
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.model.FoodItem
import com.example.data.model.SavedMealUi
import com.example.data.repository.AklatyRepository
import java.io.ByteArrayOutputStream
import com.example.ui.components.FloatingToastHost
import com.example.ui.screens.AddEditFoodModal
import com.example.ui.screens.LogFoodBottomSheet
import com.example.ui.screens.LogSavedMealSheet
import com.example.ui.screens.MyFoodsModeToggle
import com.example.ui.screens.MyFoodsScreen
import com.example.ui.screens.SavedMealEditorSheet
import com.example.ui.screens.SavedMealsListScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SnapToLogModal
import com.example.ui.screens.SuggestionsScreen
import com.example.ui.screens.TodayScreen
import com.example.ui.screens.VoiceToLogModal
import com.example.ui.theme.LocalAklatyColors
import com.example.util.ArabicTtsHelper
import com.example.util.DateUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

private data class NavTabSpec(
    val tab: AklatyTab,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
)

@Composable
fun AklatyApp(
    viewModel: AklatyViewModel,
    ttsHelper: ArabicTtsHelper
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()
    val currentTab by viewModel.currentTab.collectAsStateWithLifecycle()
    val toast by viewModel.toast.collectAsStateWithLifecycle()
    val settingsDraft by viewModel.settingsDraft.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Modal state — BUG-07: rememberSaveable so open sheets survive rotation and the
    // process being killed while the camera app is in front. Foods are saved by id and
    // resolved from the live list (FoodItem itself is not Parcelable).
    var loggingFoodId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingFoodId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showAddFoodModal by rememberSaveable { mutableStateOf(false) }
    var showVoiceModal by rememberSaveable { mutableStateOf(false) }
    var showSnapModal by rememberSaveable { mutableStateOf(false) }
    val loggingFood: FoodItem? = loggingFoodId?.let { id -> state.foods.firstOrNull { it.id == id } }
    val editingFood: FoodItem? = editingFoodId?.let { id -> state.foods.firstOrNull { it.id == id } }

    // Ready-made meals ("وجبات جاهزة") — same saveable-by-id pattern as foods above.
    val savedMeals by viewModel.savedMeals.collectAsStateWithLifecycle()
    var showMealsMode by rememberSaveable { mutableStateOf(false) }
    var loggingMealId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingMealId by rememberSaveable { mutableStateOf<Long?>(null) }
    var showMealEditor by rememberSaveable { mutableStateOf(false) }
    val loggingMeal: SavedMealUi? = loggingMealId?.let { id -> savedMeals.firstOrNull { it.meal.id == id } }
    val editingMeal: SavedMealUi? = editingMealId?.let { id -> savedMeals.firstOrNull { it.meal.id == id } }
    fun openMealEditor(mealId: Long?) {
        editingMealId = mealId
        showMealEditor = true
    }

    // SAF JSON Backup Export & Import launchers
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = viewModel.exportBackupJson()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        } ?: throw IllegalStateException("تعذر فتح الملف للحفظ")
                    }
                }.onSuccess {
                    viewModel.showToast("تم تصدير النسخة الاحتياطية (.json) بنجاح ✓")
                }.onFailure {
                    viewModel.showToast("تعذر حفظ ملف النسخة الاحتياطية", isError = true)
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            val maxBytes = AklatyRepository.MAX_BACKUP_BYTES
                            val buffer = ByteArray(8192)
                            val out = ByteArrayOutputStream()
                            var total = 0
                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                total += read
                                if (total > maxBytes) {
                                    throw IllegalArgumentException(
                                        "حجم ملف النسخة الاحتياطية كبير جداً (الحد الأقصى 5 ميجابايت)"
                                    )
                                }
                                out.write(buffer, 0, read)
                            }
                            out.toString(Charsets.UTF_8.name())
                        } ?: throw IllegalStateException("تعذر قراءة الملف")
                    }
                }.onSuccess { content ->
                    viewModel.importBackupJson(content)
                }.onFailure { err ->
                    viewModel.showToast(
                        err.message ?: "تعذر قراءة ملف النسخة الاحتياطية",
                        isError = true
                    )
                }
            }
        }
    }

    // Return to Today tab on system back press when on secondary tabs
    BackHandler(enabled = currentTab != AklatyTab.TODAY) {
        viewModel.selectTab(AklatyTab.TODAY)
    }

    val navTabs = remember {
        listOf(
            NavTabSpec(AklatyTab.TODAY, R.string.tab_today, Icons.Rounded.Today, Icons.Outlined.Today, "nav_today"),
            NavTabSpec(AklatyTab.MY_FOODS, R.string.tab_my_foods, Icons.Rounded.RestaurantMenu, Icons.Outlined.RestaurantMenu, "nav_foods"),
            NavTabSpec(AklatyTab.SUGGESTIONS, R.string.tab_suggestions, Icons.Rounded.AutoAwesome, Icons.Outlined.AutoAwesome, "nav_suggestions"),
            NavTabSpec(AklatyTab.SETTINGS, R.string.tab_settings, Icons.Rounded.Settings, Icons.Outlined.Settings, "nav_settings")
        )
    }

    fun speakArabic(text: String) {
        ttsHelper.speak(text) { fallbackMsg ->
            viewModel.showToast(fallbackMsg, isError = false)
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isWideScreen = maxWidth >= 720.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    AklatyTopHeader(
                        bigVisualMode = state.settings.bigVisualMode,
                        onToggleBigMode = { viewModel.toggleBigVisualMode() }
                    )
                },
                bottomBar = {
                    if (!isWideScreen) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 4.dp,
                            windowInsets = WindowInsets.navigationBars
                        ) {
                            navTabs.forEach { item ->
                                val selected = currentTab == item.tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(item.tab) },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = stringResource(item.labelRes)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(item.labelRes),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        selectedTextColor = MaterialTheme.colorScheme.primary,
                                        indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                    ),
                                    modifier = Modifier.testTag(item.tag)
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        if (isWideScreen) {
                            NavigationRail(
                                containerColor = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxHeight()
                            ) {
                                Spacer(modifier = Modifier.padding(top = 12.dp))
                                navTabs.forEach { item ->
                                    val selected = currentTab == item.tab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { viewModel.selectTab(item.tab) },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                                contentDescription = stringResource(item.labelRes)
                                            )
                                        },
                                        label = { Text(stringResource(item.labelRes)) },
                                        colors = NavigationRailItemDefaults.colors(
                                            selectedIconColor = MaterialTheme.colorScheme.primary,
                                            selectedTextColor = MaterialTheme.colorScheme.primary,
                                            indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                        ),
                                        modifier = Modifier.testTag(item.tag)
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Crossfade(
                                targetState = currentTab,
                                label = "tab_crossfade",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 680.dp)
                            ) { tab ->
                                when (tab) {
                                    AklatyTab.TODAY -> TodayScreen(
                                        state = state,
                                        onSelectDate = { viewModel.selectDate(it) },
                                        onShiftDate = { viewModel.shiftDate(it) },
                                        onSpeakRemaining = {
                                            val speech = if (state.remainingKcal >= 0) {
                                                "باقي لك ${state.remainingKcal} سعر حراري من أصل ${state.settings.dailyCalorieGoal} سعر. استهلكت لحد دلوقتي ${state.consumedKcal} سعر."
                                            } else {
                                                "تجاوزت هدفك اليومي بـ ${abs(state.remainingKcal)} سعر حراري. إجمالي النهاردة ${state.consumedKcal} سعر."
                                            }
                                            speakArabic(speech)
                                        },
                                        onAdjustWater = { viewModel.adjustWater(it) },
                                        onSetWater = { viewModel.setWater(it) },
                                        onQuickFoodClick = { food -> loggingFoodId = food.id },
                                        savedMeals = savedMeals,
                                        onSavedMealClick = { meal -> loggingMealId = meal.meal.id },
                                        onManageSavedMeals = {
                                            showMealsMode = true
                                            viewModel.selectTab(AklatyTab.MY_FOODS)
                                        },
                                        onOpenVoiceLog = {
                                            viewModel.clearVoiceDetectedItems()
                                            showVoiceModal = true
                                        },
                                        onOpenSnapLog = {
                                            viewModel.clearPhotoDetectedItems()
                                            showSnapModal = true
                                        },
                                        onOpenSettingsForAi = { viewModel.selectTab(AklatyTab.SETTINGS) },
                                        onOpenMyFoods = {
                                            showMealsMode = false
                                            viewModel.selectTab(AklatyTab.MY_FOODS)
                                        },
                                        onDeleteLogEntry = { viewModel.deleteLogEntry(it) }
                                    )

                                    AklatyTab.MY_FOODS -> Column(modifier = Modifier.fillMaxSize()) {
                                        MyFoodsModeToggle(
                                            showMeals = showMealsMode,
                                            foodsCount = state.foods.size,
                                            mealsCount = savedMeals.size,
                                            onSelect = { showMealsMode = it }
                                        )
                                        Box(modifier = Modifier.weight(1f)) {
                                            if (showMealsMode) {
                                                SavedMealsListScreen(
                                                    meals = savedMeals,
                                                    hasFoods = state.foods.isNotEmpty(),
                                                    bigVisualMode = state.settings.bigVisualMode,
                                                    onMealClick = { meal -> loggingMealId = meal.meal.id },
                                                    onEditMeal = { meal -> openMealEditor(meal.meal.id) },
                                                    onAddMeal = { openMealEditor(null) }
                                                )
                                            } else {
                                                MyFoodsScreen(
                                                    foods = state.foods,
                                                    bigVisualMode = state.settings.bigVisualMode,
                                                    onFoodClick = { food -> loggingFoodId = food.id },
                                                    onEditFoodClick = { food ->
                                                        editingFoodId = food.id
                                                        showAddFoodModal = true
                                                    },
                                                    onAddFoodClick = {
                                                        editingFoodId = null
                                                        showAddFoodModal = true
                                                    },
                                                    onToggleFavorite = { viewModel.toggleFoodFavorite(it) }
                                                )
                                            }
                                        }
                                    }

                                    AklatyTab.SUGGESTIONS -> SuggestionsScreen(
                                        state = state,
                                        aiState = aiState,
                                        onSelectMealFilter = { viewModel.setSuggestionMealFilter(it) },
                                        onLogOfflineSuggestion = { viewModel.logSuggestion(it) },
                                        onLogAiMealIdea = { idea ->
                                            viewModel.logAiItems(
                                                items = idea.items,
                                                successLabel = "تم تسجيل \"${idea.title}\" (${idea.totalKcal} سعر) ✓"
                                            )
                                        },
                                        onRequestAiSuggestions = { viewModel.requestAiMealSuggestions() },
                                        onSpeakText = { speakArabic(it) }
                                    )

                                    AklatyTab.SETTINGS -> SettingsScreen(
                                        settings = state.settings,
                                        draft = settingsDraft,
                                        apiTestState = aiState.apiTestState,
                                        onUpdateDraft = { viewModel.updateSettingsDraft(it) },
                                        onSaveGoals = { k, p -> viewModel.saveGoals(k, p) },
                                        onApplyCalculator = { g, a, w, h, act, goal, rate, tk, tp ->
                                            viewModel.applyCalculatorGoals(g, a, w, h, act, goal, rate, tk, tp)
                                        },
                                        onSelectAiProvider = { viewModel.selectAiProvider(it) },
                                        onSaveGeminiConfig = { key, model -> viewModel.saveGeminiConfig(key, model) },
                                        onTestGeminiKey = { key, model -> viewModel.testGeminiApiKey(key, model) },
                                        onSaveCustomAiConfig = { url, key, model -> viewModel.saveCustomAiConfig(url, key, model) },
                                        onTestCustomAiConfig = { url, key, model -> viewModel.testCustomAiConfig(url, key, model) },
                                        onSetBigVisualMode = { viewModel.setBigVisualMode(it) },
                                        onSetShowProtein = { viewModel.setShowProtein(it) },
                                        onSetShowWater = { viewModel.setShowWater(it) },
                                        onExportJsonClick = {
                                            exportLauncher.launch("aklaty_backup_${DateUtils.todayKey()}.json")
                                        },
                                        onImportJsonClick = {
                                            importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                                        },
                                        onClearTodayLog = { viewModel.clearSelectedDayLog() },
                                        selectedDateLabel = DateUtils.formatFriendlyArabicDate(state.selectedDate),
                                        onResetDefaultFoods = { viewModel.resetDefaultFoods() }
                                    )
                                }
                            }
                        }
                    }

                    // Floating Arabic Toast Overlay with optional Undo action (UX-01)
                    FloatingToastHost(
                        toast = toast,
                        onDismiss = { viewModel.dismissToast() },
                        onActionClick = { viewModel.triggerToastAction() },
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }
            }

            // 1. Log Food Bottom-Sheet Modal
            loggingFood?.let { food ->
                LogFoodBottomSheet(
                    food = food,
                    bigVisualMode = state.settings.bigVisualMode,
                    onConfirmLog = { grams, meal, sugarSpoons, sugarSize ->
                        viewModel.logFood(food, grams, meal, sugarSpoons, sugarSize)
                    },
                    onDismiss = { loggingFoodId = null }
                )
            }

            // 1b. Log a ready-made meal (amounts editable before logging)
            loggingMeal?.let { meal ->
                LogSavedMealSheet(
                    meal = meal,
                    bigVisualMode = state.settings.bigVisualMode,
                    onConfirmLog = { mealType, portions -> viewModel.logSavedMeal(meal, mealType, portions) },
                    onEdit = {
                        loggingMealId = null
                        openMealEditor(meal.meal.id)
                    },
                    onDismiss = { loggingMealId = null }
                )
            }

            // 1c. Create / edit a ready-made meal
            // BUG-02: after process death the lists load a moment later — wait for the meal being
            // edited so the sheet never starts in "new meal" mode and discards restored edits.
            if (showMealEditor && (editingMealId == null || editingMeal != null)) {
                SavedMealEditorSheet(
                    existing = editingMeal,
                    foods = state.foods,
                    onSave = { id, name, mealType, items -> viewModel.saveSavedMeal(id, name, mealType, items) },
                    onDelete = { id -> viewModel.deleteSavedMeal(id) },
                    onDismiss = {
                        showMealEditor = false
                        editingMealId = null
                    }
                )
            }

            // 2. Add / Edit Food Modal
            if (showAddFoodModal && (editingFoodId == null || editingFood != null)) {
                AddEditFoodModal(
                    existingFood = editingFood,
                    usedInMealsCount = editingFood?.let { food ->
                        savedMeals.count { meal -> meal.portions.any { it.food.id == food.id } }
                    } ?: 0,
                    hasGeminiKey = state.settings.hasActiveAiConfig,
                    isAutoFilling = aiState.isAutoFillingFood,
                    onAutoFillClick = { name, onFilled ->
                        viewModel.autoFillFoodWithAi(name, onFilled)
                    },
                    onSaveFood = { viewModel.saveFood(it) },
                    onDeleteFood = { viewModel.deleteFood(it) },
                    onDismiss = {
                        viewModel.cancelAutoFillFood()
                        showAddFoodModal = false
                        editingFoodId = null
                    }
                )
            }

            // 3. Voice-to-Log Modal
            if (showVoiceModal) {
                VoiceToLogModal(
                    isAnalyzing = aiState.isAnalyzingVoice,
                    detectedItems = aiState.voiceDetectedItems,
                    onAnalyzeAudio = { b64 -> viewModel.analyzeVoiceOrTextMeal(audioBase64 = b64) },
                    onAnalyzeText = { text -> viewModel.analyzeVoiceOrTextMeal(textDescription = text) },
                    onUpdateItems = { viewModel.updateVoiceDetectedItems(it) },
                    onConfirmLog = { items -> viewModel.logAiItems(items) },
                    onShowError = { viewModel.showToast(it, isError = true) },
                    onDismiss = {
                        viewModel.clearVoiceDetectedItems()
                        showVoiceModal = false
                    }
                )
            }

            // 4. Snap-to-Log Modal
            if (showSnapModal) {
                SnapToLogModal(
                    isAnalyzing = aiState.isAnalyzingPhoto,
                    detectedItems = aiState.photoDetectedItems,
                    onAnalyzePhotoBase64 = { b64 -> viewModel.analyzeMealPhoto(b64) },
                    onUpdateItems = { viewModel.updatePhotoDetectedItems(it) },
                    onConfirmLog = { items -> viewModel.logAiItems(items) },
                    onShowError = { viewModel.showToast(it, isError = true) },
                    onDismiss = {
                        viewModel.clearPhotoDetectedItems()
                        showSnapModal = false
                    }
                )
            }
        }
    }
}

@Composable
private fun AklatyTopHeader(
    bigVisualMode: Boolean,
    onToggleBigMode: () -> Unit
) {
    val semantic = LocalAklatyColors.current

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "🥣", fontSize = 22.sp)
                }
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = stringResource(R.string.app_tagline),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Header Quick Toggle for Big Visual Mode ("وضع الأيقونات الكبيرة")
            Surface(
                shape = RoundedCornerShape(50),
                color = if (bigVisualMode) MaterialTheme.colorScheme.primary else semantic.tealSoftTint,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (bigVisualMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
                ),
                modifier = Modifier
                    .testTag("header_big_mode_toggle")
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onToggleBigMode)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ZoomIn,
                        contentDescription = stringResource(R.string.big_visual_mode),
                        tint = if (bigVisualMode) Color.White else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.big_visual_mode),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (bigVisualMode) Color.White else MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
