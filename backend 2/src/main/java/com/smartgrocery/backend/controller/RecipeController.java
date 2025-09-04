package com.smartgrocery.backend.controller;

import com.smartgrocery.backend.service.LangChainService;
import com.smartgrocery.backend.service.JwtService;
import com.smartgrocery.backend.service.SpoonacularService;
import com.smartgrocery.backend.entity.Recipe;
import com.smartgrocery.backend.entity.FoodItem;
import com.smartgrocery.backend.repository.RecipeRepository;
import com.smartgrocery.backend.repository.FoodItemRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.time.LocalDate;
import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/recipes")
@CrossOrigin(origins = "*")
public class RecipeController {

    private static final Logger logger = LoggerFactory.getLogger(RecipeController.class);

    @Autowired
    private LangChainService langChainService;

    @Autowired
    private JwtService jwtService;

    @Autowired
    private SpoonacularService spoonacularService;

    @Autowired
    private RecipeRepository recipeRepository;

    @Autowired
    private FoodItemRepository foodItemRepository;

    /**
     * Get recipe recommendations based on user's current inventory
     */
    @GetMapping("/recommendations/inventory-based")
    public ResponseEntity<String> getInventoryBasedRecommendations(
            @RequestParam("userIdOrEmail") String userIdOrEmail,
            @RequestParam(defaultValue = "5") int limit,
            @RequestParam(defaultValue = "") String mealType,
            @RequestParam(defaultValue = "") String difficulty) {
        try {
            // Get user's current inventory from FoodItem repository
            List<FoodItem> userInventory = foodItemRepository.findByUserId(userIdOrEmail);
            
            if (userInventory.isEmpty()) {
                return ResponseEntity.ok("[]"); // No items to base recommendations on
            }
            
            // Extract ingredient names from inventory
            List<String> ingredients = userInventory.stream()
                .filter(item -> item.getQuantity() > 0) // Only include items with quantity > 0
                .map(FoodItem::getItemName)
                .collect(Collectors.toList());
            
            if (ingredients.isEmpty()) {
                return ResponseEntity.ok("[]");
            }
            
            logger.info("Getting recipe recommendations for user: {} with ingredients: {}", userIdOrEmail, ingredients);
            
            // Use LangChain service for RAG-based recommendations
            JSONArray recommendations = langChainService.searchRecipes(ingredients, mealType, difficulty, limit);
            
            return ResponseEntity.ok(recommendations.toString());
            
        } catch (Exception e) {
            logger.error("Error getting inventory-based recommendations for {}: {}", userIdOrEmail, e.getMessage(), e);
            return ResponseEntity.status(500).body("{\"error\":\"" + e.getMessage() + "\"}");
        }
    }

    /**
     * Get general recipe recommendations (legacy endpoint for compatibility)
     */
    @GetMapping("/recommendations")
    public ResponseEntity<String> getGeneralRecommendations(
            @RequestParam(defaultValue = "5") int limit,
            @RequestParam(defaultValue = "") String mealType,
            @RequestParam(defaultValue = "") String difficulty) {
        try {
            // Use default ingredients for general recommendations
            List<String> defaultIngredients = List.of("chicken", "pasta", "tomato", "onion");
            
            logger.info("Getting general recipe recommendations with ingredients: {}", defaultIngredients);
            
            // Use LangChain service for RAG-based recommendations
            JSONArray recommendations = langChainService.searchRecipes(defaultIngredients, mealType, difficulty, limit);
            
            return ResponseEntity.ok(recommendations.toString());
            
        } catch (Exception e) {
            logger.error("Error getting general recommendations: {}", e.getMessage(), e);
            return ResponseEntity.status(500)
                    .body("{\"error\":\"Error generating recommendations: " + e.getMessage() + "\"}");
        }
    }

