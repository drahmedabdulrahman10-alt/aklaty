package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AklatyDatabase
import com.example.data.local.SettingsStore
import com.example.data.model.FoodItem
import com.example.data.model.MealType
import com.example.data.model.SavedMealPortion
import com.example.data.model.SavedMealUi
import com.example.data.repository.AklatyRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tests for the "ready-made meals" (وجبات جاهزة) feature. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SavedMealsTest {

    private lateinit var context: Context
    private lateinit var database: AklatyDatabase
    private lateinit var repository: AklatyRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AklatyDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AklatyRepository(database, SettingsStore(context))
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun addFood(name: String, kcal100: Int, protein100: Float, unitGrams: Int): Long =
        repository.saveFood(
            FoodItem(
                name = name,
                emoji = "🍽️",
                kcal100 = kcal100,
                protein100 = protein100,
                unitName = "طبق",
                unitGrams = unitGrams,
                mealsCsv = "lunch"
            )
        )

    private suspend fun resolvedMeals(): List<SavedMealUi> {
        val foodsById = repository.foodsFlow.first().associateBy { it.id }
        return repository.savedMealsFlow.first().map { SavedMealUi.resolve(it, foodsById) }
    }

    @Test
    fun saveMeal_thenLogWithEditedAmounts_logsEveryFoodAtomically() = runTest {
        val lentils = addFood("عدس اختبار", 116, 9.0f, 150)
        val bread = addFood("عيش اختبار", 262, 9.8f, 64)

        val mealId = repository.saveSavedMeal(
            mealId = 0L,
            name = "  غدا العدس  ",
            mealType = MealType.LUNCH,
            items = listOf(lentils to 150, bread to 64)
        )

        val meal = resolvedMeals().single()
        assertEquals(mealId, meal.meal.id)
        assertEquals("غدا العدس", meal.meal.name)
        assertEquals(listOf(lentils, bread), meal.portions.map { it.food.id })
        // 150 g lentils (174) + 64 g bread (168)
        assertEquals(174 + 168, meal.totalKcal)

        // User doubles the bread before logging.
        val edited = meal.portions.map { if (it.food.id == bread) it.copy(grams = 128) else it }
        repository.logSavedMeal(mealId, "2026-11-23", MealType.DINNER, edited)

        val logs = repository.observeLogsForDate("2026-11-23").first()
        assertEquals(2, logs.size)
        assertEquals(174 + 335, logs.sumOf { it.kcal })
        assertTrue(logs.all { it.mealType == MealType.DINNER.id })
        assertEquals(1, repository.savedMealsFlow.first().single().meal.usageCount)
        assertTrue(repository.foodsFlow.first().all { it.usageCount == 1 })
    }

    @Test
    fun editMeal_replacesItemsAndDeleteCascades() = runTest {
        val a = addFood("أ", 100, 5f, 100)
        val b = addFood("ب", 200, 5f, 100)
        val mealId = repository.saveSavedMeal(0L, "وجبة", MealType.BREAKFAST, listOf(a to 100, b to 100))

        repository.saveSavedMeal(mealId, "وجبة معدلة", MealType.SNACK, listOf(b to 50))
        val meal = resolvedMeals().single()
        assertEquals("وجبة معدلة", meal.meal.name)
        assertEquals(MealType.SNACK, meal.meal.meal)
        assertEquals(listOf(SavedMealPortion(meal.portions.single().food, 50)), meal.portions)

        repository.deleteSavedMeal(mealId)
        assertTrue(repository.savedMealsFlow.first().isEmpty())
        assertTrue(database.savedMealDao().getAllItems().isEmpty())
    }

    @Test
    fun backupRoundTrip_restoresMealsLinkedToNewFoodIds() = runTest {
        val lentils = addFood("عدس اختبار", 116, 9.0f, 150)
        val chips = addFood("شيبسي", 536, 7.0f, 30)
        repository.saveSavedMeal(0L, "غدا", MealType.LUNCH, listOf(lentils to 200, chips to 30))

        val json = repository.exportBackupJson()
        assertTrue(json.contains("\"meals\""))

        val result = repository.importBackupJson(json)
        assertTrue(result.isSuccess)
        assertTrue(result.getOrThrow().contains("وجبة جاهزة"))

        val meal = resolvedMeals().single()
        assertEquals(0, meal.missingCount)
        assertEquals(listOf("عدس اختبار", "شيبسي"), meal.portions.map { it.food.name })
        assertEquals(listOf(200, 30), meal.portions.map { it.grams })
    }

    @Test
    fun resetDefaultFoods_keepsMealItemsLinkedByName() = runTest {
        // Seeds the starter foods unconditionally (ensureStarterFoodsSeeded depends on a
        // DataStore flag that can leak between Robolectric tests).
        repository.resetDefaultFoods()
        val lentils = repository.foodsFlow.first().first { it.name == "عدس مسلوق" }
        val custom = addFood("أكلة خاصة", 100, 5f, 100)
        repository.saveSavedMeal(0L, "غدا", MealType.LUNCH, listOf(lentils.id to 150, custom to 100))

        repository.resetDefaultFoods()

        val meal = resolvedMeals().single()
        val newLentils = repository.foodsFlow.first().first { it.name == "عدس مسلوق" }
        assertEquals(listOf(newLentils.id), meal.portions.map { it.food.id })
        // The custom food no longer exists → reported, not silently dropped.
        assertEquals(1, meal.missingCount)
    }
}
