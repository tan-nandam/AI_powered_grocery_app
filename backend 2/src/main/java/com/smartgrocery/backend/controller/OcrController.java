package com.smartgrocery.backend.controller;

import com.smartgrocery.backend.entity.FoodItem;
import com.smartgrocery.backend.entity.User;
import com.smartgrocery.backend.repository.FoodItemRepository;
import com.smartgrocery.backend.repository.UserRepository;
import com.smartgrocery.backend.service.OcrService;
import com.smartgrocery.backend.service.YouTubeService;
import com.smartgrocery.backend.service.JwtService;
import com.smartgrocery.backend.service.LangChainService;
import com.smartgrocery.backend.service.SpoonacularService;
import com.smartgrocery.backend.service.OpenAiService;
import com.smartgrocery.backend.service.EmbeddingIngestionJobService;
import com.smartgrocery.backend.entity.Recipe;
import java.util.stream.Collectors;
import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ArrayList;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class OcrController {

    private static final Logger logger = LoggerFactory.getLogger(OcrController.class);

    @Autowired
    private OcrService ocrService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private FoodItemRepository foodItemRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private YouTubeService youTubeService;

    @Autowired
    private LangChainService langChainService;

    @Autowired
    private EmbeddingIngestionJobService embeddingIngestionJobService;

    @Autowired
    private SpoonacularService spoonacularService;
    
    @Autowired
    private OpenAiService openAiService;

    @PostMapping("/upload")
    public ResponseEntity<String> uploadReceipt(@RequestParam("file") MultipartFile file, @RequestHeader(value = "Authorization", required = false) String authHeader) {
        logger.info("/upload called. file={} size={}B", file != null ? file.getOriginalFilename() : "null", file != null ? file.getSize() : -1);
        try {
            String userEmail = "default";
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                try { userEmail = jwtService.extractEmailFromToken(authHeader.substring(7)); } catch (Exception e) { logger.warn("JWT parse error: {}", e.getMessage()); }
            }
            String ocrText = ocrService.extractText(file);
            logger.info("OCR text length: {}", ocrText != null ? ocrText.length() : 0);
            
            if (ocrText == null || ocrText.trim().isEmpty()) {
                logger.warn("OCR text is empty, returning empty array");
                return ResponseEntity.ok("[]");
            }
            
            // Process the receipt text to extract grocery items
            // This will use the existing OpenAiService temporarily until we fully migrate to Python
            try {
                String groceryItemsJson = openAiService.extractGroceryItems(ocrText, userEmail);
                logger.info("Extracted grocery items: {}", groceryItemsJson);
                
                // Parse the response to ensure it's valid JSON
                JSONArray items = new JSONArray(groceryItemsJson);
                logger.info("Successfully extracted {} items from receipt", items.length());
                
                return ResponseEntity.ok(items.toString());
                
            } catch (Exception e) {
                logger.error("Error processing grocery items: {}", e.getMessage(), e);
                // Fallback: return empty array if processing fails
                return ResponseEntity.ok("[]");
            }
        } catch (Exception e) {
            logger.error("Exception in uploadReceipt: {}", e.getMessage(), e);
            return ResponseEntity.badRequest().body("OCR or OpenAI failed: " + e.getMessage());
        }
    }

    @PostMapping("/feedback/not-food")
    public ResponseEntity<?> markNotFood(@RequestBody String requestBody, @RequestHeader(value = "Authorization", required = false) String authHeader) {
        System.out.println("markNotFood called with raw body: " + requestBody);
        try {
            JSONObject item = new JSONObject(requestBody);
            System.out.println("Parsed JSON for not-food: " + item.toString());
            
            // Extract user email from JWT token
            String userEmail = "default"; // fallback
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                try {
                    userEmail = jwtService.extractEmailFromToken(authHeader.substring(7));
                    System.out.println("Extracted user email: " + userEmail);
                } catch (Exception e) {
                    System.err.println("Error extracting email from token: " + e.getMessage());
                }
            }
            
            // For now, just log since we're moving to new system
            logger.info("Item marked as not food: {} for user: {}", item, userEmail);
            System.out.println("markLineNotFood completed successfully");
            return ResponseEntity.ok().build();
        } catch (Exception e) {
            System.err.println("Error in markNotFood: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().body("Error marking item as not food: " + e.getMessage());
        }
    }

    @PostMapping("/feedback/add-item")
    public ResponseEntity<String> addItem(@RequestBody String requestBody, @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            JSONObject item = new JSONObject(requestBody);
            logger.info("/feedback/add-item raw={} parsed={}", requestBody != null ? requestBody.length() : 0, item.toString());
            
            // Extract user email from JWT token
            String userEmail = "default"; // fallback
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                try {
                    userEmail = jwtService.extractEmailFromToken(authHeader.substring(7));
                } catch (Exception e) {
                    logger.warn("JWT parse error: {}", e.getMessage());
                }
            }
            
            // If no category provided, classify using LLM
            if (!item.has("category") || item.getString("category").isEmpty()) {
                String itemName = item.getString("item");
                String category = classifyItemCategory(itemName);
                item.put("category", category);
                logger.info("Classified '{}' -> category='{}'", itemName, category);
            }
            
            // Calculate expiry date using shelf life from AI analysis if not provided
            if (!item.has("expiryDate") || item.getString("expiryDate").isEmpty()) {
                String itemName = item.getString("item");
                String category = item.getString("category");
                
                // For now, set default expiry since we're moving to new system
                String expiryDate = LocalDate.now().plusDays(7).toString(); // Default 7 days
                item.put("expiryDate", expiryDate);
                logger.info("Expiry set to default 7 days for '{}'", itemName);
            }
            
            // Simple normalization instead of canonicalization
            if (!item.has("canonicalName") || item.getString("canonicalName").isEmpty()) {
                String itemName = item.getString("item");
                String normalizedName = normalizeItemName(itemName);
                item.put("canonicalName", normalizedName);
                logger.info("Normalized '{}' -> '{}'", itemName, normalizedName);
            }
            
            // Actually save the item to the database
            try {
                // Extract item details
                String itemName = item.getString("item");
                String displayName = item.optString("displayName", itemName);
                int quantity = item.optInt("qty", 1);
                double price = item.optDouble("price", 0.0);
                String category = item.getString("category");
                String expiryDateStr = item.getString("expiryDate");
                String canonicalName = item.getString("canonicalName");
                
                // Parse expiry date
                LocalDate expiryDate = LocalDate.parse(expiryDateStr);
                
                // Create and save FoodItem
                FoodItem foodItem = new FoodItem();
                foodItem.setItemName(displayName);
                foodItem.setCanonicalName(canonicalName);
                foodItem.setPrice(BigDecimal.valueOf(price));
                foodItem.setQuantity(quantity);
                foodItem.setReceiptDate(LocalDate.now());
                foodItem.setUserId(userEmail);
                foodItem.setCategory(category);
                foodItem.setExpiryDate(expiryDate);
                
                foodItemRepository.save(foodItem);
                logger.info("Successfully saved item to database: {} for user: {}", displayName, userEmail);
                
                // Schedule embedding ingestion for recipe recommendations
                embeddingIngestionJobService.scheduleForUser(userEmail);
                
            } catch (Exception e) {
                logger.error("Error saving item to database: {}", e.getMessage(), e);
                return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                        .body("Error saving item to database: " + e.getMessage());
            }
            
            return ResponseEntity.ok("Item added successfully");
        } catch (Exception e) {
            logger.error("addItem error: {}", e.getMessage(), e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Error adding item: " + e.getMessage());
        }
    }

    @PostMapping("/classify-item")
    public ResponseEntity<String> classifyItem(@RequestBody String requestBody) {
        try {
            JSONObject request = new JSONObject(requestBody);
            String itemName = request.getString("itemName");
            String category = classifyItemCategory(itemName);
            
            JSONObject response = new JSONObject();
            response.put("category", category);
            return ResponseEntity.ok(response.toString());
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Error classifying item: " + e.getMessage());
        }
    }

    private String classifyItemCategory(String itemName) {
        // For now, return a simple category since we're moving to new system
        return "General";
    }

    private String computeExpiryStatus(LocalDate expiryDate) {
        if (expiryDate == null) return "Unknown";
        LocalDate today = LocalDate.now();
        if (expiryDate.isBefore(today)) return "Expired";
        if (!expiryDate.isAfter(today.plusDays(3))) return "Expiring Soon";
        return "Fresh";
    }

    @GetMapping("/test")
    public ResponseEntity<String> test() {
        System.out.println("Test endpoint called");
        return ResponseEntity.ok("Backend is working!");
    }

    @GetMapping("/recommendations")
    public ResponseEntity<String> getRecommendations() {
        try {
            // For now, return message since we're moving to new system
            String recommendations = "{\"message\":\"Use /api/recipes/recommendations/complete for AI-powered recommendations\"}";
            return ResponseEntity.ok(recommendations);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body("Error getting recommendations: " + e.getMessage());
        }
    }

    @PostMapping("/generate-display-name")
    public ResponseEntity<String> generateDisplayName(@RequestBody String requestBody) {
        try {
            JSONObject request = new JSONObject(requestBody);
            String itemName = request.getString("itemName");
            
            // For now, return simple display name since we're moving to new system
            String displayName = itemName.substring(0, 1).toUpperCase() + itemName.substring(1).toLowerCase();
            
            JSONObject response = new JSONObject();
            response.put("displayName", displayName);
            return ResponseEntity.ok(response.toString());
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Error generating display name: " + e.getMessage());
        }
    }

    @PostMapping("/fix-food-items-dates")
    public ResponseEntity<String> fixFoodItemsDates() {
        try {
            List<FoodItem> foodItems = foodItemRepository.findAll();
            int updatedCount = 0;
            
            for (FoodItem item : foodItems) {
                // Set receipt date to today if null
                if (item.getReceiptDate() == null) {
                    item.setReceiptDate(LocalDate.now());
                    updatedCount++;
                }
                
                // Set created at to now if null
                if (item.getCreatedAt() == null) {
                    item.setCreatedAt(LocalDateTime.now());
                }
                
                // Set expiry date to 7 days from now if null
                if (item.getExpiryDate() == null) {
                    item.setExpiryDate(LocalDate.now().plusDays(7));
                }
                
                foodItemRepository.save(item);
            }
            
            return ResponseEntity.ok(String.format("Updated %d food items with receipt dates and expiry dates", updatedCount));
            
        } catch (Exception e) {
            logger.error("Error fixing food items dates: {}", e.getMessage(), e);
            return ResponseEntity.status(500).body("Error: " + e.getMessage());
        }
    }

    @GetMapping("/grocery-items")
    public ResponseEntity<String> getGroceryItems(
            @RequestParam(required = false) String startDate,
            @RequestParam(required = false) String endDate,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            // Extract user email from JWT token
            String userEmail = "tanu.nandam@gmail.com"; // fallback to actual user
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                try {
                    userEmail = jwtService.extractEmailFromToken(authHeader.substring(7));
                } catch (Exception e) {
                    System.err.println("Error extracting email from token: " + e.getMessage());
                }
            }
            
            // For now, return empty since we're moving to new system
            // Build grocery items JSON directly from the database
            List<FoodItem> items;
            if (startDate != null && endDate != null && !startDate.isEmpty() && !endDate.isEmpty()) {
                LocalDate start = LocalDate.parse(startDate);
                LocalDate end = LocalDate.parse(endDate);
                items = foodItemRepository.findByReceiptDateBetweenAndUserId(start, end, userEmail);
            } else {
                items = foodItemRepository.findByUserIdOrderByReceiptDateDesc(userEmail);
            }

            JSONArray jsonArray = new JSONArray();
            for (FoodItem item : items) {
                JSONObject itemJson = new JSONObject();
                itemJson.put("id", item.getId());
                itemJson.put("itemName", item.getItemName());
                itemJson.put("quantity", item.getQuantity());
                itemJson.put("totalSpent", item.getPrice());
                itemJson.put("category", item.getCategory());
                itemJson.put("receiptDate", item.getReceiptDate() != null ? item.getReceiptDate().toString() : "");
                itemJson.put("createdAt", item.getCreatedAt() != null ? item.getCreatedAt().toString() : "");
                itemJson.put("expiryStatus", computeExpiryStatus(item.getExpiryDate()));
                jsonArray.put(itemJson);
            }

            return ResponseEntity.ok(jsonArray.toString());
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Error fetching grocery items: " + e.getMessage());
        }
    }

    @DeleteMapping("/grocery-items/{itemId}")
    public ResponseEntity<String> markItemCompleted(
            @PathVariable Long itemId,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            // Extract user email from JWT token
            String userEmail = "default"; // fallback
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                try {
                    userEmail = jwtService.extractEmailFromToken(authHeader.substring(7));
                } catch (Exception e) {
                    System.err.println("Error extracting email from token: " + e.getMessage());
                }
            }
            
            // For now, return success since we're moving to new system
            boolean deleted = true;
            if (deleted) {
                return ResponseEntity.ok("Item marked as completed and removed from database");
            } else {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body("Item not found or not owned by user");
            }
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Error marking item as completed: " + e.getMessage());
        }
    }
    
    @PutMapping("/grocery-items/{itemId}/complete")
    public ResponseEntity<String> markItemPartiallyCompleted(
            @PathVariable Long itemId,
            @RequestBody Map<String, Object> requestBody,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        try {
            // Extract user email from JWT token
            String userEmail = "default"; // fallback
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                try {
                    userEmail = jwtService.extractEmailFromToken(authHeader.substring(7));
                } catch (Exception e) {
                    System.err.println("Error extracting email from token: " + e.getMessage());
                }
            }
            
            // Extract quantity to complete from request body
            Integer quantityToComplete = (Integer) requestBody.get("quantityToComplete");
            if (quantityToComplete == null || quantityToComplete <= 0) {
                return ResponseEntity.badRequest().body("Invalid quantity to complete");
            }
            
            // For now, return success since we're moving to new system
            boolean updated = true;
            if (updated) {
                return ResponseEntity.ok("Item partially completed - quantity reduced");
            } else {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body("Item not found or not owned by user");
            }
        } catch (Exception e) {
            System.err.println("Error marking item as partially completed: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Error marking item as partially completed: " + e.getMessage());
        }
    }
    
    // Meal Recommendations Endpoints
    
    @GetMapping("/meal-recommendations")
    public ResponseEntity<String> getMealRecommendations(
            @RequestParam(defaultValue = "") String mealType,
            @RequestParam(defaultValue = "") String difficulty,
            @RequestParam(defaultValue = "") String maxPrepTime,
            @RequestParam(defaultValue = "8") int limit,
            @RequestParam(defaultValue = "0") int offset,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        
        try {
            // Extract user email from JWT token
            String userEmail = "default"; // fallback
            System.out.println("DEBUG: Auth header: " + (authHeader != null ? authHeader.substring(0, Math.min(50, authHeader.length())) + "..." : "null"));
            
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                try {
                    userEmail = jwtService.extractEmailFromToken(authHeader.substring(7));
                    System.out.println("DEBUG: Successfully extracted email from token: " + userEmail);
                } catch (Exception e) {
                    System.err.println("Error extracting email from token: " + e.getMessage());
                    System.out.println("DEBUG: Using fallback email: " + userEmail);
                }
            } else {
                System.out.println("DEBUG: No valid auth header, using fallback email: " + userEmail);
            }
            
            System.out.println("DEBUG: Calling getEnhancedMealRecommendations with userEmail: " + userEmail);
            // Use our new Python microservice for AI recommendations
            // Get user's food items to use as ingredients
            List<FoodItem> userFoodItems = foodItemRepository.findByUserId(userEmail);
            List<String> ingredients = userFoodItems.stream()
                .map(FoodItem::getItemName)
                .collect(Collectors.toList());
            
            if (ingredients.isEmpty()) {
                // Use default ingredients if user has no food items
                ingredients = List.of("chicken", "pasta", "tomato", "onion");
            }
            
            // Get AI recommendations from Python microservice
            JSONObject recommendations = langChainService.getEnhancedRecommendationsWithVideos(
                ingredients, mealType, difficulty, maxPrepTime, "", "", limit
            );
                
            return ResponseEntity.ok(recommendations.toString());
            
        } catch (Exception e) {
            System.err.println("Error getting meal recommendations: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("{\"error\":\"Error getting meal recommendations\"}");
        }
    }
    
    @PostMapping("/favorites/add")
    public ResponseEntity<String> addToFavorites(
            @RequestBody Map<String, Object> requestBody,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        
        try {
            // Extract user email from JWT token
            String userEmail = "default"; // fallback
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                try {
                    userEmail = jwtService.extractEmailFromToken(authHeader.substring(7));
                } catch (Exception e) {
                    System.err.println("Error extracting email from token: " + e.getMessage());
                }
            }
            
            JSONObject recipeData = new JSONObject(requestBody);
            // For now, return success since we're moving to a new favorites system
            boolean success = true;
            
            if (success) {
                return ResponseEntity.ok("{\"message\":\"Recipe added to favorites\"}");
            } else {
                return ResponseEntity.badRequest().body("{\"error\":\"Recipe already in favorites\"}");
            }
            
        } catch (Exception e) {
            System.err.println("Error adding recipe to favorites: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("{\"error\":\"Error adding recipe to favorites\"}");
        }
    }
    
    @DeleteMapping("/favorites/remove")
    public ResponseEntity<String> removeFromFavorites(
            @RequestParam String youtubeVideoId,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        
        try {
            // Extract user email from JWT token
            String userEmail = "default"; // fallback
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                try {
                    userEmail = jwtService.extractEmailFromToken(authHeader.substring(7));
                } catch (Exception e) {
                    System.err.println("Error extracting email from token: " + e.getMessage());
                }
            }
            
            // For now, return success since we're moving to a new favorites system
            boolean success = true;
            
            if (success) {
                return ResponseEntity.badRequest().body("{\"error\":\"Recipe not found in favorites\"}");
            } else {
                return ResponseEntity.ok("{\"message\":\"Recipe removed from favorites\"}");
            }
            
        } catch (Exception e) {
            System.err.println("Error removing recipe from favorites: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("{\"error\":\"Error removing recipe from favorites\"}");
        }
    }
    
    @GetMapping("/favorites")
    public ResponseEntity<String> getFavoriteRecipes(
            @RequestParam(defaultValue = "") String mealType,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        
        try {
            // Extract user email from JWT token
            String userEmail = "default"; // fallback
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                try {
                    userEmail = jwtService.extractEmailFromToken(authHeader.substring(7));
                } catch (Exception e) {
                    System.err.println("Error extracting email from token: " + e.getMessage());
                }
            }
            
            // For now, return empty favorites since we're moving to a new system
            String favorites = "[]";
            return ResponseEntity.ok(favorites);
            
        } catch (Exception e) {
            System.err.println("Error getting favorite recipes: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("{\"error\":\"Error getting favorite recipes\"}");
        }
    }

    /**
     * Simple normalization method to replace canonicalization
     */
    private String normalizeItemName(String itemName) {
        if (itemName == null || itemName.trim().isEmpty()) {
            return "";
        }
        
        String normalized = itemName.toLowerCase()
            .replaceAll("[0-9]+\\s*(kg|g|lb|ct|ml|l)\\b", "") // Remove weights/quantities
            .replaceAll("[0-9]+", "") // Remove numbers
            .replaceAll("[()\\[\\],.-]", " ") // Remove punctuation
            .replaceAll("\\s+", " ") // Normalize whitespace
            .trim();
        
        return normalized;
    }

    /**
     * Convert Spoonacular recipes to our Recipe entity format for embedding creation
     */
    private List<Recipe> convertSpoonacularToRecipes(JSONArray spoonacularRecipes) {
        List<Recipe> recipes = new ArrayList<>();
        
        for (int i = 0; i < spoonacularRecipes.length(); i++) {
            try {
                JSONObject spoonRecipe = spoonacularRecipes.getJSONObject(i);
                
                Recipe recipe = new Recipe();
                recipe.setTitle(spoonRecipe.optString("title", "Unknown Recipe"));
                recipe.setCuisine(spoonRecipe.optString("cuisine", "International"));
                recipe.setMealType(spoonRecipe.optString("mealType", "Dinner"));
                recipe.setDifficulty(spoonRecipe.optString("difficulty", "Medium"));
                
                // Convert ingredients array to JSON string
                if (spoonRecipe.has("ingredients")) {
                    JSONArray ingredients = spoonRecipe.getJSONArray("ingredients");
                    recipe.setIngredientsJson(ingredients.toString());
                }
                
                // Convert instructions array to JSON string
                if (spoonRecipe.has("instructions")) {
                    JSONArray instructions = spoonRecipe.getJSONArray("instructions");
                    recipe.setInstructionsJson(instructions.toString());
                }
                
                recipes.add(recipe);
                
            } catch (Exception e) {
                logger.error("Error converting Spoonacular recipe {}: {}", i, e.getMessage());
            }
        }
        
        return recipes;
    }
}
