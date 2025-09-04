package com.smartgrocery.backend.service;

import java.io.FileWriter;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.smartgrocery.backend.entity.FavoriteRecipe;
import com.smartgrocery.backend.entity.FoodItem;
import com.smartgrocery.backend.repository.FavoriteRecipeRepository;
import com.smartgrocery.backend.repository.FoodItemRepository;
import com.smartgrocery.backend.service.YouTubeService;
import com.smartgrocery.backend.service.PromptService;
import com.smartgrocery.backend.service.ShelfLifeService;
import com.smartgrocery.backend.service.AIClientService;

@Service
public class OpenAiService {

    @Autowired
    private FoodItemRepository foodItemRepository;
    
    @Autowired
    private FavoriteRecipeRepository favoriteRecipeRepository;
    
    @Autowired
    private YouTubeService youTubeService;
    
    @Autowired
    private PromptService promptService;
    
    @Autowired
    private ShelfLifeService shelfLifeService;
    
    @Autowired
    private AIClientService aiClientService;
    
    // Single cache for successfully parsed items (by item name)
    private final Map<String, JSONObject> itemCache = new HashMap<>();
    
    // Feedback store for "NOT FOOD" items only (no persistent user items)
    private final Map<String, String> feedbackStore = new HashMap<>();
    private final String FEEDBACK_FILE = System.getProperty("user.dir") + "/feedback_store.json";

    public OpenAiService() {
        loadFeedbackFromFile();
    }

    // Helper for Levenshtein distance (fuzzy string match)
    private int levenshtein(String a, String b) {
        int[][] dp = new int[a.length() + 1][b.length() + 1];
        for (int i = 0; i <= a.length(); i++) dp[i][0] = i;
        for (int j = 0; j <= b.length(); j++) dp[0][j] = j;
        for (int i = 1; i <= a.length(); i++) {
            for (int j = 1; j <= b.length(); j++) {
                if (a.charAt(i - 1) == b.charAt(j - 1))
                    dp[i][j] = dp[i - 1][j - 1];
                else
                    dp[i][j] = 1 + Math.min(dp[i - 1][j - 1], Math.min(dp[i][j - 1], dp[i - 1][j]));
            }
        }
        return dp[a.length()][b.length()];
    }

    // Helper to create a feedback key using only the item name (lowercased, alphanumeric, no extra spaces)
    private String feedbackKey(String itemName) {
        return itemName.trim().toLowerCase().replaceAll("[^a-z0-9]", "").replaceAll("\\s+", "");
    }
    
    // Enhanced method to find existing items using both exact match and semantic similarity
    private JSONObject findExistingItemInDatabase(String ocrLine, String userEmail) {
        try {
            // Extract item name from the OCR line using the same pattern as LLM processing
            Pattern p = Pattern.compile("^(.*?)\\s+\\d{5,}(?:\\s+F)?\\s+([\\d.]+)");
            Matcher m = p.matcher(ocrLine);
            
            if (m.find()) {
                String originalItemName = m.group(1).trim();
                String price = m.group(2).trim();
                
                // Step 1: Try exact match on original abbreviated name first
                List<FoodItem> exactMatchItems = foodItemRepository.findByUserIdAndItemName(userEmail, originalItemName);
                if (!exactMatchItems.isEmpty()) {
                    FoodItem existingItem = exactMatchItems.get(0);
                    return createDbItemJson(originalItemName, existingItem, price);
                }
                
                // Step 2: Generate display name for semantic similarity check
                String displayName = aiClientService.callOpenAI(promptService.buildDisplayNamePrompt(originalItemName)).trim();
                
                // Step 3: Find semantically similar items in database
                List<FoodItem> allUserItems = foodItemRepository.findByUserId(userEmail);
                FoodItem bestMatch = findBestSemanticMatch(displayName, allUserItems);
                
                if (bestMatch != null) {
                    System.out.println("Found semantic match: " + bestMatch.getItemName() + " for " + displayName);
                    return createDbItemJson(originalItemName, bestMatch, price);
                }
            }
        } catch (Exception e) {
            System.err.println("Error finding existing item in database: " + e.getMessage());
        }
        
        return null; // Item not found in database
    }
    
    // Helper method to create database item JSON
    private JSONObject createDbItemJson(String originalItemName, FoodItem existingItem, String price) {
        JSONObject dbItem = new JSONObject();
        dbItem.put("item", originalItemName); // Keep original OCR name for reference
        dbItem.put("qty", existingItem.getQuantity() + 1); // Increment quantity
        dbItem.put("price", Double.parseDouble(price)); // Use new price from receipt
        dbItem.put("category", existingItem.getCategory());
        dbItem.put("displayName", normalizeToTitleCase(existingItem.getItemName())); // Use normalized stored friendly name
        dbItem.put("existsInDb", true); // Flag to indicate this came from DB
        
        // Add expiry date from DB if available
        if (existingItem.getExpiryDate() != null) {
            dbItem.put("expiryDate", existingItem.getExpiryDate().toString());
        } else {
            // Calculate expiry date if not stored (for old items)
            int shelfLifeDays = shelfLifeService.calculateShelfLifeDays(existingItem.getItemName(), existingItem.getCategory());
            LocalDate expiryDate = shelfLifeService.calculateExpiryDate(shelfLifeDays);
            dbItem.put("expiryDate", expiryDate.toString());
        }
        return dbItem;
    }
    
    // Find best semantic match using keyword similarity and fuzzy matching
    private FoodItem findBestSemanticMatch(String targetName, List<FoodItem> candidateItems) {
        if (candidateItems.isEmpty() || targetName == null || targetName.trim().isEmpty()) {
            return null;
        }
        
        FoodItem bestMatch = null;
        double bestScore = 0.0;
        final double SIMILARITY_THRESHOLD = 0.6; // Lowered threshold for better matching
        
        String targetLower = targetName.toLowerCase().trim();
        String[] targetWords = targetLower.split("\\s+");
        
        for (FoodItem item : candidateItems) {
            String itemName = item.getItemName().toLowerCase().trim();
            String[] itemWords = itemName.split("\\s+");
            
            // First check for exact case-insensitive match
            if (targetLower.equals(itemName)) {
                return item; // Perfect match, return immediately
            }
            
            // Calculate similarity score
            double score = calculateSimilarityScore(targetWords, itemWords, targetLower, itemName);
            
            if (score > bestScore && score >= SIMILARITY_THRESHOLD) {
                bestScore = score;
                bestMatch = item;
            }
        }
        
        return bestMatch;
    }
    
