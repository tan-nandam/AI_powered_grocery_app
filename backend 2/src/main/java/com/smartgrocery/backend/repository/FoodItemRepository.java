package com.smartgrocery.backend.repository;

import com.smartgrocery.backend.entity.FoodItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Repository
public interface FoodItemRepository extends JpaRepository<FoodItem, Long> {
    
    // Find all items for a user
    List<FoodItem> findByUserId(String userId);
    
    // Find all items for a user, ordered by receipt date (newest first)
    List<FoodItem> findByUserIdOrderByReceiptDateDesc(String userId);
    
    // Find items by user ID and item name (for updating quantities)
    List<FoodItem> findByUserIdAndItemName(String userId, String itemName);
    
    // Find items by name (case-insensitive)
    List<FoodItem> findByItemNameContainingIgnoreCase(String itemName);
    
    // Find items by category
    List<FoodItem> findByCategoryAndUserId(String category, String userId);
    
    // Find items within a date range
    List<FoodItem> findByReceiptDateBetweenAndUserId(LocalDate startDate, LocalDate endDate, String userId);
    
    // Find items by price range
    List<FoodItem> findByPriceBetweenAndUserId(BigDecimal minPrice, BigDecimal maxPrice, String userId);
    
    // Get total spending for a user
    @Query("SELECT SUM(f.price * f.quantity) FROM FoodItem f WHERE f.userId = :userId")
    BigDecimal getTotalSpendingByUserId(@Param("userId") String userId);
    
    // Get total spending for a user within date range
    @Query("SELECT SUM(f.price * f.quantity) FROM FoodItem f WHERE f.userId = :userId AND f.receiptDate BETWEEN :startDate AND :endDate")
    BigDecimal getTotalSpendingByUserIdAndDateRange(@Param("userId") String userId, @Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);
    
    // Get most frequently bought items
    @Query("SELECT f.itemName, COUNT(f) as count FROM FoodItem f WHERE f.userId = :userId GROUP BY f.itemName ORDER BY count DESC")
    List<Object[]> getMostFrequentItems(@Param("userId") String userId);
    
    // Get spending by category
    @Query("SELECT f.category, SUM(f.price * f.quantity) FROM FoodItem f WHERE f.userId = :userId GROUP BY f.category")
    List<Object[]> getSpendingByCategory(@Param("userId") String userId);

    // Fetch distinct userIds present in food items
    @Query("SELECT DISTINCT f.userId FROM FoodItem f")
    List<String> findDistinctUserIds();
} 