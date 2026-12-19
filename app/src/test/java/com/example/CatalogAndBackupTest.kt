package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AklatyDatabase
import com.example.data.local.SettingsStore
import com.example.data.model.AiProviderType
import com.example.data.model.EgyptianFoodCatalog
import com.example.data.model.FoodItem
import com.example.data.model.MealType
import com.example.data.repository.AklatyRepository
import com.example.util.ArabicTextUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CatalogAndBackupTest {

    private lateinit var context: Context
    private lateinit var database: AklatyDatabase
    private lateinit var settingsStore: SettingsStore
    private lateinit var repository: AklatyRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AklatyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        settingsStore = SettingsStore(context)
        repository = AklatyRepository(database, settingsStore)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun catalog_hasAtLeast250UniqueItemsAndSugarAdjustableDrinks() {
        val catalog = EgyptianFoodCatalog.allFoods()
        assertTrue("Expected >= 250 Egyptian foods, found ${catalog.size}", catalog.size >= 250)

        val normalizedNames = catalog.map { ArabicTextUtils.normalizeForSearch(it.name) }
        assertEquals(
            "Catalog must not contain duplicate normalized Arabic food names",
            normalizedNames.size,
            normalizedNames.toSet().size
        )

        val sugarDrinks = catalog.filter { it.isSugarAdjustable }
        assertTrue("Expected at least 15 sugar-adjustable drinks, found ${sugarDrinks.size}", sugarDrinks.size >= 15)
        assertTrue("All catalog items must have realistic per-100g kcal", catalog.all { it.kcal100 in 0..900 })
        assertTrue("All catalog items must have realistic unit grams", catalog.all { it.unitGrams in 5..500 })
    }

    @Test
    fun ensureStarterFoodsSeeded_upgradesExistingInstallWithoutDuplicatesOrOverwritingUserFoods() = runTest {
        // Simulate an existing install with catalogVersion = 0, one original staple customized by user,
        // and one custom user food.
        settingsStore.setCatalogVersion(0)
        repository.saveFood(
            FoodItem(
                name = "فول مدمس سادة",
                emoji = "🫘",
                kcal100 = 123, // user edited value — MUST NOT be overwritten!
                protein100 = 8.0f,
                unitName = "طبق",
                unitGrams = 180,
                mealsCsv = "breakfast",
                isFavorite = true,
                usageCount = 42
            )
        )
        repository.saveFood(
            FoodItem(
                name = "أكلتي السرية الخاصة",
                emoji = "🍲",
                kcal100 = 210,
                protein100 = 15.0f,
                unitName = "طبق",
                unitGrams = 200,
                mealsCsv = "lunch"
            )
        )

        repository.ensureStarterFoodsSeeded()
        val afterFirstUpgrade = repository.foodsFlow.first()

        // Should have: full catalog + 1 custom food, and zero duplicate "فول مدمس سادة"
        assertEquals(EgyptianFoodCatalog.allFoods().size + 1, afterFirstUpgrade.size)
        val userFoul = afterFirstUpgrade.filter { it.name == "فول مدمس سادة" }
        assertEquals(1, userFoul.size)
        assertEquals(123, userFoul.single().kcal100)
        assertEquals(42, userFoul.single().usageCount)
        assertTrue(afterFirstUpgrade.any { it.name == "أكلتي السرية الخاصة" })

        // Calling again must be a no-op (even if user deletes a catalog food afterward).
        val tea = afterFirstUpgrade.first { it.isSugarAdjustable }
        repository.deleteFood(tea.id)
        repository.ensureStarterFoodsSeeded()
        val afterSecondCall = repository.foodsFlow.first()
        assertEquals(EgyptianFoodCatalog.allFoods().size, afterSecondCall.size)
        assertFalse(afterSecondCall.any { it.id == tea.id })
    }

    @Test
    fun backupExportAndImport_neverExportsKeysAndPreservesRateAndSugarFlag() = runTest {
        settingsStore.updateGeminiConfig("AIza-SECRET-GEMINI-KEY", "gemini-3.8-flash")
        settingsStore.updateCustomAiConfig("https://openrouter.ai/api/v1", "sk-SECRET-CUSTOM-KEY", "gpt-4o-mini")
        settingsStore.updateCalculatorParams("male", 30, 80f, 175f, "moderate", "lose", weeklyRateKg = 0.75f)
        repository.saveFood(
            FoodItem(
                name = "شاي اختبار",
                emoji = "🫖",
                kcal100 = 1,
                protein100 = 0f,
                unitName = "كوباية",
                unitGrams = 200,
                mealsCsv = "breakfast",
                isSugarAdjustable = true
            )
        )

        val json = repository.exportBackupJson()
        assertFalse("Gemini key must NEVER be exported", json.contains("AIza-SECRET-GEMINI-KEY"))
        assertFalse("Custom API key must NEVER be exported", json.contains("sk-SECRET-CUSTOM-KEY"))
        assertTrue(json.contains("\"calcWeeklyRateKg\""))
        assertTrue(json.contains("\"isSugarAdjustable\": true"))

        val restore = repository.importBackupJson(json)
        assertTrue(restore.isSuccess)
        val restoredFood = repository.foodsFlow.first().first { it.name == "شاي اختبار" }
        assertTrue(restoredFood.isSugarAdjustable)
        val snap = settingsStore.getSnapshot()
        assertEquals(0.75f, snap.calcWeeklyRateKg, 0.001f)
        assertEquals(AiProviderType.OPENAI_COMPATIBLE, snap.aiProvider)
        assertEquals("sk-SECRET-CUSTOM-KEY", snap.customAiApiKey)
        assertEquals("AIza-SECRET-GEMINI-KEY", snap.geminiApiKey)
    }

    @Test
    fun importBackup_supportsLegacyV1DefaultsAndRejectsFutureVersionsAndKeepsMealsOnEmptyArray() = runTest {
        val foodId = repository.saveFood(
            FoodItem(
                name = "عدس",
                emoji = "🥣",
                kcal100 = 116,
                protein100 = 9f,
                unitName = "طبق",
                unitGrams = 150,
                mealsCsv = "lunch"
            )
        )
        repository.saveSavedMeal(0L, "غدا", MealType.LUNCH, listOf(foodId to 150))

        // 1. Future backup version must be rejected without wiping data.
        val futureJson = """{"app":"Aklaty","version":99,"foods":[]}"""
        val futureRes = repository.importBackupJson(futureJson)
        assertTrue(futureRes.isFailure)
        assertEquals(1, repository.savedMealsFlow.first().size)

        // 2. Old v2 backup with empty meals array & without calcWeeklyRateKg: defaults rate to 0.5 and keeps saved meals.
        val legacyJson = """
            {
              "app": "Aklaty",
              "version": 2,
              "settings": {
                "dailyCalorieGoal": 1900,
                "dailyProteinGoal": 100
              },
              "foods": [
                {"id": 10, "name": "عدس", "emoji": "🥣", "kcal100": 116, "protein100": 9.0, "unitName": "طبق", "unitGrams": 150, "mealsCsv": "lunch"}
              ],
              "logs": [],
              "water": [],
              "meals": []
            }
        """.trimIndent()
        val legacyRes = repository.importBackupJson(legacyJson)
        assertTrue(legacyRes.isSuccess)
        assertEquals(0.5f, settingsStore.getSnapshot().calcWeeklyRateKg, 0.001f)
        assertEquals(1, repository.savedMealsFlow.first().size)
    }
}
