package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.DailyLogEntry
import com.example.data.model.DailyWaterEntry
import com.example.data.model.FoodItem
import com.example.data.model.SavedMeal
import com.example.data.model.SavedMealItem

@Database(
    entities = [
        FoodItem::class,
        DailyLogEntry::class,
        DailyWaterEntry::class,
        SavedMeal::class,
        SavedMealItem::class
    ],
    version = 3,
    exportSchema = true
)
abstract class AklatyDatabase : RoomDatabase() {
    abstract fun foodDao(): FoodDao
    abstract fun dailyLogDao(): DailyLogDao
    abstract fun waterDao(): WaterDao
    abstract fun savedMealDao(): SavedMealDao

    companion object {
        @Volatile
        private var INSTANCE: AklatyDatabase? = null

        /**
         * v1 -> v2: adds the "ready-made meals" tables. Purely additive — existing foods,
         * logs and water rows are untouched. SQL must match app/schemas/.../2.json exactly.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `saved_meals` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`mealType` TEXT NOT NULL, " +
                        "`usageCount` INTEGER NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `saved_meal_items` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`mealId` INTEGER NOT NULL, " +
                        "`foodId` INTEGER NOT NULL, " +
                        "`grams` INTEGER NOT NULL, " +
                        "`position` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`mealId`) REFERENCES `saved_meals`(`id`) " +
                        "ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_saved_meal_items_mealId` " +
                        "ON `saved_meal_items` (`mealId`)"
                )
            }
        }

        /**
         * v2 -> v3: adds `isSugarAdjustable` flag to `foods` so drinks can offer an adjustable
         * sugar-spoons picker when logging. Purely additive; all existing rows default to 0 (false).
         */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `foods` ADD COLUMN `isSugarAdjustable` INTEGER NOT NULL DEFAULT 0"
                )
            }
        }

        fun getInstance(context: Context): AklatyDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AklatyDatabase::class.java,
                    "aklaty_local.db"
                )
                    // BUG-01: never wipe user data on a schema upgrade. Every version bump
                    // MUST ship an explicit Migration (see app/schemas/ for exported schemas).
                    // Only a downgrade (installing an older build) may reset the database.
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigrationOnDowngrade(true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
