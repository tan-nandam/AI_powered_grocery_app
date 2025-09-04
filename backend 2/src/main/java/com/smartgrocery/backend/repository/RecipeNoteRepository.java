package com.smartgrocery.backend.repository;

import com.smartgrocery.backend.entity.RecipeNote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface RecipeNoteRepository extends JpaRepository<RecipeNote, Long> {
    Optional<RecipeNote> findByVideoId(String videoId);
    boolean existsByVideoId(String videoId);
} 