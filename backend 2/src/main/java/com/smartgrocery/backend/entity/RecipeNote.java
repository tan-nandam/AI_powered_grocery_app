package com.smartgrocery.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "recipe_notes")
public class RecipeNote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "video_id", nullable = false, unique = true)
    private String videoId;

    @Column(name = "title", nullable = false)
    private String title;

    @Column(name = "ingredients", columnDefinition = "TEXT")
    private String ingredientsJson; // JSON array string of canonical ingredient names

    @Column(name = "category")
    private String category;

    @Column(name = "diet_tags", columnDefinition = "TEXT")
    private String dietTagsJson; // JSON array string

    @Column(name = "appliances", columnDefinition = "TEXT")
    private String appliancesJson; // JSON array string

    @Column(name = "duration_seconds")
    private Integer durationSeconds;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @Column(name = "channel_title")
    private String channelTitle;

    public RecipeNote() {}

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getVideoId() { return videoId; }
    public void setVideoId(String videoId) { this.videoId = videoId; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }

    public String getIngredientsJson() { return ingredientsJson; }
    public void setIngredientsJson(String ingredientsJson) { this.ingredientsJson = ingredientsJson; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public String getDietTagsJson() { return dietTagsJson; }
    public void setDietTagsJson(String dietTagsJson) { this.dietTagsJson = dietTagsJson; }

    public String getAppliancesJson() { return appliancesJson; }
    public void setAppliancesJson(String appliancesJson) { this.appliancesJson = appliancesJson; }

    public Integer getDurationSeconds() { return durationSeconds; }
    public void setDurationSeconds(Integer durationSeconds) { this.durationSeconds = durationSeconds; }

    public LocalDateTime getPublishedAt() { return publishedAt; }
    public void setPublishedAt(LocalDateTime publishedAt) { this.publishedAt = publishedAt; }

    public String getChannelTitle() { return channelTitle; }
    public void setChannelTitle(String channelTitle) { this.channelTitle = channelTitle; }
} 