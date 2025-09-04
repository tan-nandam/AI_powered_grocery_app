package com.smartgrocery.backend.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "recommendation_set")
public class RecommendationSet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private String userId;

    @Column(name = "inventory_signature", nullable = false)
    private String inventorySignature;

    @Column(name = "ranked_video_ids", columnDefinition = "TEXT")
    private String rankedVideoIdsJson; // JSON array of videoIds

    @Column(name = "metadata", columnDefinition = "TEXT")
    private String metadataJson; // JSON object (scores, quotas, etc.)

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    public RecommendationSet() {}

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) createdAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }
    public String getInventorySignature() { return inventorySignature; }
    public void setInventorySignature(String inventorySignature) { this.inventorySignature = inventorySignature; }
    public String getRankedVideoIdsJson() { return rankedVideoIdsJson; }
    public void setRankedVideoIdsJson(String rankedVideoIdsJson) { this.rankedVideoIdsJson = rankedVideoIdsJson; }
    public String getMetadataJson() { return metadataJson; }
    public void setMetadataJson(String metadataJson) { this.metadataJson = metadataJson; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getExpiresAt() { return expiresAt; }
    public void setExpiresAt(LocalDateTime expiresAt) { this.expiresAt = expiresAt; }
} 