    /**
     * Get AI-enhanced recipe recommendations with advanced filtering
     * This endpoint uses RAG + AI to provide intelligent meal suggestions
     */
    @GetMapping("/recommendations/enhanced")
    public ResponseEntity<String> getEnhancedRecommendations(
            @RequestParam("ingredients") List<String> ingredients,
            @RequestParam(defaultValue = "5") int limit,
            @RequestParam(defaultValue = "Any") String mealType,
            @RequestParam(defaultValue = "Any") String difficulty,
            @RequestParam(defaultValue = "Any") String prepTime,
            @RequestParam(defaultValue = "Any") String dietaryPreference,
            @RequestParam(defaultValue = "Any") String cuisine) {
        
        try {
            logger.info("Getting enhanced AI recipe recommendations with filters: ingredients={}, mealType={}, difficulty={}, prepTime={}, dietary={}, cuisine={}", 
                       ingredients, mealType, difficulty, prepTime, dietaryPreference, cuisine);
            
            // Use enhanced LangChain service for AI-powered recommendations
            JSONArray recommendations = langChainService.enhancedRecipeSearch(
                ingredients, mealType, difficulty, prepTime, dietaryPreference, cuisine, limit
            );
            
            return ResponseEntity.ok(recommendations.toString());
            
        } catch (Exception e) {
            logger.error("Error getting enhanced recommendations: {}", e.getMessage(), e);
            return ResponseEntity.status(500)
                    .body("{\"error\":\"Error generating enhanced recommendations: " + e.getMessage() + "\"}");
        }
    }

    /**
     * Get AI-enhanced recipe recommendations with YouTube videos
     * This is the main endpoint for the frontend "Recommended Meals" feature
     */
    @GetMapping("/recommendations/complete")
    public ResponseEntity<String> getCompleteRecommendations(
            @RequestParam("ingredients") List<String> ingredients,
            @RequestParam(defaultValue = "5") int limit,
            @RequestParam(defaultValue = "Any") String mealType,
            @RequestParam(defaultValue = "Any") String difficulty,
            @RequestParam(defaultValue = "Any") String prepTime,
            @RequestParam(defaultValue = "Any") String dietaryPreference,
            @RequestParam(defaultValue = "Any") String cuisine) {
        
        try {
            logger.info("Getting complete AI recommendations with YouTube videos: ingredients={}, filters=[mealType={}, difficulty={}, prepTime={}, dietary={}, cuisine={}]", 
                       ingredients, mealType, difficulty, prepTime, dietaryPreference, cuisine);
            
            // Use enhanced LangChain service for AI recommendations + YouTube videos
            JSONObject completeRecommendations = langChainService.getEnhancedRecommendationsWithVideos(
                ingredients, mealType, difficulty, prepTime, dietaryPreference, cuisine, limit
            );
            
            return ResponseEntity.ok(completeRecommendations.toString());
            
        } catch (Exception e) {
            logger.error("Error getting complete recommendations: {}", e.getMessage(), e);
            return ResponseEntity.status(500)
                    .body("{\"error\":\"Error generating complete recommendations: " + e.getMessage() + "\"}");
        }
    }

    /**
     * Test LangChain service integration
     */
    @GetMapping("/test-langchain")
    public ResponseEntity<String> testLangChain() {
        try {
            logger.info("Testing LangChain service integration");
            
            // Test if LangChain service is healthy
            boolean isHealthy = langChainService.isServiceHealthy();
            if (!isHealthy) {
                return ResponseEntity.status(500).body("{\"error\":\"LangChain service is not healthy\"}");
            }
            
            // Get embedding count
            int embeddingCount = langChainService.getEmbeddingCount();
            
            JSONObject response = new JSONObject();
            response.put("status", "success");
            response.put("message", "LangChain service integration working");
            response.put("langchain_healthy", isHealthy);
            response.put("embedding_count", embeddingCount);
            
            return ResponseEntity.ok(response.toString());
            
        } catch (Exception e) {
            logger.error("Error testing LangChain service: {}", e.getMessage(), e);
            return ResponseEntity.status(500).body("{\"error\":\"Error testing LangChain service: " + e.getMessage() + "\"}");
        }
    }

    /**
     * Get available filter options from the recipe database
     */
    @GetMapping("/available-filters")
    public ResponseEntity<String> getAvailableFilters() {
        try {
            logger.info("Getting available filter options from recipe database");
            
            JSONObject filters = langChainService.getAvailableFilters();
            
            return ResponseEntity.ok(filters.toString());
            
        } catch (Exception e) {
            logger.error("Error getting available filters: {}", e.getMessage(), e);
            return ResponseEntity.status(500)
                    .body("{\"error\":\"Error getting available filters: " + e.getMessage() + "\"}");
        }
    }

