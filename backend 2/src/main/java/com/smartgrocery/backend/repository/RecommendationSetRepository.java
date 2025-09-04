package com.smartgrocery.backend.repository;

import com.smartgrocery.backend.entity.RecommendationSet;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface RecommendationSetRepository extends JpaRepository<RecommendationSet, Long> {
    Optional<RecommendationSet> findTopByUserIdOrderByCreatedAtDesc(String userId);
    Optional<RecommendationSet> findByUserIdAndInventorySignature(String userId, String inventorySignature);
} 