package com.smartgrocery.backend.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.smartgrocery.backend.entity.FavoriteRecipe;

@Repository
public interface FavoriteRecipeRepository extends JpaRepository<FavoriteRecipe, Long> {
    
    List<FavoriteRecipe> findByUserIdOrderByCreatedAtDesc(String userId);
    
    List<FavoriteRecipe> findByUserIdAndMealTypeOrderByCreatedAtDesc(String userId, String mealType);
    
    boolean existsByUserIdAndYoutubeVideoId(String userId, String youtubeVideoId);
    
    void deleteByUserIdAndYoutubeVideoId(String userId, String youtubeVideoId);
    
    long countByUserId(String userId);
} 