    /**
     * Test endpoint to verify the controller is working
     */
    @GetMapping("/test")
    public ResponseEntity<String> test() {
        logger.info("Recipe controller test endpoint called");
        return ResponseEntity.ok("Recipe controller is working!");
    }

    @GetMapping("/debug/recipes")
    public ResponseEntity<String> debugRecipes(@RequestParam(defaultValue = "5") int limit) {
        try {
            List<Recipe> recipes = recipeRepository.findAll();
            JSONArray result = new JSONArray();
            
            for (int i = 0; i < Math.min(recipes.size(), limit); i++) {
                Recipe recipe = recipes.get(i);
                JSONObject recipeInfo = new JSONObject();
                recipeInfo.put("id", recipe.getId());
                recipeInfo.put("title", recipe.getTitle());
                recipeInfo.put("cuisine", recipe.getCuisine());
                recipeInfo.put("mealType", recipe.getMealType());
                recipeInfo.put("difficulty", recipe.getDifficulty());
                recipeInfo.put("ingredientsJson", recipe.getIngredientsJson());
                recipeInfo.put("instructionsJson", recipe.getInstructionsJson());
                recipeInfo.put("ingredientsLength", recipe.getIngredientsJson() != null ? recipe.getIngredientsJson().length() : 0);
                recipeInfo.put("instructionsLength", recipe.getInstructionsJson() != null ? recipe.getInstructionsJson().length() : 0);
                result.put(recipeInfo);
            }
            
            return ResponseEntity.ok(result.toString());
            
        } catch (Exception e) {
            logger.error("Error debugging recipes: {}", e.getMessage(), e);
            return ResponseEntity.status(500).body("Error: " + e.getMessage());
        }
    }

    @DeleteMapping("/clear-all")
    public ResponseEntity<String> clearAllRecipes() {
        try {
            logger.info("Clearing all recipes from database");
            
            // Delete all recipes from database
            long deletedCount = recipeRepository.count();
            recipeRepository.deleteAll();
            
            logger.info("Deleted {} recipes from database", deletedCount);
            
            return ResponseEntity.ok(String.format("Successfully deleted %d recipes from database", deletedCount));
            
        } catch (Exception e) {
            logger.error("Error clearing recipes: {}", e.getMessage(), e);
            return ResponseEntity.status(500).body("Error: " + e.getMessage());
        }
    }

