package com.smartgrocery.backend.repository;

import com.smartgrocery.backend.entity.Recipe;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface RecipeRepository extends JpaRepository<Recipe, Long> {

    /**
     * Find recipe by Spoonacular ID
     */
    Optional<Recipe> findBySpoonacularId(Integer spoonacularId);

    /**
     * Find recipes by meal type
     */
    List<Recipe> findByMealType(String mealType);

    /**
     * Find recipes by difficulty level
     */
    List<Recipe> findByDifficulty(String difficulty);

    /**
     * Find recipes by cuisine
     */
    List<Recipe> findByCuisine(String cuisine);

    /**
     * Find recipes by meal type and difficulty
     */
    List<Recipe> findByMealTypeAndDifficulty(String mealType, String difficulty);

    /**
     * Search recipes by title containing the given text
     */
    List<Recipe> findByTitleContainingIgnoreCase(String title);

    /**
     * Find recipes by multiple criteria
     */
    @Query("SELECT r FROM Recipe r WHERE " +
           "(:mealType IS NULL OR r.mealType = :mealType) AND " +
           "(:difficulty IS NULL OR r.difficulty = :difficulty) AND " +
           "(:cuisine IS NULL OR r.cuisine = :cuisine)")
    List<Recipe> findByCriteria(@Param("mealType") String mealType,
                                @Param("difficulty") String difficulty,
                                @Param("cuisine") String cuisine);

    /**
     * Find recipes that use specific ingredients (basic text search)
     */
    @Query("SELECT r FROM Recipe r WHERE r.ingredientsJson LIKE %:ingredient%")
    List<Recipe> findByIngredient(@Param("ingredient") String ingredient);

    /**
     * Find recipes by multiple ingredients
     */
    @Query("SELECT r FROM Recipe r WHERE " +
           "r.ingredientsJson LIKE %:ingredient1% AND " +
           "r.ingredientsJson LIKE %:ingredient2%")
    List<Recipe> findByMultipleIngredients(@Param("ingredient1") String ingredient1,
                                          @Param("ingredient2") String ingredient2);
}
