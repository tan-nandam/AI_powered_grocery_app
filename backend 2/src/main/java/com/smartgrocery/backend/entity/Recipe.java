package com.smartgrocery.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "recipes")
public class Recipe {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "spoonacular_id", unique = true)
    private Integer spoonacularId;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "image_url")
    private String imageUrl;

    @Column(name = "prep_time")
    private String prepTime;

    @Column(name = "cooking_time")
    private String cookingTime;

    @Column(name = "ready_in_minutes")
    private Integer readyInMinutes;

    @Column(name = "servings")
    private Integer servings;

    @Column(name = "difficulty")
    private String difficulty;

    @Column(name = "meal_type")
    private String mealType;

    @Column(name = "cuisine")
    private String cuisine;

    @Column(name = "ingredients", columnDefinition = "TEXT")
    private String ingredientsJson;

    @Column(name = "instructions", columnDefinition = "TEXT")
    private String instructionsJson;

    @Column(name = "nutrition_info", columnDefinition = "TEXT")
    private String nutritionInfoJson;

    @Column(name = "dish_types", columnDefinition = "TEXT")
    private String dishTypesJson;

    @Column(name = "diets", columnDefinition = "TEXT")
    private String dietsJson;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public Recipe() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Integer getSpoonacularId() { return spoonacularId; }
    public void setSpoonacularId(Integer spoonacularId) { this.spoonacularId = spoonacularId; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getImageUrl() { return imageUrl; }
    public void setImageUrl(String imageUrl) { this.imageUrl = imageUrl; }
    public String getPrepTime() { return prepTime; }
    public void setPrepTime(String prepTime) { this.prepTime = prepTime; }
    public String getCookingTime() { return cookingTime; }
    public void setCookingTime(String cookingTime) { this.cookingTime = cookingTime; }
    public Integer getReadyInMinutes() { return readyInMinutes; }
    public void setReadyInMinutes(Integer readyInMinutes) { this.readyInMinutes = readyInMinutes; }
    public Integer getServings() { return servings; }
    public void setServings(Integer servings) { this.servings = servings; }
    public String getDifficulty() { return difficulty; }
    public void setDifficulty(String difficulty) { this.difficulty = difficulty; }
    public String getMealType() { return mealType; }
    public void setMealType(String mealType) { this.mealType = mealType; }
    public String getCuisine() { return cuisine; }
    public void setCuisine(String cuisine) { this.cuisine = cuisine; }
    public String getIngredientsJson() { return ingredientsJson; }
    public void setIngredientsJson(String ingredientsJson) { this.ingredientsJson = ingredientsJson; }
    public String getInstructionsJson() { return instructionsJson; }
    public void setInstructionsJson(String instructionsJson) { this.instructionsJson = instructionsJson; }
    public String getNutritionInfoJson() { return nutritionInfoJson; }
    public void setNutritionInfoJson(String nutritionInfoJson) { this.nutritionInfoJson = nutritionInfoJson; }
    public String getDishTypesJson() { return dishTypesJson; }
    public void setDishTypesJson(String dishTypesJson) { this.dishTypesJson = dishTypesJson; }
    public String getDietsJson() { return dietsJson; }
    public void setDietsJson(String dietsJson) { this.dietsJson = dietsJson; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }

    @PreUpdate
    public void preUpdate() {
        this.updatedAt = LocalDateTime.now();
    }
}