    @GetMapping("/debug/food-items")
    public ResponseEntity<String> debugFoodItems() {
        try {
            List<FoodItem> foodItems = foodItemRepository.findAll();
            JSONArray result = new JSONArray();
            
            for (FoodItem item : foodItems) {
                JSONObject itemInfo = new JSONObject();
                itemInfo.put("id", item.getId());
                itemInfo.put("itemName", item.getItemName());
                itemInfo.put("canonicalName", item.getCanonicalName());
                itemInfo.put("category", item.getCategory());
                itemInfo.put("quantity", item.getQuantity());
                itemInfo.put("userId", item.getUserId());
                itemInfo.put("receiptDate", item.getReceiptDate());
                itemInfo.put("createdAt", item.getCreatedAt());
                itemInfo.put("expiryDate", item.getExpiryDate());
                result.put(itemInfo);
            }
            
            return ResponseEntity.ok(result.toString());
            
        } catch (Exception e) {
            logger.error("Error debugging food items: {}", e.getMessage(), e);
            return ResponseEntity.status(500).body("Error: " + e.getMessage());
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

    @PostMapping("/populate-recipes")
    public ResponseEntity<String> populateRecipes(@RequestParam(required = false) String ingredients) {
        try {
            List<String> ingredientList;
            
            if (ingredients != null && !ingredients.trim().isEmpty()) {
                // Use provided ingredients
                logger.info("Using provided ingredients: {}", ingredients);
                ingredientList = List.of(ingredients.split(","));
            } else {
                // Get all unique food items from database
                logger.info("Fetching all unique food items from database");
                List<FoodItem> allFoodItems = foodItemRepository.findAll();
                
                // Extract unique canonical names (cleaned ingredient names)
                ingredientList = allFoodItems.stream()
                    .map(FoodItem::getCanonicalName)
                    .filter(name -> name != null && !name.trim().isEmpty())
                    .distinct()
                    .collect(Collectors.toList());
                
                logger.info("Found {} unique ingredients from food items: {}", ingredientList.size(), ingredientList);
            }
            
            // Use SpoonacularService to find recipes
            JSONArray spoonacularRecipes = spoonacularService.findRecipesByIngredients(ingredientList, 10);
            
            if (spoonacularRecipes.length() == 0) {
                return ResponseEntity.ok("No recipes found from Spoonacular");
            }
            
            // Convert and save recipes
            int savedCount = 0;
            for (int i = 0; i < spoonacularRecipes.length(); i++) {
                try {
                    JSONObject spoonRecipe = spoonacularRecipes.getJSONObject(i);
                    Integer spoonacularId = spoonRecipe.getInt("id");
                    
                    // Check if recipe already exists
                    if (recipeRepository.findBySpoonacularId(spoonacularId).isPresent()) {
                        logger.info("Recipe with ID {} already exists, skipping", spoonacularId);
                        continue;
                    }
                    
                    // Get detailed recipe information
                    JSONObject recipeDetails = spoonacularService.getRecipeDetails(spoonacularId);
                    if (recipeDetails == null) {
                        logger.warn("Could not fetch details for recipe ID: {}", spoonacularId);
                        continue;
                    }
                    
                    // Create and save recipe
                    Recipe recipe = createRecipeFromSpoonacularDetails(recipeDetails);
                    recipeRepository.save(recipe);
                    savedCount++;
                    
                    logger.info("Saved recipe: {} (ID: {})", recipe.getTitle(), spoonacularId);
                    
                } catch (Exception e) {
                    logger.error("Error processing recipe {}: {}", i, e.getMessage());
                }
            }
            
            // Trigger embedding creation for new recipes
            if (savedCount > 0) {
                List<Recipe> newRecipes = recipeRepository.findAll().stream()
                    .filter(r -> r.getSpoonacularId() != null)
                    .collect(Collectors.toList());
                
                boolean embeddingSuccess = langChainService.createRecipeEmbeddings(newRecipes);
                
                return ResponseEntity.ok(String.format("Successfully populated %d recipes and %s embeddings", 
                    savedCount, embeddingSuccess ? "created" : "failed to create"));
            } else {
                return ResponseEntity.ok("No new recipes to populate");
            }
            
        } catch (Exception e) {
            logger.error("Error populating recipes: {}", e.getMessage(), e);
            return ResponseEntity.status(500).body("Error: " + e.getMessage());
        }
    }
    
    private Recipe createRecipeFromSpoonacularDetails(JSONObject recipeDetails) {
        Recipe recipe = new Recipe();
        
        recipe.setSpoonacularId(recipeDetails.getInt("id"));
        recipe.setTitle(recipeDetails.getString("title"));
        recipe.setImageUrl(recipeDetails.optString("image"));
        recipe.setServings(recipeDetails.optInt("servings", 4));
        recipe.setReadyInMinutes(recipeDetails.optInt("readyInMinutes", 0));
        
        // Cuisine/dish types/diets
        if (recipeDetails.has("cuisines")) {
            recipe.setCuisine(String.join(",", toStringList(recipeDetails.getJSONArray("cuisines"))));
        }
        if (recipeDetails.has("dishTypes")) {
            recipe.setDishTypesJson(recipeDetails.getJSONArray("dishTypes").toString());
            // Heuristic for mealType: pick first dishType among breakfast/lunch/dinner/snack/dessert
            List<String> dishTypes = toStringList(recipeDetails.getJSONArray("dishTypes"));
            String mealType = dishTypes.stream().filter(dt -> dt.matches("(?i).*(breakfast|lunch|dinner|snack|dessert).*"))
                    .findFirst().orElse("Dinner");
            recipe.setMealType(capitalize(mealType));
        }
        if (recipeDetails.has("diets")) {
            recipe.setDietsJson(recipeDetails.getJSONArray("diets").toString());
        }
        
        // Ingredients - this is the key fix!
        if (recipeDetails.has("extendedIngredients")) {
            JSONArray ingredients = recipeDetails.getJSONArray("extendedIngredients");
            recipe.setIngredientsJson(ingredients.toString());
        }
        
        // Instructions - this is the key fix!
        if (recipeDetails.has("analyzedInstructions")) {
            JSONArray instructions = recipeDetails.getJSONArray("analyzedInstructions");
            recipe.setInstructionsJson(instructions.toString());
        }
        
        // Summary/description
        if (recipeDetails.has("summary")) {
            recipe.setDescription(recipeDetails.optString("summary"));
        }
        
        // Nutrition
        if (recipeDetails.has("nutrition")) {
            recipe.setNutritionInfoJson(recipeDetails.getJSONObject("nutrition").toString());
        }
        
        // Difficulty heuristic based on ready time
        int readyTime = recipeDetails.optInt("readyInMinutes", 30);
        if (readyTime <= 15) {
            recipe.setDifficulty("Easy");
        } else if (readyTime <= 45) {
            recipe.setDifficulty("Medium");
        } else {
            recipe.setDifficulty("Hard");
        }
        
        return recipe;
    }
    
    private List<String> toStringList(JSONArray jsonArray) {
        List<String> list = new ArrayList<>();
        for (int i = 0; i < jsonArray.length(); i++) {
            list.add(jsonArray.getString(i));
        }
        return list;
    }
    
    private String capitalize(String str) {
        if (str == null || str.isEmpty()) return str;
        return str.substring(0, 1).toUpperCase() + str.substring(1).toLowerCase();
    }

    /**
     * Get recipe details by ID
     */
    @GetMapping("/details/{recipeId}")
    public ResponseEntity<String> getRecipeDetails(@PathVariable Long recipeId) {
        try {
            // This would typically fetch from our database or Spoonacular
            // For now, return a placeholder response
            String response = "{\"id\":" + recipeId + ",\"message\":\"Recipe details endpoint - implementation pending\"}";
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            logger.error("Error getting recipe details: {}", e.getMessage(), e);
            return ResponseEntity.status(500)
                    .body("{\"error\":\"Error fetching recipe details: " + e.getMessage() + "\"}");
        }
    }

    /**
     * Search recipes by ingredients
     */
    @PostMapping("/search")
    public ResponseEntity<String> searchRecipesByIngredients(
            @RequestBody String requestBody,
            @RequestHeader(value = "Authorization", required = false) String authHeader) {
        
        try {
            // Extract user email from JWT token
            String userEmail = "default"; // fallback
            if (authHeader != null && authHeader.startsWith("Bearer ")) {
                try {
                    userEmail = jwtService.extractEmailFromToken(authHeader.substring(7));
                } catch (Exception e) {
                    logger.warn("JWT parse error: {}", e.getMessage());
                }
            }
            
            // For now, return a placeholder response
            // This would integrate with the RAG service for ingredient-based search
            String response = "{\"message\":\"Recipe search by ingredients - implementation pending\",\"userEmail\":\"" + userEmail + "\"}";
            return ResponseEntity.ok(response);
            
        } catch (Exception e) {
            logger.error("Error searching recipes: {}", e.getMessage(), e);
            return ResponseEntity.status(500)
                    .body("{\"error\":\"Error searching recipes: " + e.getMessage() + "\"}");
        }
    }

    @GetMapping("/spoonacular-preview")
    public ResponseEntity<String> previewSpoonacular(
            @RequestParam("userIdOrEmail") String userIdOrEmail,
            @RequestParam(defaultValue = "8") int limit) {
        try {
            // Use available Spoonacular service method
            JSONArray arr = spoonacularService.findRecipesByIngredients(
                List.of("chicken", "pasta"), // TODO: Get actual ingredients from user inventory
                limit
            );
            return ResponseEntity.ok(arr.toString());
        } catch (Exception e) {
            logger.error("Error previewing Spoonacular for {}: {}", userIdOrEmail, e.getMessage(), e);
            return ResponseEntity.status(500).body("{\"error\":\"" + e.getMessage() + "\"}");
        }
    }


}
