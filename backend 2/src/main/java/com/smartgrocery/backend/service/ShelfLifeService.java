package com.smartgrocery.backend.service;

import org.springframework.stereotype.Service;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class ShelfLifeService {

    private static final Logger logger = LoggerFactory.getLogger(ShelfLifeService.class);

    /**
     * Calculates expiry date based on shelf life days from current date
     */
    public LocalDate calculateExpiryDate(int shelfLifeDays) {
        LocalDate expiry = LocalDate.now().plusDays(shelfLifeDays);
        logger.debug("calculateExpiryDate(now + {}d) => {}", shelfLifeDays, expiry);
        return expiry;
    }

    /**
     * Calculates expiry date from a specific purchase date
     */
    public LocalDate calculateExpiryDate(LocalDate purchaseDate, int shelfLifeDays) {
        LocalDate expiry = purchaseDate.plusDays(shelfLifeDays);
        logger.debug("calculateExpiryDate({} + {}d) => {}", purchaseDate, shelfLifeDays, expiry);
        return expiry;
    }

    /**
     * Determines expiry status based on stored expiry date
     */
    public String calculateExpiryStatus(LocalDate expiryDate) {
        if (expiryDate == null) {
            logger.debug("calculateExpiryStatus(null) => UNKNOWN");
            return "UNKNOWN";
        }

        LocalDate today = LocalDate.now();
        long daysUntilExpiry = ChronoUnit.DAYS.between(today, expiryDate);
        String status = daysUntilExpiry < 0 ? "EXPIRED" : (daysUntilExpiry <= 2 ? "EXPIRING_SOON" : "FRESH");
        logger.debug("calculateExpiryStatus(expiry={}, today={}, daysUntil={}) => {}", expiryDate, today, daysUntilExpiry, status);
        return status;
    }

    /**
     * Fallback shelf life calculation for when AI doesn't provide shelf life
     * Uses basic category-based logic as a safety net
     */
    public int calculateShelfLifeDays(String itemName, String category) {
        String lowerItemName = itemName.toLowerCase();
        String lowerCategory = category.toLowerCase();
        
        // Try to get specific item shelf life first
        int specificDays = getSpecificItemShelfLife(lowerItemName);
        if (specificDays > 0) {
            logger.debug("Using specific item shelf life for '{}': {} days", itemName, specificDays);
            return specificDays;
        }
        
        // Fall back to category-based shelf life
        int categoryDays = getCategoryBasedShelfLife(lowerCategory);
        logger.debug("Using category-based shelf life for '{}' (category: {}): {} days", itemName, category, categoryDays);
        return categoryDays;
    }

    /**
     * Gets shelf life for specific items by name matching (fallback only)
     */
    private int getSpecificItemShelfLife(String itemName) {
        // Dairy products
        if (itemName.contains("milk")) return 7;
        if (itemName.contains("yogurt")) return 14;
        if (itemName.contains("egg")) return 60;
        if (itemName.contains("cheese")) {
            if (itemName.contains("cream cheese")) return 14;
            if (itemName.contains("soft") || itemName.contains("mozzarella") || itemName.contains("ricotta")) return 10;
            return 30; // Hard cheese default
        }
        if (itemName.contains("butter")) return 30;

        // Meat products
        if (itemName.contains("chicken") || itemName.contains("turkey")) return 7;
        if (itemName.contains("ground meat") || itemName.contains("ground beef")) return 3;
        if (itemName.contains("beef") && (itemName.contains("steak") || itemName.contains("roast"))) return 5;
        if (itemName.contains("pork")) return 5;
        if (itemName.contains("fish") || itemName.contains("salmon") || itemName.contains("tuna")) return 2;
        if (itemName.contains("bacon")) return 7;
        if (itemName.contains("hot dog")) return 7;

        // Fresh produce
        if (itemName.contains("banana")) return 7;
        if (itemName.contains("apple")) return 21;
        if (itemName.contains("berries") || itemName.contains("strawberry") || itemName.contains("blueberry")) return 5;
        if (itemName.contains("lettuce") || itemName.contains("spinach") || itemName.contains("greens")) return 7;
        if (itemName.contains("carrot")) return 21;
        if (itemName.contains("potato")) return 14;
        if (itemName.contains("onion")) return 30;
        if (itemName.contains("tomato")) return 7;
        if (itemName.contains("avocado")) return 5;
        if (itemName.contains("pepper")) return 10;
        if (itemName.contains("broccoli") || itemName.contains("cauliflower")) return 7;
        if (itemName.contains("orange") || itemName.contains("lemon") || itemName.contains("lime")) return 14;

        // Pantry items
        if (itemName.contains("peanut butter")) return 180;
        if (itemName.contains("jam") || itemName.contains("jelly")) return 90;
        if (itemName.contains("bread")) return 7;
        if (itemName.contains("pasta") || itemName.contains("noodle")) return 365;
        if (itemName.contains("rice")) return 365;
        if (itemName.contains("cereal")) return 90;
        if (itemName.contains("cracker") || itemName.contains("cookie")) return 60;
        if (itemName.contains("oil")) return 180;
        if (itemName.contains("vinegar")) return 365;
        if (itemName.contains("honey")) return 730;
        if (itemName.contains("spice") || itemName.contains("herb")) return 365;
        if (itemName.contains("coffee")) return 90;
        if (itemName.contains("tea")) return 365;

        // Frozen items
        if (itemName.contains("frozen")) {
            if (itemName.contains("vegetable")) return 180;
            if (itemName.contains("fruit")) return 180;
            if (itemName.contains("chicken") || itemName.contains("meat")) return 180;
            if (itemName.contains("fish")) return 120;
            if (itemName.contains("pizza")) return 60;
            if (itemName.contains("meal")) return 90;
            if (itemName.contains("ice cream")) return 60;
            return 180; // Default frozen
        }

        return 0; // No specific match found
    }

    /**
     * Gets shelf life based on general category (fallback only)
     */
    private int getCategoryBasedShelfLife(String category) {
        switch (category.toLowerCase()) {
            case "dairy":
                return 14; // Average dairy shelf life
            case "meat":
                return 7;  // Average meat shelf life
            case "produce":
                return 14; // Average produce shelf life
            case "bakery":
                return 7;  // Average bakery shelf life
            case "pantry":
                return 180; // Average pantry shelf life
            case "frozen":
                return 180; // Average frozen shelf life
            case "beverages":
                return 90;  // Average beverage shelf life
            case "snacks":
                return 60;  // Average snack shelf life
            case "condiments":
                return 180; // Average condiment shelf life
            default:
                return 30; // Default fallback
        }
    }
} 