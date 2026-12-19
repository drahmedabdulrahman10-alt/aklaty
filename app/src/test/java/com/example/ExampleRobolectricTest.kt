package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AklatyDatabase
import com.example.data.local.SettingsStore
import com.example.data.model.DailyLogEntry
import com.example.data.model.FoodItem
import com.example.data.model.UserSettings
import com.example.data.repository.AklatyRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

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
    fun appNameResource_matchesAklaty() {
        val appName = context.getString(R.string.app_name)
        assertEquals("أكلتي", appName)
    }

    @Test
    fun backupExportAndImport_remapsFoodIdsAtomically() = runTest {
        val originalFoodId = repository.saveFood(
            FoodItem(
                name = "كشري بيتي",
                emoji = "🍲",
                kcal100 = 164,
                protein100 = 6.2f,
                unitName = "طبق",
                unitGrams = 200,
                mealsCsv = "lunch",
                isFavorite = true
            )
        )

        repository.logEntry(
            DailyLogEntry(
                date = "2026-11-22",
                foodId = originalFoodId,
                foodName = "كشري بيتي",
                emoji = "🍲",
                mealType = "lunch",
                grams = 200,
                unitName = "طبق",
                unitGrams = 200,
                kcal = 328,
                protein = 12.4f
            )
        )
        repository.setWaterCups("2026-11-22", 6)

        val backupJson = repository.exportBackupJson()

        // Wipe and re-import into fresh state (new autoGenerate food IDs will differ)
        val importResult = repository.importBackupJson(backupJson)
        assertTrue(importResult.isSuccess)

        val restoredFoods = repository.foodsFlow.first()
        val restoredLogs = repository.observeLogsForDate("2026-11-22").first()
        val restoredWater = repository.observeWaterCups("2026-11-22").first()

        assertEquals(1, restoredFoods.size)
        assertEquals(1, restoredLogs.size)
        assertEquals(6, restoredWater)

        val newFoodId = restoredFoods.first().id
        assertNotNull(restoredLogs.first().foodId)
        assertEquals(newFoodId, restoredLogs.first().foodId)
    }

    @Test
    fun importBackupJson_rejectsNonAklatyFileWithoutWipingData() = runTest {
        repository.saveFood(
            FoodItem(
                name = "بيض مسلوق",
                emoji = "🥚",
                kcal100 = 155,
                protein100 = 12.6f,
                unitName = "بيضة",
                unitGrams = 50,
                mealsCsv = "breakfast"
            )
        )

        val foreignJson = """{"app":"OtherApp","foods":[]}"""
        val result = repository.importBackupJson(foreignJson)

        assertTrue(result.isFailure)
        assertEquals(1, repository.foodsFlow.first().size)
    }

    @Test
    fun settingsStore_persistsApiKeyAndSanitizesModel() = runTest {
        settingsStore.updateGeminiConfig("AIzaTestKey123", "../bad/model")
        val snap = settingsStore.getSnapshot()

        assertEquals("AIzaTestKey123", snap.geminiApiKey)
        assertEquals(UserSettings.DEFAULT_GEMINI_MODEL, snap.geminiModel)
    }
}
