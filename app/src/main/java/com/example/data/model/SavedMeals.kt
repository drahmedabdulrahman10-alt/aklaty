package com.example.data.model

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import kotlin.math.roundToInt

/**
 * A ready-made meal the user builds once from their saved foods (e.g. "غدا العدس": عدس + عيش)
 * and then logs with one tap. Added in DB version 2 (see AklatyDatabase.MIGRATION_1_2).
 */
@Entity(tableName = "saved_meals")
data class SavedMeal(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val mealType: String,
    val usageCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
) {
    val meal: MealType get() = MealType.fromId(mealType)
}

/**
 * One food inside a saved meal with its default amount. [foodId] points to foods.id but has
 * NO foreign key on purpose: backup import / "reset default foods" re-create foods with new ids,
 * and the repository remaps these rows by food name instead of letting a cascade wipe them.
 */
@Entity(
    tableName = "saved_meal_items",
    foreignKeys = [
        ForeignKey(
            entity = SavedMeal::class,
            parentColumns = ["id"],
            childColumns = ["mealId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("mealId")]
)
data class SavedMealItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val mealId: Long,
    val foodId: Long,
    val grams: Int,
    val position: Int = 0
)

data class SavedMealWithItems(
    @Embedded val meal: SavedMeal,
    @Relation(parentColumn = "id", entityColumn = "mealId")
    val items: List<SavedMealItem>
)

/** A saved-meal food resolved against the live foods list, ready for the UI. */
data class SavedMealPortion(
    val food: FoodItem,
    val grams: Int
) {
    val kcal: Int get() = food.kcalForGrams(grams)
    val protein: Float get() = food.proteinForGrams(grams)
}

/** A saved meal resolved for display: foods that were deleted are dropped and counted. */
data class SavedMealUi(
    val meal: SavedMeal,
    val portions: List<SavedMealPortion>,
    val missingCount: Int
) {
    val totalKcal: Int get() = portions.sumOf { it.kcal }
    val totalProtein: Float
        get() = ((portions.sumOf { it.protein.toDouble() } * 10.0).roundToInt() / 10.0).toFloat()

    companion object {
        fun resolve(saved: SavedMealWithItems, foodsById: Map<Long, FoodItem>): SavedMealUi {
            val ordered = saved.items.sortedBy { it.position }
            val portions = ordered.mapNotNull { item ->
                foodsById[item.foodId]?.let { SavedMealPortion(it, item.grams) }
            }
            return SavedMealUi(
                meal = saved.meal,
                portions = portions,
                missingCount = ordered.size - portions.size
            )
        }
    }
}