    // Calculate similarity score between two item names
    private double calculateSimilarityScore(String[] targetWords, String[] itemWords, String targetFull, String itemFull) {
        // Component 1: Word overlap score (most important)
        double wordOverlapScore = calculateWordOverlap(targetWords, itemWords);
        
        // Component 2: Fuzzy string matching score
        double fuzzyScore = 1.0 - ((double) levenshtein(targetFull, itemFull) / Math.max(targetFull.length(), itemFull.length()));
        
        // Component 3: Substring containment score
        double containmentScore = calculateContainmentScore(targetFull, itemFull);
        
        // Weighted combination (word overlap is most important for semantic similarity)
        return (0.6 * wordOverlapScore) + (0.25 * fuzzyScore) + (0.15 * containmentScore);
    }
    
    // Calculate word overlap between two sets of words
    private double calculateWordOverlap(String[] words1, String[] words2) {
        if (words1.length == 0 && words2.length == 0) return 1.0;
        Set<String> set1 = new HashSet<>();
        Set<String> set2 = new HashSet<>();
        for (String w : words1) set1.add(w);
        for (String w : words2) set2.add(w);
        int intersection = 0;
        for (String w : set1) if (set2.contains(w)) intersection++;
        return (double) intersection / (double) Math.max(set1.size(), set2.size());
    }

    private double calculateContainmentScore(String a, String b) {
        return (a.contains(b) || b.contains(a)) ? 1.0 : 0.0;
    }

    

    // Fuzzy feedback match: returns feedback type if found, else null
    private String fuzzyFeedbackByName(String itemName) {
        String name = itemName.trim().toLowerCase();
        for (String key : feedbackStore.keySet()) {
            if (levenshtein(name, key) <= 1) { // Levenshtein distance <= 1 for fuzzy match
                return feedbackStore.get(key);
            }
        }
        return null;
    }

    // Accepts full item JSON for 'not food' feedback
    public void markLineNotFood(JSONObject item, String userEmail) {
        System.out.println("markLineNotFood called with: " + item.toString() + " for user: " + userEmail);
        String key = feedbackKey(item.optString("item", ""));
        System.out.println("Feedback key for not-food: " + key);
        feedbackStore.put(key, "NOT FOOD");
        saveFeedbackToFile();
        
        // Remove from database if it exists for this user
        String originalItemName = item.optString("item", "");
        String displayName = item.optString("displayName", "");
        String itemNameForDb = !displayName.isEmpty() ? displayName : originalItemName;
        
        System.out.println("Attempting to remove from database: " + itemNameForDb + " (original: " + originalItemName + ") for user: " + userEmail);
        if (!itemNameForDb.isEmpty()) {
            try {
                List<FoodItem> existingItems = foodItemRepository.findByUserIdAndItemName(userEmail, itemNameForDb);
                System.out.println("Found " + existingItems.size() + " items to remove from database for user: " + userEmail);
                if (!existingItems.isEmpty()) {
                    FoodItem existingItem = existingItems.get(0);
                    foodItemRepository.delete(existingItem);
                    System.out.println("Removed from database (marked as not food): " + itemNameForDb + " for user: " + userEmail);
                } else {
                    System.out.println("No items found in database to remove for: " + itemNameForDb + " for user: " + userEmail);
                }
            } catch (Exception e) {
                System.err.println("Error removing item from database: " + e.getMessage());
                e.printStackTrace();
            }
        } else {
            System.err.println("Item name is empty, cannot remove from database");
        }
    }

