package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.model.SavedMeal
import com.example.data.model.SavedMealItem
import com.example.data.model.SavedMealWithItems
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedMealDao {
    @Transaction
    @Query("SELECT * FROM saved_meals ORDER BY usageCount DESC, id ASC")
    fun observeMealsWithItems(): Flow<List<SavedMealWithItems>>

    @Transaction
    @Query("SELECT * FROM saved_meals ORDER BY id ASC")
    suspend fun getAllMealsWithItems(): List<SavedMealWithItems>

    @Query("SELECT * FROM saved_meal_items")
    suspend fun getAllItems(): List<SavedMealItem>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertMeal(meal: SavedMeal): Long

    @Update
    suspend fun updateMeal(meal: SavedMeal)

    @Query("UPDATE saved_meals SET name = :name, mealType = :mealType WHERE id = :mealId")
    suspend fun renameMeal(mealId: Long, name: String, mealType: String)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertItems(items: List<SavedMealItem>)

    @Query("DELETE FROM saved_meal_items WHERE mealId = :mealId")
    suspend fun deleteItemsForMeal(mealId: Long)

    @Query("DELETE FROM saved_meal_items WHERE id = :itemId")
    suspend fun deleteItemById(itemId: Long)

    @Query("UPDATE saved_meal_items SET foodId = :newFoodId WHERE id = :itemId")
    suspend fun updateItemFood(itemId: Long, newFoodId: Long)

    @Query("DELETE FROM saved_meals WHERE id = :mealId")
    suspend fun deleteMealById(mealId: Long)

    @Query("DELETE FROM saved_meals")
    suspend fun deleteAllMeals()

    @Query("UPDATE saved_meals SET usageCount = usageCount + 1 WHERE id = :mealId")
    suspend fun incrementUsage(mealId: Long)
}
