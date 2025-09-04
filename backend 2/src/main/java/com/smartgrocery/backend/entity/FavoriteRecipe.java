package com.smartgrocery.backend.entity;

import java.time.LocalDateTime;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "favorite_recipes")
public class FavoriteRecipe {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "recipe_title", nullable = false)
    private String recipeTitle;

    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    @Column(name = "prep_time")
    private String prepTime;

    @Column(name = "difficulty")
    private String difficulty;

    @Column(name = "meal_type")
    private String mealType;

    @Column(name = "ingredients", columnDefinition = "TEXT")
    private String ingredients; // JSON string

    @Column(name = "used_ingredients", columnDefinition = "TEXT")
    private String usedIngredients; // JSON string

    @Column(name = "youtube_video_id")
    private String youtubeVideoId;

    @Column(name = "youtube_title")
    private String youtubeTitle;

    @Column(name = "youtube_thumbnail")
    private String youtubeThumbnail;

    @Column(name = "youtube_channel")
    private String youtubeChannel;

    @Column(name = "youtube_duration")
    private String youtubeDuration;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }

    // Constructors
    public FavoriteRecipe() {}

    // Getters and Setters
    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getUserId() {
        return userId;
    }

    public void setUserId(String userId) {
        this.userId = userId;
    }

    public String getRecipeTitle() {
        return recipeTitle;
    }

    public void setRecipeTitle(String recipeTitle) {
        this.recipeTitle = recipeTitle;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getPrepTime() {
        return prepTime;
    }

    public void setPrepTime(String prepTime) {
        this.prepTime = prepTime;
    }

    public String getDifficulty() {
        return difficulty;
    }

    public void setDifficulty(String difficulty) {
        this.difficulty = difficulty;
    }

    public String getMealType() {
        return mealType;
    }

    public void setMealType(String mealType) {
        this.mealType = mealType;
    }

    public String getIngredients() {
        return ingredients;
    }

    public void setIngredients(String ingredients) {
        this.ingredients = ingredients;
    }

    public String getUsedIngredients() {
        return usedIngredients;
    }

    public void setUsedIngredients(String usedIngredients) {
        this.usedIngredients = usedIngredients;
    }

    public String getYoutubeVideoId() {
        return youtubeVideoId;
    }

    public void setYoutubeVideoId(String youtubeVideoId) {
        this.youtubeVideoId = youtubeVideoId;
    }

    public String getYoutubeTitle() {
        return youtubeTitle;
    }

    public void setYoutubeTitle(String youtubeTitle) {
        this.youtubeTitle = youtubeTitle;
    }

    public String getYoutubeThumbnail() {
        return youtubeThumbnail;
    }

    public void setYoutubeThumbnail(String youtubeThumbnail) {
        this.youtubeThumbnail = youtubeThumbnail;
    }

    public String getYoutubeChannel() {
        return youtubeChannel;
    }

    public void setYoutubeChannel(String youtubeChannel) {
        this.youtubeChannel = youtubeChannel;
    }

    public String getYoutubeDuration() {
        return youtubeDuration;
    }

    public void setYoutubeDuration(String youtubeDuration) {
        this.youtubeDuration = youtubeDuration;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
} 