    // Accepts full item JSON for user-added item
    public void addUserItem(JSONObject item, String userEmail) {
        System.out.println("addUserItem called with: " + item.toString() + " for user: " + userEmail);
        
        // Add to database directly (no persistent storage)
        try {
            String originalItemName = item.optString("item", "");
            String displayName = item.optString("displayName", "");
            // Use display name for database storage if available, otherwise use original name
            String itemNameForDb = !displayName.isEmpty() ? displayName : originalItemName;
            
            int quantity = item.optInt("qty", 1);
            double totalPrice = item.optDouble("price", 0.0);
            String category = item.optString("category", "Other"); // Default to "Other"
            
            // Get expiry date from AI calculation or calculate default
            LocalDate expiryDate;
            String expiryDateStr = item.optString("expiryDate", "");
            if (!expiryDateStr.isEmpty()) {
                try {
                    expiryDate = LocalDate.parse(expiryDateStr);
                } catch (Exception e) {
                    System.err.println("Error parsing expiry date: " + expiryDateStr + ", using default calculation");
                    int shelfLifeDays = shelfLifeService.calculateShelfLifeDays(itemNameForDb, category);
                    expiryDate = shelfLifeService.calculateExpiryDate(shelfLifeDays);
                }
            } else {
                int shelfLifeDays = shelfLifeService.calculateShelfLifeDays(itemNameForDb, category);
                expiryDate = shelfLifeService.calculateExpiryDate(shelfLifeDays);
            }
            
            // Get canonical name from AI calculation (like expiry date)
            String canonicalName = item.optString("canonicalName", "");
            if (canonicalName.isEmpty()) {
                // Fallback: use itemNameForDb if no canonical name provided
                canonicalName = itemNameForDb.toLowerCase();
            }
            
            // Calculate unit price (total price from frontend ÷ quantity)
            double unitPrice = quantity > 0 ? totalPrice / quantity : 0.0;
            
            System.out.println("Processing database operation for: " + itemNameForDb + " (original: " + originalItemName + "), qty: " + quantity + ", totalPrice: " + totalPrice + ", unitPrice: " + unitPrice + ", category: " + category);
            
            if (!itemNameForDb.isEmpty()) {
                // Check if item already exists in database using the friendly name
                List<FoodItem> existingItems = foodItemRepository.findByUserIdAndItemName(userEmail, itemNameForDb);
                System.out.println("Found " + existingItems.size() + " existing items in database for user: " + userEmail);
                
                if (!existingItems.isEmpty()) {
                    // Parse receipt timestamp to get the receipt date
                    String receiptTimestampStr = item.optString("receiptTimestamp", "");
                    LocalDate receiptDate = parseReceiptDate(receiptTimestampStr);
                    
                    // Find if there's an item from the same week
                    FoodItem sameWeekItem = findSameWeekItem(existingItems, receiptDate);
                    
                    if (sameWeekItem != null) {
                        // Same week: Update existing item quantity and price
                        int currentQuantity = sameWeekItem.getQuantity();
                        double currentPrice = sameWeekItem.getPrice().doubleValue();
                        
                        boolean existsInDb = item.optBoolean("existsInDb", false);
                        int updatedQuantity;
                        double updatedPrice;
                        
                        if (existsInDb) {
                            updatedQuantity = quantity; // Set to the quantity shown in frontend
                            updatedPrice = quantity * unitPrice; // Calculate total price = quantity × unit price
                            System.out.println("Setting quantity for existing DB item (same week): " + itemNameForDb + " to " + quantity + " (price = " + quantity + " × " + unitPrice + " = " + updatedPrice + ")");
                        } else {
                            updatedQuantity = currentQuantity + quantity; // Add to existing
                            updatedPrice = currentPrice + (quantity * unitPrice); // Add new total price to existing
                            System.out.println("Adding to existing item (same week): " + itemNameForDb + " (" + currentQuantity + " + " + quantity + " = " + updatedQuantity + ", price: " + currentPrice + " + " + (quantity * unitPrice) + " = " + updatedPrice + ")");
                        }
                        
                        sameWeekItem.setQuantity(updatedQuantity);
                        sameWeekItem.setPrice(BigDecimal.valueOf(updatedPrice));
                        sameWeekItem.setReceiptDate(receiptDate);
                        sameWeekItem.setCategory(category); // Update category
                        sameWeekItem.setExpiryDate(expiryDate); // Update expiry date
                        sameWeekItem.setCanonicalName(canonicalName); // Update canonical name
                        
                        foodItemRepository.save(sameWeekItem);
                        System.out.println("Updated existing item (same week): " + itemNameForDb + " with quantity: " + updatedQuantity + ", price: " + updatedPrice);
                    } else {
                        // Different week: Create new entry
                        double newItemTotalPrice = quantity * unitPrice; // Calculate total price for new item
                        System.out.println("Creating new entry (different week) for: " + itemNameForDb + " (price = " + quantity + " × " + unitPrice + " = " + newItemTotalPrice + ")");
                        createNewFoodItem(itemNameForDb, quantity, newItemTotalPrice, category, userEmail, receiptDate, expiryDate, canonicalName);
                    }
                } else {
                    // Create new item
                    String receiptTimestampStr = item.optString("receiptTimestamp", "");
                    LocalDate receiptDate = parseReceiptDate(receiptTimestampStr);
                    double newItemTotalPrice = quantity * unitPrice; // Calculate total price for new item
                    System.out.println("Creating first entry for: " + itemNameForDb + " (price = " + quantity + " × " + unitPrice + " = " + newItemTotalPrice + ")");
                    createNewFoodItem(itemNameForDb, quantity, newItemTotalPrice, category, userEmail, receiptDate, expiryDate, canonicalName);
                }
            } else {
                System.err.println("Item name is empty, skipping database operation");
            }
        } catch (Exception e) {
            System.err.println("Error adding user item to database: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public String extractGroceryItems(String ocrText, String userEmail) {
        Logger log = LoggerFactory.getLogger(OpenAiService.class);
        // Clear cache at the start of each receipt upload to ensure independence
        itemCache.clear();
        log.debug("NEW RECEIPT: cache cleared");
        
        List<String> candidateLines = preFilterLines(ocrText);
        List<String> uncachedLines = new ArrayList<>();
        log.debug("Candidate lines count={}", candidateLines.size());
        
        // Check which lines need LLM processing
        for (String line : candidateLines) {
            String normLine = normalizeLine(line);
            boolean foundCached = false;
            boolean foundInDb = false;
            log.debug("Line: '{}' (normalized='{}')", line, normLine);
            
            // First check if we have a cached item for this line
            for (JSONObject cachedItem : itemCache.values()) {
                if (isLineMatchItem(line, cachedItem)) {
                    foundCached = true;
                    log.debug("Matched cached item for line: {}", line);
                    break;
                }
            }
            
            // If not cached, check if item exists in user's database (for display name only)
            if (!foundCached) {
                String itemName = extractItemName(line);
                List<FoodItem> existingItems = foodItemRepository.findByUserIdAndItemName(userEmail, itemName);
                if (!existingItems.isEmpty()) {
                    // Item exists in DB - create receipt item using DB display name but receipt quantity/price
                    FoodItem dbItem = existingItems.get(0);
                    JSONObject receiptItem = createReceiptItemFromDb(line, dbItem);
                    if (receiptItem != null) {
                        String itemKey = feedbackKey(itemName);
                        itemCache.put(itemKey, receiptItem);
                        foundInDb = true;
                        log.debug("Found in DB: '{}' -> cached with displayName '{}'", itemName, dbItem.getItemName());
                    }
                }
            }
            
            // Only send to OpenAI if not cached and not in database
            if (!foundCached && !foundInDb) {
                uncachedLines.add(line);
            }
        }

        // Process uncached lines with LLM
        if (!uncachedLines.isEmpty()) {
            log.debug("Processing {} uncached lines with LLM", uncachedLines.size());
            String llmPrompt = buildLlmPromptNumbered(uncachedLines);
            Map<Integer, String> llmLabels = callLlmForNumberedLabels(llmPrompt, uncachedLines.size());
            
            // Parse and cache successful items
            Pattern p = Pattern.compile("^(.*?)\\s+\\d{5,}(?:\\s+F)?\\s+([\\d.]+)");
            for (int i = 0; i < uncachedLines.size(); i++) {
                String line = uncachedLines.get(i);
                String label = llmLabels.getOrDefault(i, "NOT FOOD");
                log.debug("LLM label for line[{}] '{}': {}", i + 1, line, label);
                
                if (label.startsWith("FOOD|")) {
                    // Extract category, display name, and shelf life from label (format: "FOOD|Category|DisplayName|ShelfLifeDays")
                    String[] parts = label.split("\\|");
                    String category = parts.length > 1 ? parts[1] : "Other"; // Category is after "FOOD|"
                    String displayName = null;
                    int shelfLifeDays = 7; // Default 7 days if not provided
                    
                    if (parts.length > 2) {
                        displayName = parts[2]; // Display name is after "FOOD|Category|"
                    }
                    
                    if (parts.length > 3) {
                        try {
                            shelfLifeDays = Integer.parseInt(parts[3].trim()); // Shelf life is after "FOOD|Category|DisplayName|"
                        } catch (NumberFormatException e) {
                            log.debug("Invalid shelf life '{}', fallback 7 days", parts[3]);
                            shelfLifeDays = 7; // Fallback to 7 days
                        }
                    }
                    
                    Matcher m = p.matcher(line);
                    if (m.find()) {
                        String itemName = m.group(1).trim();
                        String price = m.group(2).trim();
                        log.debug("Parsed itemName='{}', price='{}', category='{}', shelfLifeDays={}", itemName, price, category, shelfLifeDays);
                        
                        // Generate display name if not provided by AI
                        if (displayName == null || displayName.trim().isEmpty()) {
                            displayName = aiClientService.callOpenAI(promptService.buildDisplayNamePrompt(itemName)).trim();
                            log.debug("Generated displayName via AI: '{}'", displayName);
                        }
                        
                        // Normalize display name to Title Case
                        displayName = normalizeToTitleCase(displayName);
                        
                        try {
                            if (price.matches("^[0-9]+(\\.[0-9]+)?$")) {
                                // Calculate expiry date from current date + shelf life days
                                LocalDate expiryDate = LocalDate.now().plusDays(shelfLifeDays);
                                
                                JSONObject itemJson = new JSONObject();
                                itemJson.put("item", itemName);
                                itemJson.put("qty", 1); // Each receipt line = 1 item
                                itemJson.put("price", Double.parseDouble(price));
                                itemJson.put("category", category);
                                itemJson.put("displayName", displayName); // Add normalized display name
                                itemJson.put("expiryDate", expiryDate.toString()); // Add calculated expiry date
                                
                                // Cache by item name
                                String itemKey = feedbackKey(itemName);
                                itemCache.put(itemKey, itemJson);
                                log.debug("Cached parsed item: {}", itemJson);
                            } else {
                                log.debug("Skipping line due to invalid price: '{}' (line: '{}')", price, line);
                            }
                        } catch (Exception ex) {
                            log.debug("Error parsing price '{}' for line '{}': {}", price, line, ex.getMessage());
                        }
                    }
                }
            }
        }

        // Build final grocery list
        List<JSONObject> groceryItems = new ArrayList<>();
        Set<String> seenKeys = new HashSet<>();
        
        log.debug("Finalizing grocery list. Cached items={}, candidateLines={}", itemCache.size(), candidateLines.size());
        for (String line : candidateLines) {
            JSONObject item = findCachedItemForLine(line);
            if (item != null) {
                String displayNameKey = feedbackKey(item.optString("displayName", item.optString("item", "")));
                if (!seenKeys.contains(displayNameKey)) {
                    groceryItems.add(item);
                    seenKeys.add(displayNameKey);
                } else {
                    log.debug("Duplicate displayNameKey '{}' skipped", displayNameKey);
                }
            }
        }
        log.debug("Final grocery items count={}", groceryItems.size());
        return groceryItems.toString();
    }



    // Get meal recommendations based on stored items
    public String getRecommendations() {
        try {
            // Get user's recent food items
            List<FoodItem> userItems = foodItemRepository.findByUserIdOrderByReceiptDateDesc("default");
            
            if (userItems.isEmpty()) {
                return "No food items found. Upload some receipts first!";
            }
            
            // Build prompt for LLM
            String prompt = buildRecommendationPrompt(userItems);
            
            // Call OpenAI for recommendations
            String recommendations = callOpenAIForRecommendations(prompt);
            
            return recommendations;
        } catch (Exception e) {
            return "Error getting recommendations: " + e.getMessage();
        }
    }

    // Build prompt for meal recommendations
    private String buildRecommendationPrompt(List<FoodItem> items) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("Based on these grocery items, suggest 3 simple meals that can be made with these ingredients. ");
        prompt.append("Format your response as a JSON array with objects containing 'name', 'description', and 'ingredients' fields.\n\n");
        prompt.append("Available ingredients:\n");
        
        // Group items by category for better organization
        Map<String, List<FoodItem>> itemsByCategory = items.stream()
            .collect(Collectors.groupingBy(item -> item.getCategory() != null ? item.getCategory() : "Other"));
        
        for (Map.Entry<String, List<FoodItem>> entry : itemsByCategory.entrySet()) {
            prompt.append(entry.getKey()).append(":\n");
            for (FoodItem item : entry.getValue()) {
                prompt.append("- ").append(item.getItemName()).append(" (Qty: ").append(item.getQuantity()).append(")\n");
            }
        }
        
        // Add spending information
        BigDecimal totalSpent = items.stream()
            .map(item -> item.getPrice().multiply(BigDecimal.valueOf(item.getQuantity())))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        
        prompt.append("\nTotal items: ").append(items.size());
        prompt.append("\nTotal spent: $").append(totalSpent);
        prompt.append("\n\nSuggest budget-friendly, simple meals that use these ingredients.");
        
        return prompt.toString();
    }

    // Call OpenAI for recommendations
    private String callOpenAIForRecommendations(String prompt) {
        return aiClientService.callOpenAI(prompt, 0.7, 42); // Slightly more creative for recommendations
    }

    // Helper to find cached item for a given OCR line
    private JSONObject findCachedItemForLine(String line) {
        for (JSONObject cachedItem : itemCache.values()) {
            if (isLineMatchItem(line, cachedItem)) {
                return cachedItem;
            }
        }
        return null;
    }

    // Helper to check if OCR line matches a cached item
    private boolean isLineMatchItem(String line, JSONObject item) {
        String itemName = item.optString("item", "").toLowerCase();
        String lineLower = line.toLowerCase();
        return lineLower.contains(itemName) || itemName.contains(lineLower.replaceAll("[^a-z0-9]", ""));
    }

    private List<String> preFilterLines(String ocrText) {
        List<String> candidateLines = new ArrayList<>();
        for (String line : ocrText.split("\\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            // Skip lines that are totals, taxes, payment, etc.
            if (trimmed.matches(".*(TOTAL|TAX|SUBTOTAL|CHANGE|CASH|DEBIT|CREDIT|PAYMENT|BALANCE|REFUND|# ITEMS|SCAN|APP|SOLD|DATE|TIME|\\d{2}/\\d{2}/\\d{2}).*")) continue;
            // Must contain a price (e.g., 1.99, 12.50)
            if (!trimmed.matches(".*\\d+\\.\\d{2}.*")) continue;
            candidateLines.add(trimmed);
        }
        return candidateLines;
    }

    private String buildLlmPromptNumbered(List<String> lines) {
        return promptService.buildReceiptProcessingPrompt(lines);
    }

    private Map<Integer, String> callLlmForNumberedLabels(String prompt, int expectedCount) {
        try {
            String response = aiClientService.callOpenAI(prompt);
            return parseLabelResponse(response, expectedCount);
        } catch (Exception e) {
            System.err.println("Error calling AI for numbered labels: " + e.getMessage());
            return new HashMap<>();
        }
    }

    private Map<Integer, String> parseLabelResponse(String response, int expectedCount) {
        Map<Integer, String> labelMap = new HashMap<>();
        Pattern labelPattern = Pattern.compile("^(\\d+)\\.\\s*(FOOD\\|([^\\n]+)|NOT FOOD)", Pattern.CASE_INSENSITIVE);
        for (String label : response.split("\n")) {
            Matcher m = labelPattern.matcher(label.trim());
            if (m.find()) {
                int idx = Integer.parseInt(m.group(1)) - 1;
                String value = m.group(2).toUpperCase();
                labelMap.put(idx, value);
            }
        }
        if (labelMap.size() != expectedCount) {
            System.out.println("Warning: LLM numbered label count does not match line count! Expected: " + expectedCount + ", Got: " + labelMap.size());
        }
        return labelMap;
    }

    private String normalizeLine(String line) {
        return line.trim().toLowerCase().replaceAll("[^a-z0-9. ]", "").replaceAll("\\s+", " ");
    }

    public void saveFeedbackToFile() {
        try (FileWriter writer = new FileWriter(FEEDBACK_FILE)) {
            JSONObject obj = new JSONObject(feedbackStore);
            writer.write(obj.toString());
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void loadFeedbackFromFile() {
        try {
            String content = new String(Files.readAllBytes(Paths.get(FEEDBACK_FILE)));
            JSONObject obj = new JSONObject(content);
            for (String key : obj.keySet()) {
                feedbackStore.put(key, obj.getString(key));
            }
        } catch (IOException e) {
            // File may not exist on first run, that's OK
        }
    }
    
    // Helper method to parse receipt timestamp to LocalDate
    private LocalDate parseReceiptDate(String receiptTimestamp) {
        if (receiptTimestamp == null || receiptTimestamp.trim().isEmpty()) {
            return LocalDate.now();
        }
        
        try {
            // Parse ISO timestamp (e.g., "2025-08-01T23:45:40.921Z")
            return LocalDate.parse(receiptTimestamp.substring(0, 10));
        } catch (Exception e) {
            System.err.println("Error parsing receipt timestamp: " + receiptTimestamp + " - using current date");
            return LocalDate.now();
        }
    }
    
    // Helper method to find an item from the same week
    private FoodItem findSameWeekItem(List<FoodItem> existingItems, LocalDate receiptDate) {
        WeekFields weekFields = WeekFields.ISO; // Use ISO week definition
        int receiptWeek = receiptDate.get(weekFields.weekOfWeekBasedYear());
        int receiptYear = receiptDate.get(weekFields.weekBasedYear());
        
        for (FoodItem item : existingItems) {
            LocalDate itemDate = item.getReceiptDate();
            int itemWeek = itemDate.get(weekFields.weekOfWeekBasedYear());
            int itemYear = itemDate.get(weekFields.weekBasedYear());
            
            if (receiptWeek == itemWeek && receiptYear == itemYear) {
                return item; // Found item from same week
            }
        }
        
        return null; // No item from same week found
    }
    
    // Helper method to create a new food item
    private void createNewFoodItem(String itemName, int quantity, double price, String category, String userEmail, LocalDate receiptDate, LocalDate expiryDate, String canonicalName) {
        FoodItem foodItem = new FoodItem();
        foodItem.setItemName(normalizeToTitleCase(itemName)); // Store normalized friendly name in database
        foodItem.setCanonicalName(canonicalName); // Store AI-canonicalized name (already calculated)
        foodItem.setPrice(BigDecimal.valueOf(price));
        foodItem.setQuantity(quantity);
        foodItem.setReceiptDate(receiptDate);
        foodItem.setUserId(userEmail);
        foodItem.setCategory(category); // Set category for new item
        foodItem.setExpiryDate(expiryDate); // Set AI-calculated expiry date
        
        foodItemRepository.save(foodItem);
        System.out.println("Added to database (new entry): " + normalizeToTitleCase(itemName) + " (canonical: " + canonicalName + ") for user: " + userEmail + " on " + receiptDate + " (expires: " + expiryDate + ")");
    }
    
    // Overloaded method for backward compatibility (when canonical name needs to be calculated)
    private void createNewFoodItem(String itemName, int quantity, double price, String category, String userEmail, LocalDate receiptDate, LocalDate expiryDate) {
        // Canonicalize ingredient name using AI (like expiry calculation)
        String canonicalName = normalizeToTitleCase(itemName);
        createNewFoodItem(itemName, quantity, price, category, userEmail, receiptDate, expiryDate, canonicalName);
    }
    
    // Overloaded method for backward compatibility (calculates expiry date based on category)
    private void createNewFoodItem(String itemName, int quantity, double price, String category, String userEmail, LocalDate receiptDate) {
        // Default expiry calculation for manually added items without AI
        int shelfLifeDays = shelfLifeService.calculateShelfLifeDays(itemName, category);
        LocalDate expiryDate = shelfLifeService.calculateExpiryDate(receiptDate, shelfLifeDays);
        createNewFoodItem(itemName, quantity, price, category, userEmail, receiptDate, expiryDate);
    }
    
    // Helper method to normalize text to Title Case (e.g., "PEANUT BUTTER" -> "Peanut Butter")
    private String normalizeToTitleCase(String text) {
        if (text == null || text.trim().isEmpty()) {
            return text;
        }
        
        String[] words = text.toLowerCase().trim().split("\\s+");
        StringBuilder titleCase = new StringBuilder();
        
        for (int i = 0; i < words.length; i++) {
            String word = words[i];
            if (word.length() > 0) {
                // Capitalize first letter, keep rest lowercase
                titleCase.append(Character.toUpperCase(word.charAt(0)));
                if (word.length() > 1) {
                    titleCase.append(word.substring(1));
                }
                
                // Add space between words (except for last word)
                if (i < words.length - 1) {
                    titleCase.append(" ");
                }
            }
        }
        
        return titleCase.toString();
    }

    // Get grocery items by date range for the grocery tracker
    public String getGroceryItemsByDateRange(String userEmail, String startDate, String endDate) {
        try {
            List<FoodItem> items;
            
            if (startDate != null && endDate != null) {
                LocalDate start = LocalDate.parse(startDate);
                LocalDate end = LocalDate.parse(endDate);
                items = foodItemRepository.findByReceiptDateBetweenAndUserId(start, end, userEmail);
            } else {
                items = foodItemRepository.findByUserIdOrderByReceiptDateDesc(userEmail);
            }
            
            // Convert to JSON format with expiry status
            JSONArray jsonArray = new JSONArray();
            for (FoodItem item : items) {
                JSONObject itemJson = new JSONObject();
                itemJson.put("id", item.getId());
                itemJson.put("itemName", item.getItemName());
                itemJson.put("quantity", item.getQuantity());
                itemJson.put("totalSpent", item.getPrice()); // Renamed from price to totalSpent
                itemJson.put("category", item.getCategory());
                itemJson.put("receiptDate", item.getReceiptDate().toString());
                itemJson.put("createdAt", item.getCreatedAt() != null ? item.getCreatedAt().toString() : "");
                
                // Calculate expiry status from stored expiry date (no AI call needed!)
                String expiryStatus = shelfLifeService.calculateExpiryStatus(item.getExpiryDate());
                itemJson.put("expiryStatus", expiryStatus);
                
                jsonArray.put(itemJson);
            }
            
            return jsonArray.toString();
        } catch (Exception e) {
            System.err.println("Error fetching grocery items: " + e.getMessage());
            e.printStackTrace();
            return "[]";
        }
    }
    
    // Mark item as completed (reduce quantity or delete from database)
    public boolean markItemCompleted(Long itemId, String userEmail, int quantityToComplete) {
        try {
            // Find the item and verify ownership
            FoodItem item = foodItemRepository.findById(itemId).orElse(null);
            if (item != null && item.getUserId().equals(userEmail)) {
                int currentQuantity = item.getQuantity();
                
                if (quantityToComplete >= currentQuantity) {
                    // Complete entire item - delete from database
                    foodItemRepository.delete(item);
                    System.out.println("Item completely consumed and deleted: " + item.getItemName() + " for user: " + userEmail);
                } else {
                    // Partial completion - reduce quantity but keep total price unchanged
                    int remainingQuantity = currentQuantity - quantityToComplete;
                    item.setQuantity(remainingQuantity);
                    foodItemRepository.save(item);
                    System.out.println("Item partially consumed: " + item.getItemName() + " - reduced from " + currentQuantity + " to " + remainingQuantity + " for user: " + userEmail);
                }
                return true;
            } else {
                System.out.println("Item not found or not owned by user: " + itemId + " for user: " + userEmail);
                return false;
            }
        } catch (Exception e) {
            System.err.println("Error marking item as completed: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }
    
    // Overloaded method for backward compatibility (complete entire item)
    public boolean markItemCompleted(Long itemId, String userEmail) {
        return markItemCompleted(itemId, userEmail, Integer.MAX_VALUE); // Complete entire item
    }

    // Extract item name from receipt line
    private String extractItemName(String line) {
        Pattern p = Pattern.compile("^(.*?)\\s+\\d{5,}(?:\\s+F)?\\s+[\\d.]+");
        Matcher m = p.matcher(line);
        if (m.find()) {
            return m.group(1).trim();
        }
        return "";
    }

    // Create receipt item using DB display name but receipt quantity/price
    private JSONObject createReceiptItemFromDb(String line, FoodItem dbItem) {
        try {
            Pattern p = Pattern.compile("^(.*?)\\s+\\d{5,}(?:\\s+F)?\\s+([\\d.]+)");
            Matcher m = p.matcher(line);
            if (m.find()) {
                String itemName = m.group(1).trim();
                String price = m.group(2).trim();
                
                if (price.matches("^[0-9]+(\\.[0-9]+)?$")) {
                    JSONObject itemJson = new JSONObject();
                    itemJson.put("item", itemName);
                    itemJson.put("qty", 1); // Always 1 for each receipt line
                    itemJson.put("price", Double.parseDouble(price));
                    itemJson.put("category", dbItem.getCategory());
                    itemJson.put("displayName", dbItem.getItemName()); // Use DB display name
                    
                    // Use existing expiry date from DB or calculate new one
                    if (dbItem.getExpiryDate() != null) {
                        itemJson.put("expiryDate", dbItem.getExpiryDate().toString());
                    } else {
                        // Calculate expiry date if not stored (for old items)
                        int shelfLifeDays = shelfLifeService.calculateShelfLifeDays(dbItem.getItemName(), dbItem.getCategory());
                        LocalDate expiryDate = shelfLifeService.calculateExpiryDate(shelfLifeDays);
                        itemJson.put("expiryDate", expiryDate.toString());
                    }
                    
                    return itemJson;
                } else {
                    System.out.println("Invalid price format for line: " + line);
                }
            }
        } catch (Exception e) {
            System.err.println("Error creating receipt item from DB: " + e.getMessage());
        }
        return null;
    }

    // Extract quantity from receipt line (handles "2 MILK", "BREAD @ 3", etc.)
    private int extractQuantityFromLine(String line) {
        try {
            // Pattern 1: Number at the beginning "2 MILK", "3 BREAD"
            Pattern pattern1 = Pattern.compile("^(\\d+)\\s+[A-Z]");
            Matcher matcher1 = pattern1.matcher(line.trim());
            if (matcher1.find()) {
                int qty = Integer.parseInt(matcher1.group(1));
                System.out.println("Found quantity pattern '# ITEM': " + qty + " in line: " + line);
                return qty;
            }
            
            // Pattern 2: "ITEM @ #", "ITEM @# "
            Pattern pattern2 = Pattern.compile("@\\s*(\\d+)");
            Matcher matcher2 = pattern2.matcher(line);
            if (matcher2.find()) {
                int qty = Integer.parseInt(matcher2.group(1));
                System.out.println("Found quantity pattern 'ITEM @ #': " + qty + " in line: " + line);
                return qty;
            }
            
            // Pattern 3: "# X ITEM", "2 X MILK"
            Pattern pattern3 = Pattern.compile("^(\\d+)\\s*[Xx]\\s+");
            Matcher matcher3 = pattern3.matcher(line.trim());
            if (matcher3.find()) {
                int qty = Integer.parseInt(matcher3.group(1));
                System.out.println("Found quantity pattern '# X ITEM': " + qty + " in line: " + line);
                return qty;
            }
            
            // Default: 1 item per line
            return 1;
        } catch (Exception e) {
            System.err.println("Error extracting quantity from line: " + line + " - " + e.getMessage());
            return 1;
        }
    }

    // Get meal recommendations based on user's current inventory
    public String getMealRecommendations(String userEmail, String mealType, String difficulty, String maxPrepTime, int limit) {
        try {
            System.out.println("DEBUG: getMealRecommendations called with userEmail: " + userEmail);
            System.out.println("DEBUG: mealType: " + mealType + ", difficulty: " + difficulty + ", maxPrepTime: " + maxPrepTime + ", limit: " + limit);
            
            // Get user's current inventory
            List<FoodItem> userItems = foodItemRepository.findByUserId(userEmail);
            
            System.out.println("DEBUG: Found " + userItems.size() + " items for user: " + userEmail);
            if (userItems.size() > 0) {
                System.out.println("DEBUG: Sample items: " + userItems.stream().limit(3).map(item -> item.getItemName()).collect(Collectors.joining(", ")));
            }
            
            if (userItems.isEmpty()) {
                System.out.println("DEBUG: No items found for user, returning empty array");
                return "[]"; // No items to base recommendations on
            }
            
            // Create ingredient list for AI
            StringBuilder ingredientsList = new StringBuilder();
            for (FoodItem item : userItems) {
                if (item.getQuantity() > 0) { // Only include items with quantity > 0
                    ingredientsList.append("- ").append(item.getItemName())
                                  .append(" (").append(item.getCategory()).append(")")
                                  .append(" - Qty: ").append(item.getQuantity()).append("\n");
                }
            }
            
            // Create meal type specific instructions with explicit examples
            String mealTypeInstruction = "Suggest any type of recipe that can be made with the available ingredients.";
            if (!mealType.isEmpty() && !mealType.equals("Any")) {
                switch (mealType.toLowerCase()) {
                    case "breakfast":
                        mealTypeInstruction = "ABSOLUTE REQUIREMENT: ONLY breakfast/morning dishes allowed. Examples: scrambled eggs, pancakes, french toast, oatmeal, breakfast smoothies, cereal, bagels, breakfast sandwiches. FORBIDDEN: any lunch, dinner, dessert, or soup items.";
                        break;
                    case "lunch":
                        mealTypeInstruction = "ABSOLUTE REQUIREMENT: ONLY lunch/midday dishes allowed. Examples: sandwiches, wraps, salads, light soups, pasta salads, grain bowls. FORBIDDEN: heavy dinner dishes, breakfast items, desserts.";
                        break;
                    case "dinner":
                        mealTypeInstruction = "ABSOLUTE REQUIREMENT: ONLY dinner/main course dishes allowed. Examples: pasta dishes, meat entrees, casseroles, stir-fries, roasted dishes, hearty stews. FORBIDDEN: breakfast items, light lunches, desserts.";
                        break;
                    case "dessert":
                        mealTypeInstruction = "ABSOLUTE REQUIREMENT: ONLY sweet dessert dishes allowed. Examples: cakes, cookies, pies, puddings, ice cream, brownies, fruit desserts, sweet pastries. FORBIDDEN: any savory dishes, main courses, soups, chicken dishes.";
                        break;
                    case "snack":
                        mealTypeInstruction = "ABSOLUTE REQUIREMENT: ONLY snack/small bite dishes allowed. Examples: chips, crackers, nuts, fruit snacks, trail mix, energy bites, small appetizers. FORBIDDEN: full meals, main courses, desserts.";
                        break;
                    case "soup":
                        mealTypeInstruction = "ABSOLUTE REQUIREMENT: ONLY liquid-based soup dishes allowed. Examples: vegetable soup, chicken broth, tomato soup, chowders, bisques, stews, broths, gazpacho. FORBIDDEN: solid dishes, muffins, breads, main courses.";
                        break;
                    case "brunch":
                        mealTypeInstruction = "ABSOLUTE REQUIREMENT: ONLY brunch dishes allowed. Examples: eggs benedict, quiche, breakfast casseroles, pancakes, waffles, brunch salads. FORBIDDEN: heavy dinner dishes, pure desserts.";
                        break;
                    default:
                        mealTypeInstruction = "STRICT FOCUS: Only " + mealType + " category recipes. Verify each recipe truly belongs to this category.";
                }
            }

            // Ensure all parameters are non-null and properly formatted
            String safeMealType = (mealType == null || mealType.isEmpty()) ? "Any" : mealType;
            String safeDifficulty = (difficulty == null || difficulty.isEmpty()) ? "Any" : difficulty;
            String safeMaxPrepTime = (maxPrepTime == null || maxPrepTime.isEmpty()) ? "Any" : maxPrepTime;
            String safeIngredientsList = ingredientsList.toString();
            String safeMealTypeInstruction = mealTypeInstruction;
            
            String prompt = String.format(
                "Based on the available grocery items, suggest %s recipes that can be made with these ingredients.\n\n" +
                "AVAILABLE INGREDIENTS:\n%s\n\n" +
                "MEAL TYPE REQUIREMENT: %s\n" +
                "%s\n\n" +
                "FILTERS:\n" +
                "- Difficulty: %s\n" +
                "- Max Prep Time: %s\n\n" +
                "IMPORTANT RULES:\n" +
                "1. MEAL TYPE: All recipes must be %s dishes\n" +
                "2. Use at least 2-3 of the available ingredients in each recipe\n" +
                "3. Be creative but realistic with the available ingredients\n" +
                "4. Return up to %d recipes\n" +
                "5. The mealType field in JSON must be exactly '%s'\n\n" +
                "EXAMPLES OF WHAT TO SUGGEST:\n" +
                "- For Dessert: sweet treats using available ingredients (ice cream, cakes, puddings, etc.)\n" +
                "- For Soup: liquid-based dishes using available ingredients (broths, stews, etc.)\n" +
                "- For Breakfast: morning foods using available ingredients (eggs, pancakes, etc.)\n" +
                "- For Lunch: midday meals using available ingredients (sandwiches, salads, etc.)\n" +
                "- For Dinner: main courses using available ingredients (pasta, meat dishes, etc.)\n\n" +
                "WHAT NOT TO SUGGEST:\n" +
                "- Don't suggest chicken dishes for desserts\n" +
                "- Don't suggest sweet treats for soup category\n" +
                "- Don't suggest dinner items for breakfast category\n\n" +
                "Return EXACTLY this JSON format:\n" +
                "[\n" +
                "  {\n" +
                "    \"title\": \"Recipe Name\",\n" +
                "    \"description\": \"Brief description\",\n" +
                "    \"prepTime\": \"15 minutes\",\n" +
                "    \"difficulty\": \"Easy\",\n" +
                "    \"mealType\": \"%s\",\n" +
                "    \"ingredients\": [\"ingredient1\", \"ingredient2\"],\n" +
                "    \"usedIngredients\": [\"available_ingredient1\", \"available_ingredient2\"],\n" +
                "    \"searchQuery\": \"how to make recipe name easy tutorial\"\n" +
                "  }\n" +
                "]",
                safeMealType,
                safeIngredientsList,
                safeMealType,
                safeMealTypeInstruction,
                safeDifficulty,
                safeMaxPrepTime,
                safeMealType,
                limit,
                safeMealType,
                safeMealType
            );

            System.out.println("DEBUG: Sending request to OpenAI with prompt length: " + prompt.length());
            
            String content = aiClientService.callOpenAIWithDebug(prompt);

            System.out.println("AI meal recommendations: " + content);
            return content.trim();
            
        } catch (Exception e) {
            System.err.println("Error getting meal recommendations: " + e.getMessage());
            e.printStackTrace();
            return "[]";
        }
    }

    // Get enhanced meal recommendations with YouTube videos
    public String getEnhancedMealRecommendations(String userEmail, String mealType, String difficulty, String maxPrepTime, int limit, int offset) {
        try {
            // Get AI meal recommendations
            String aiRecommendations = getMealRecommendations(userEmail, mealType, difficulty, maxPrepTime, limit);
            JSONArray recipes = new JSONArray(aiRecommendations);
            
            // Enhanced recommendations with video data
            JSONArray enhancedRecommendations = new JSONArray();
            
            for (int i = 0; i < recipes.length(); i++) {
                JSONObject recipe = recipes.getJSONObject(i);
                
                // Search for YouTube videos for this recipe
                String searchQuery = recipe.optString("searchQuery", recipe.optString("title", "") + " recipe");
                List<JSONObject> videos = youTubeService.searchRecipeVideos(searchQuery, 1); // Get top video
                
                // Enhanced recipe object
                JSONObject enhancedRecipe = new JSONObject();
                enhancedRecipe.put("id", "recipe_" + System.currentTimeMillis() + "_" + i);
                enhancedRecipe.put("title", recipe.optString("title", ""));
                enhancedRecipe.put("description", recipe.optString("description", ""));
                enhancedRecipe.put("prepTime", recipe.optString("prepTime", ""));
                enhancedRecipe.put("difficulty", recipe.optString("difficulty", "Easy"));
                enhancedRecipe.put("mealType", recipe.optString("mealType", "Any"));
                enhancedRecipe.put("ingredients", recipe.optJSONArray("ingredients"));
                enhancedRecipe.put("usedIngredients", recipe.optJSONArray("usedIngredients"));
                
                // Add video information
                if (!videos.isEmpty()) {
                    JSONObject video = videos.get(0);
                    enhancedRecipe.put("youtubeVideoId", video.optString("videoId", ""));
                    enhancedRecipe.put("youtubeTitle", video.optString("title", ""));
                    enhancedRecipe.put("youtubeThumbnail", video.optString("thumbnail", ""));
                    enhancedRecipe.put("youtubeChannel", video.optString("channelTitle", ""));
                    enhancedRecipe.put("youtubeDuration", video.optString("duration", ""));
                    enhancedRecipe.put("youtubeViews", video.optString("viewCount", "0"));
                } else {
                    // No video found - use placeholder
                    enhancedRecipe.put("youtubeVideoId", "");
                    enhancedRecipe.put("youtubeTitle", recipe.optString("title", "") + " Recipe");
                    enhancedRecipe.put("youtubeThumbnail", "https://via.placeholder.com/320x180?text=Recipe+Video");
                    enhancedRecipe.put("youtubeChannel", "Recipe Channel");
                    enhancedRecipe.put("youtubeDuration", "10:00");
                    enhancedRecipe.put("youtubeViews", "0");
                }
                
                // Check if this recipe is favorited by the user
                boolean isFavorited = favoriteRecipeRepository.existsByUserIdAndYoutubeVideoId(
                    userEmail, enhancedRecipe.optString("youtubeVideoId", ""));
                enhancedRecipe.put("isFavorited", isFavorited);
                
                enhancedRecommendations.put(enhancedRecipe);
            }
            
            // Apply pagination logic
            JSONArray paginatedRecipes = new JSONArray();
            int startIndex = offset;
            int endIndex = Math.min(startIndex + limit, enhancedRecommendations.length());
            
            for (int i = startIndex; i < endIndex; i++) {
                paginatedRecipes.put(enhancedRecommendations.get(i));
            }
            
            JSONObject result = new JSONObject();
            result.put("recipes", paginatedRecipes);
            result.put("totalCount", enhancedRecommendations.length());
            result.put("hasMore", endIndex < enhancedRecommendations.length());
            result.put("actualRecipeCount", enhancedRecommendations.length());
            
            System.out.println("Returning " + paginatedRecipes.length() + " recipes out of " + enhancedRecommendations.length() + " total");
            
            return result.toString();
            
        } catch (Exception e) {
            System.err.println("Error getting enhanced meal recommendations: " + e.getMessage());
            e.printStackTrace();
            
            // Return empty result
            JSONObject emptyResult = new JSONObject();
            emptyResult.put("recipes", new JSONArray());
            emptyResult.put("totalCount", 0);
            emptyResult.put("hasMore", false);
            return emptyResult.toString();
        }
    }

    // Add recipe to favorites
    public boolean addToFavorites(String userEmail, JSONObject recipeData) {
        try {
            // Check if already favorited
            String videoId = recipeData.optString("youtubeVideoId", "");
            if (favoriteRecipeRepository.existsByUserIdAndYoutubeVideoId(userEmail, videoId)) {
                return false; // Already favorited
            }
            
            FavoriteRecipe favorite = new FavoriteRecipe();
            favorite.setUserId(userEmail);
            favorite.setRecipeTitle(recipeData.optString("title", ""));
            favorite.setDescription(recipeData.optString("description", ""));
            favorite.setPrepTime(recipeData.optString("prepTime", ""));
            favorite.setDifficulty(recipeData.optString("difficulty", ""));
            favorite.setMealType(recipeData.optString("mealType", ""));
            favorite.setIngredients(recipeData.optJSONArray("ingredients") != null ? 
                recipeData.getJSONArray("ingredients").toString() : "[]");
            favorite.setUsedIngredients(recipeData.optJSONArray("usedIngredients") != null ? 
                recipeData.getJSONArray("usedIngredients").toString() : "[]");
            favorite.setYoutubeVideoId(videoId);
            favorite.setYoutubeTitle(recipeData.optString("youtubeTitle", ""));
            favorite.setYoutubeThumbnail(recipeData.optString("youtubeThumbnail", ""));
            favorite.setYoutubeChannel(recipeData.optString("youtubeChannel", ""));
            favorite.setYoutubeDuration(recipeData.optString("youtubeDuration", ""));
            
            favoriteRecipeRepository.save(favorite);
            return true;
            
        } catch (Exception e) {
            System.err.println("Error adding recipe to favorites: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    // Remove recipe from favorites
    public boolean removeFromFavorites(String userEmail, String youtubeVideoId) {
        try {
            favoriteRecipeRepository.deleteByUserIdAndYoutubeVideoId(userEmail, youtubeVideoId);
            return true;
        } catch (Exception e) {
            System.err.println("Error removing recipe from favorites: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    // Get user's favorite recipes
    public String getUserFavoriteRecipes(String userEmail, String mealType) {
        try {
            List<FavoriteRecipe> favorites;
            if (mealType != null && !mealType.isEmpty() && !mealType.equals("Any")) {
                favorites = favoriteRecipeRepository.findByUserIdAndMealTypeOrderByCreatedAtDesc(userEmail, mealType);
            } else {
                favorites = favoriteRecipeRepository.findByUserIdOrderByCreatedAtDesc(userEmail);
            }
            
            JSONArray favoritesArray = new JSONArray();
            for (FavoriteRecipe favorite : favorites) {
                JSONObject recipe = new JSONObject();
                recipe.put("id", "favorite_" + favorite.getId());
                recipe.put("title", favorite.getRecipeTitle());
                recipe.put("description", favorite.getDescription());
                recipe.put("prepTime", favorite.getPrepTime());
                recipe.put("difficulty", favorite.getDifficulty());
                recipe.put("mealType", favorite.getMealType());
                recipe.put("ingredients", new JSONArray(favorite.getIngredients()));
                recipe.put("usedIngredients", new JSONArray(favorite.getUsedIngredients()));
                recipe.put("youtubeVideoId", favorite.getYoutubeVideoId());
                recipe.put("youtubeTitle", favorite.getYoutubeTitle());
                recipe.put("youtubeThumbnail", favorite.getYoutubeThumbnail());
                recipe.put("youtubeChannel", favorite.getYoutubeChannel());
                recipe.put("youtubeDuration", favorite.getYoutubeDuration());
                recipe.put("isFavorited", true);
                recipe.put("createdAt", favorite.getCreatedAt().toString());
                
                favoritesArray.put(recipe);
            }
            
            JSONObject result = new JSONObject();
            result.put("recipes", favoritesArray);
            result.put("totalCount", favoritesArray.length());
            return result.toString();
            
        } catch (Exception e) {
            System.err.println("Error getting favorite recipes: " + e.getMessage());
            e.printStackTrace();
            
            JSONObject emptyResult = new JSONObject();
            emptyResult.put("recipes", new JSONArray());
            emptyResult.put("totalCount", 0);
            return emptyResult.toString();
        }
    }
}
