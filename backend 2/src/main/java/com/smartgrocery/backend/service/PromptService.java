package com.smartgrocery.backend.service;

import org.springframework.stereotype.Service;
import java.util.List;

@Service
public class PromptService {

    /**
     * Builds prompt for receipt processing with item classification and shelf life calculation
     */
    public String buildReceiptProcessingPrompt(List<String> lines) {
        StringBuilder promptBuilder = new StringBuilder();
        promptBuilder.append("You are a grocery receipt analyzer. For each line, determine if it's a food item and extract details.\n\n");
        promptBuilder.append("For shelf life, estimate realistic days until expiry from purchase date for typical home storage.\n");
        promptBuilder.append("Consider the item type, packaging, and typical storage conditions (fridge, pantry, freezer).\n\n");
        
        promptBuilder.append("Format: 'NUMBER. FOOD|CATEGORY|DISPLAY_NAME|SHELF_LIFE_DAYS' or 'NUMBER. NOT FOOD'\n\n");
        promptBuilder.append("Examples:\n");
        promptBuilder.append("Line: GV PNT BTR 007225003712 F 3.84 N\nLabel: 1. FOOD|Snacks|Peanut Butter|180\n");
        promptBuilder.append("Line: BNLS CHKN 007225003713 F 12.99 N\nLabel: 2. FOOD|Meat|Boneless Chicken|7\n");
        promptBuilder.append("Line: BREAD 007225003714 F 2.88 N\nLabel: 3. FOOD|Bakery|Bread|7\n");
        promptBuilder.append("Line: FOLGERS 007225003715 F 10.48 N\nLabel: 4. FOOD|Beverages|Folgers Coffee|365\n");
        promptBuilder.append("Line: EGGS 007225003716 F 4.99 N\nLabel: 5. FOOD|Dairy|Eggs|60\n");
        promptBuilder.append("Line: CHEDDAR CHEESE 007225003717 F 5.49 N\nLabel: 6. FOOD|Dairy|Cheddar Cheese|30\n");
        promptBuilder.append("Line: MILK GALLON 007225003718 F 3.99 N\nLabel: 7. FOOD|Dairy|Milk|7\n");
        promptBuilder.append("Line: TIDE DETERGENT 12.99\nLabel: 5. NOT FOOD\n");
        promptBuilder.append("Now label these lines (return only the numbered label for each line, in order):\n");
        
        for (int i = 0; i < lines.size(); i++) {
            promptBuilder.append((i + 1) + ". " + lines.get(i) + "\n");
        }
        
        return promptBuilder.toString();
    }

    /**
     * Builds prompt for item category classification
     */
    public String buildCategoryClassificationPrompt(String itemName) {
        return "Classify this grocery item into an appropriate category. Create a logical category based on the item type. " +
               "Common categories include: Dairy, Bakery, Produce, Meat, Grains, Snacks, Beverages, Frozen, Canned, " +
               "Condiments, Spices, Personal Care, Household, Electronics, etc. Be specific and logical in your " +
               "categorization. Respond with only the category name.\n\nItem: " + itemName;
    }

    /**
     * Builds prompt for display name generation
     */
    public String buildDisplayNamePrompt(String itemName) {
        return "Convert this abbreviated or coded grocery item name into a full, readable name that users can easily understand. " +
               "Respond with only the display name, no extra text.\n\n" +
               "Examples:\n" +
               "- 'GV PNT BTR' -> 'Peanut Butter'\n" +
               "- 'BNLS CHKN' -> 'Boneless Chicken'\n" +
               "- 'GV CHNK CHKN' -> 'Chunky Chicken'\n" +
               "- 'FOLGERS' -> 'Folgers Coffee'\n" +
               "- 'GV PARM 1602' -> 'Parmesan Cheese'\n\n" +
               "Item: " + itemName;
    }
} 