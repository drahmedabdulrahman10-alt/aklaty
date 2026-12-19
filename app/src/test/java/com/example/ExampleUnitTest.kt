package com.example

import com.example.data.ai.GeminiRestService
import com.example.data.engine.OfflineSuggestionEngine
import com.example.data.model.AiDetectedFoodItem
import com.example.data.model.FoodCatalogDefaults
import com.example.data.model.FoodItem
import com.example.data.model.MealType
import com.example.data.model.UserSettings
import com.example.data.repository.AklatyRepository
import com.example.util.MediaUtils
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun foodItem_calculatesCaloriesAndProteinAccurately() {
        val foul = FoodItem(
            id = 1L,
            name = "فول مدمس سادة",
            emoji = "🫘",
            kcal100 = 110,
            protein100 = 7.6f,
            unitName = "طبق",
            unitGrams = 170,
            mealsCsv = "breakfast,dinner"
        )
        assertEquals(187, foul.kcalForGrams(170))
        assertEquals(12.9f, foul.proteinForGrams(170), 0.05f)
        assertEquals(0, foul.kcalForGrams(-20))
    }

    @Test
    fun aiDetectedFoodItem_repeatedGramsAdjustmentHasNoRoundingDrift() {
        var item = AiDetectedFoodItem(
            tempId = "t1",
            name = "عيش بلدي",
            grams = 64,
            kcal = 168,
            protein = 6.3f,
            unitName = "رغيف",
            unitGrams = 64,
            meal = MealType.BREAKFAST
        )
        val initialKcal = item.kcal
        val initialProtein = item.protein

        repeat(8) {
            item = item.withAdjustedGrams(item.grams - 15)
            item = item.withAdjustedGrams(item.grams + 15)
        }

        assertEquals(64, item.grams)
        assertEquals(initialKcal, item.kcal)
        assertEquals(initialProtein, item.protein, 0.01f)
    }

    @Test
    fun offlineSuggestionEngine_generatesRealisticMealSuggestionsWithinBudget() {
        val foods = FoodCatalogDefaults.starterEgyptianFoods().mapIndexed { index, f ->
            f.copy(id = (index + 1).toLong())
        }
        val suggestions = OfflineSuggestionEngine.generateSuggestions(
            savedFoods = foods,
            remainingKcal = 450,
            mealFilter = MealType.BREAKFAST
        )

        assertTrue("Expected offline breakfast suggestions", suggestions.isNotEmpty())
        suggestions.forEach { suggestion ->
            assertTrue("Total kcal should be positive", suggestion.totalKcal > 0)
            assertTrue("Should not grossly overshoot remaining budget", suggestion.totalKcal <= 520)
            suggestion.items.forEach { portion ->
                assertTrue("Portion grams should stay realistic", portion.grams <= 450)
            }
        }
    }

    @Test
    fun geminiModelValidation_rejectsPathTraversalAndQueryInjection() {
        assertTrue(UserSettings.isValidGeminiModel("gemini-3.8-flash"))
        assertTrue(UserSettings.isValidGeminiModel("gemini-2.5-flash"))
        assertTrue(UserSettings.isValidGeminiModel("gemini-2.5-pro"))

        assertFalse(UserSettings.isValidGeminiModel("../evil?x=1"))
        assertFalse(UserSettings.isValidGeminiModel("gemini/../../v1"))
        assertFalse(UserSettings.isValidGeminiModel("gemini#fragment"))
        assertFalse(UserSettings.isValidGeminiModel(""))
        assertEquals(
            UserSettings.DEFAULT_GEMINI_MODEL,
            UserSettings.sanitizeGeminiModel("../malicious/model")
        )
    }

    @Test
    fun geminiRestService_rejectsInvalidModelBeforeNetworkCall() = runTest {
        val service = GeminiRestService()
        val result = service.testApiKey("dummy-key", "../evil?key=leak")
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun backupIsoDateValidation_acceptsValidAndRejectsMalformedDates() {
        assertTrue(AklatyRepository.isValidIsoDate("2026-11-22"))
        assertTrue(AklatyRepository.isValidIsoDate("2024-02-29"))

        assertFalse(AklatyRepository.isValidIsoDate("2026-02-30"))
        assertFalse(AklatyRepository.isValidIsoDate("2026/11/22"))
        assertFalse(AklatyRepository.isValidIsoDate("not-a-date"))
        assertFalse(AklatyRepository.isValidIsoDate(""))
    }

    @Test
    fun exifOrientationParser_readsRotationDegreesFromJpegApp1() {
        assertEquals(90, MediaUtils.parseExifOrientationDegrees(buildMinimalExifJpeg(orientation = 6)))
        assertEquals(180, MediaUtils.parseExifOrientationDegrees(buildMinimalExifJpeg(orientation = 3)))
        assertEquals(270, MediaUtils.parseExifOrientationDegrees(buildMinimalExifJpeg(orientation = 8)))
        assertEquals(0, MediaUtils.parseExifOrientationDegrees(buildMinimalExifJpeg(orientation = 1)))
        assertEquals(0, MediaUtils.parseExifOrientationDegrees(byteArrayOf(0x00, 0x01, 0x02)))
    }

    @Test
    fun geminiCatalogSummary_capsAt40AndPrioritizesFavoritesThenUsage() {
        val manyFoods = (1..75).map { i ->
            FoodItem(
                id = i.toLong(),
                name = "أكلة $i",
                emoji = "🍽️",
                kcal100 = 120,
                protein100 = 8f,
                unitName = "طبق",
                unitGrams = 150,
                mealsCsv = "lunch",
                isFavorite = i == 70,
                usageCount = if (i == 65) 99 else i
            )
        }
        val summaryLines = GeminiRestService.buildCompactCatalogSummary(manyFoods).lines()
        assertEquals(GeminiRestService.MAX_PROMPT_CATALOG_ITEMS, summaryLines.size)
        assertTrue("Favorite food should rank first", summaryLines.first().startsWith("70|"))
        assertTrue("Most used non-favorite should rank second", summaryLines[1].startsWith("65|"))
    }

    @Test
    fun aiDetectedFoodItem_toNewFoodItemPreservesNutritionPer100g() {
        val aiItem = AiDetectedFoodItem(
            tempId = "ai-1",
            name = "كشري مصري",
            matchedFoodId = null,
            emoji = "🍲",
            grams = 200,
            kcal = 340,
            protein = 11.0f,
            unitName = "طبق",
            unitGrams = 200,
            meal = MealType.LUNCH,
            saveToMyFoods = true
        )
        val food = aiItem.toNewFoodItem()
        assertEquals("كشري مصري", food.name)
        assertEquals(170, food.kcal100)
        assertEquals(5.5f, food.protein100, 0.05f)
        assertEquals("طبق", food.unitName)
        assertEquals(200, food.unitGrams)
        assertEquals("lunch", food.mealsCsv)
    }

    private fun buildMinimalExifJpeg(orientation: Int): ByteArray {
        // Minimal valid JPEG SOI + APP1 ("Exif\0\0" + Big-Endian TIFF + 1 IFD entry for Orientation 0x0112)
        return byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), // SOI
            0xFF.toByte(), 0xE1.toByte(), // APP1
            0x00, 0x22,                   // segment length = 34 (2 + 6 + 8 + 2 + 12 + 4)
            'E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 0x00, 0x00,
            'M'.code.toByte(), 'M'.code.toByte(), // Big-endian TIFF
            0x00, 0x2A,                           // TIFF magic 42
            0x00, 0x00, 0x00, 0x08,               // IFD0 offset = 8
            0x00, 0x01,                           // 1 IFD entry
            0x01, 0x12,                           // Tag = Orientation (0x0112)
            0x00, 0x03,                           // Type = SHORT
            0x00, 0x00, 0x00, 0x01,               // Count = 1
            0x00, orientation.toByte(), 0x00, 0x00, // Value
            0x00, 0x00, 0x00, 0x00                // Next IFD offset = 0
        )
    }
}
