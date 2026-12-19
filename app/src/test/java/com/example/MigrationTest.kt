package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AklatyDatabase
import com.example.data.model.FoodItem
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

/**
 * Verifies explicit Room migrations (1 -> 2 -> 3 and 2 -> 3) with zero data loss and full
 * schema validation on open.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MigrationTest {

    private lateinit var context: Context
    private val dbName = "migration_test.db"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(dbName)
    }

    /** Creates the exact version-1 schema (copied from app/schemas/.../1.json) with sample data. */
    private fun createVersion1Database() {
        val file = context.getDatabasePath(dbName).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `foods` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, `emoji` TEXT NOT NULL, `kcal100` INTEGER NOT NULL, " +
                    "`protein100` REAL NOT NULL, `unitName` TEXT NOT NULL, `unitGrams` INTEGER NOT NULL, " +
                    "`mealsCsv` TEXT NOT NULL, `isFavorite` INTEGER NOT NULL, `usageCount` INTEGER NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `daily_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`date` TEXT NOT NULL, `foodId` INTEGER, `foodName` TEXT NOT NULL, `emoji` TEXT NOT NULL, " +
                    "`mealType` TEXT NOT NULL, `grams` INTEGER NOT NULL, `unitName` TEXT NOT NULL, " +
                    "`unitGrams` INTEGER NOT NULL, `kcal` INTEGER NOT NULL, `protein` REAL NOT NULL, " +
                    "`isEstimated` INTEGER NOT NULL, `timestamp` INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `daily_water` (`date` TEXT NOT NULL, `cups` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`date`))"
            )
            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            db.execSQL(
                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) " +
                    "VALUES(42, 'a0ec23aeca29024fa592b288aba19055')"
            )

            db.execSQL(
                "INSERT INTO foods (id, name, emoji, kcal100, protein100, unitName, unitGrams, mealsCsv, " +
                    "isFavorite, usageCount, createdAt) VALUES " +
                    "(1, 'عدس مسلوق', '🥣', 116, 9.0, 'طبق', 150, 'lunch,dinner', 1, 5, 1000), " +
                    "(2, 'عيش بلدي', '🫓', 262, 9.8, 'رغيف', 64, 'lunch', 0, 2, 1001)"
            )
            db.execSQL(
                "INSERT INTO daily_logs (date, foodId, foodName, emoji, mealType, grams, unitName, unitGrams, " +
                    "kcal, protein, isEstimated, timestamp) VALUES " +
                    "('2026-11-20', 1, 'عدس مسلوق', '🥣', 'lunch', 150, 'طبق', 150, 174, 13.5, 0, 5000)"
            )
            db.execSQL("INSERT INTO daily_water (date, cups) VALUES ('2026-11-20', 6)")
            db.version = 1
        }
    }

    /** Creates the exact version-2 schema (copied from app/schemas/.../2.json) with sample data. */
    private fun createVersion2Database() {
        val file = context.getDatabasePath(dbName).apply { parentFile?.mkdirs() }
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `foods` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, `emoji` TEXT NOT NULL, `kcal100` INTEGER NOT NULL, " +
                    "`protein100` REAL NOT NULL, `unitName` TEXT NOT NULL, `unitGrams` INTEGER NOT NULL, " +
                    "`mealsCsv` TEXT NOT NULL, `isFavorite` INTEGER NOT NULL, `usageCount` INTEGER NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `daily_logs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`date` TEXT NOT NULL, `foodId` INTEGER, `foodName` TEXT NOT NULL, `emoji` TEXT NOT NULL, " +
                    "`mealType` TEXT NOT NULL, `grams` INTEGER NOT NULL, `unitName` TEXT NOT NULL, " +
                    "`unitGrams` INTEGER NOT NULL, `kcal` INTEGER NOT NULL, `protein` REAL NOT NULL, " +
                    "`isEstimated` INTEGER NOT NULL, `timestamp` INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `daily_water` (`date` TEXT NOT NULL, `cups` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`date`))"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `saved_meals` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, `mealType` TEXT NOT NULL, `usageCount` INTEGER NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL)"
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `saved_meal_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`mealId` INTEGER NOT NULL, `foodId` INTEGER NOT NULL, `grams` INTEGER NOT NULL, " +
                    "`position` INTEGER NOT NULL, FOREIGN KEY(`mealId`) REFERENCES `saved_meals`(`id`) " +
                    "ON UPDATE NO ACTION ON DELETE CASCADE )"
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_saved_meal_items_mealId` " +
                    "ON `saved_meal_items` (`mealId`)"
            )
            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            db.execSQL(
                "INSERT OR REPLACE INTO room_master_table (id,identity_hash) " +
                    "VALUES(42, 'e7841f691fcc4506bf3606c7aa05e600')"
            )

            db.execSQL(
                "INSERT INTO foods (id, name, emoji, kcal100, protein100, unitName, unitGrams, mealsCsv, " +
                    "isFavorite, usageCount, createdAt) VALUES " +
                    "(1, 'فول مدمس سادة', '🫘', 110, 7.6, 'طبق', 170, 'breakfast', 1, 9, 2000)"
            )
            db.execSQL(
                "INSERT INTO saved_meals (id, name, mealType, usageCount, createdAt) VALUES " +
                    "(10, 'فطار الفول', 'breakfast', 3, 2001)"
            )
            db.execSQL(
                "INSERT INTO saved_meal_items (mealId, foodId, grams, position) VALUES (10, 1, 170, 0)"
            )
            db.version = 2
        }
    }

    @Test
    fun migrate1To3_keepsAllUserDataAndAddsMealTablesAndSugarColumn() = runTest {
        createVersion1Database()

        // No destructive fallback here: a broken migration must throw, not silently wipe data.
        val database = Room.databaseBuilder(context, AklatyDatabase::class.java, dbName)
            .addMigrations(AklatyDatabase.MIGRATION_1_2, AklatyDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
        try {
            val foods = database.foodDao().getAllFoodsSnapshot()
            assertEquals(listOf("عدس مسلوق", "عيش بلدي"), foods.map { it.name })
            assertEquals(5, foods.first().usageCount)
            assertTrue(foods.all { !it.isSugarAdjustable })

            val logs = database.dailyLogDao().getAllLogsSnapshot()
            assertEquals(1, logs.size)
            assertEquals(174, logs.single().kcal)
            assertEquals(1L, logs.single().foodId)

            assertEquals(6, database.waterDao().observeWaterForDate("2026-11-20").first()?.cups)

            // The v2 tables exist and work, including the cascade from meals to their items.
            assertTrue(database.savedMealDao().getAllMealsWithItems().isEmpty())
            val mealId = database.savedMealDao().insertMeal(
                com.example.data.model.SavedMeal(name = "غدا", mealType = "lunch")
            )
            database.savedMealDao().insertItems(
                listOf(com.example.data.model.SavedMealItem(mealId = mealId, foodId = 1L, grams = 150))
            )
            database.savedMealDao().deleteMealById(mealId)
            assertTrue(database.savedMealDao().getAllItems().isEmpty())

            assertEquals(3, database.openHelper.readableDatabase.version)
        } finally {
            database.close()
        }
    }

    @Test
    fun migrate2To3_preservesFoodsAndSavedMealsAndSupportsSugarAdjustableFlag() = runTest {
        createVersion2Database()

        val database = Room.databaseBuilder(context, AklatyDatabase::class.java, dbName)
            .addMigrations(AklatyDatabase.MIGRATION_1_2, AklatyDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
        try {
            val foods = database.foodDao().getAllFoodsSnapshot()
            assertEquals(1, foods.size)
            assertEquals("فول مدمس سادة", foods.single().name)
            assertFalse(foods.single().isSugarAdjustable)

            val meals = database.savedMealDao().getAllMealsWithItems()
            assertEquals(1, meals.size)
            assertEquals("فطار الفول", meals.single().meal.name)
            assertEquals(1, meals.single().items.size)

            // Verify new sugar-adjustable food inserts cleanly on v3 schema.
            val teaId = database.foodDao().insertFood(
                FoodItem(
                    name = "شاي أحمر (بدون سكر)",
                    emoji = "🫖",
                    kcal100 = 1,
                    protein100 = 0f,
                    unitName = "كوباية",
                    unitGrams = 200,
                    mealsCsv = "breakfast,snack",
                    isSugarAdjustable = true
                )
            )
            val allAfter = database.foodDao().getAllFoodsSnapshot()
            val tea = allAfter.first { it.id == teaId }
            assertTrue(tea.isSugarAdjustable)
            assertEquals(3, database.openHelper.readableDatabase.version)
        } finally {
            database.close()
        }
    }
}
