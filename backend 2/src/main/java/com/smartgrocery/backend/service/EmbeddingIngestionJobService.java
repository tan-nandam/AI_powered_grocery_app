package com.smartgrocery.backend.service;

import com.smartgrocery.backend.entity.FoodItem;
import com.smartgrocery.backend.entity.Recipe;
import com.smartgrocery.backend.repository.FoodItemRepository;
import com.smartgrocery.backend.repository.RecipeRepository;
import org.json.JSONArray;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Service
public class EmbeddingIngestionJobService {

    private static final Logger logger = LoggerFactory.getLogger(EmbeddingIngestionJobService.class);

    private final FoodItemRepository foodItemRepository;
    private final RecipeRepository recipeRepository;
    private final SpoonacularService spoonacularService;
    private final LangChainService langChainService;
    private final NotificationService notificationService;

    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);
    private final Map<String, ScheduledFuture<?>> scheduledJobsByUser = new ConcurrentHashMap<>();

    public EmbeddingIngestionJobService(
            FoodItemRepository foodItemRepository,
            RecipeRepository recipeRepository,
            SpoonacularService spoonacularService,
            LangChainService langChainService,
            NotificationService notificationService
    ) {
        this.foodItemRepository = foodItemRepository;
        this.recipeRepository = recipeRepository;
        this.spoonacularService = spoonacularService;
        this.langChainService = langChainService;
        this.notificationService = notificationService;
    }

    public void scheduleForUser(String userEmail) {
        try {
            ScheduledFuture<?> existing = scheduledJobsByUser.get(userEmail);
            if (existing != null && !existing.isDone()) {
                existing.cancel(false);
            }

            ScheduledFuture<?> future = scheduler.schedule(() -> runIngestion(userEmail), 7, TimeUnit.SECONDS);
            scheduledJobsByUser.put(userEmail, future);
            logger.info("Embedding ingestion job scheduled for user={} (debounced)", userEmail);
        } catch (Exception e) {
            logger.error("Failed to schedule embedding ingestion for {}: {}", userEmail, e.getMessage(), e);
        }
    }

    private void runIngestion(String userEmail) {
        try {
            logger.info("Running debounced recipe ingestion for user={}", userEmail);

            List<FoodItem> userInventory = foodItemRepository.findByUserId(userEmail);
            if (userInventory == null || userInventory.isEmpty()) {
                logger.info("No inventory items found for user: {}", userEmail);
                return;
            }

            List<String> ingredients = userInventory.stream()
                    .filter(item -> item.getQuantity() > 0)
                    .map(FoodItem::getItemName)
                    .collect(Collectors.toList());

            if (ingredients.isEmpty()) {
                logger.info("No usable ingredients for user: {}", userEmail);
                return;
            }

            logger.info("Searching Spoonacular for recipes with ingredients: {}", ingredients);
            JSONArray spoonacularRecipes = spoonacularService.findRecipesByIngredients(ingredients, 10);

            if (spoonacularRecipes == null || spoonacularRecipes.length() == 0) {
                logger.info("No recipes found from Spoonacular for ingredients: {}", ingredients);
                notificationService.addNotification(userEmail, "No recipes found for your current inventory.");
                return;
            }

            logger.info("Found {} recipes from Spoonacular, creating embeddings...", spoonacularRecipes.length());
            List<Recipe> recipesToEmbed = convertSpoonacularToRecipes(spoonacularRecipes);

            // Save recipes to PostgreSQL database
            try {
                for (Recipe recipe : recipesToEmbed) {
                    recipeRepository.save(recipe);
                }
                logger.info("Successfully saved {} recipes to PostgreSQL database", recipesToEmbed.size());
            } catch (Exception e) {
                logger.error("Failed to save recipes to PostgreSQL: {}", e.getMessage(), e);
            }

            // Create embeddings in ChromaDB
            boolean success = langChainService.createRecipeEmbeddings(recipesToEmbed);
            if (success) {
                logger.info("Successfully created embeddings for {} recipes from Spoonacular", recipesToEmbed.size());
                notificationService.addNotification(userEmail, "Recipe embeddings created for " + recipesToEmbed.size() + " recipes and saved to database.");
            } else {
                logger.error("Failed to create embeddings for recipes from Spoonacular");
                notificationService.addNotification(userEmail, "Failed to create recipe embeddings. Please try again.");
            }
        } catch (Exception ex) {
            logger.error("Error in debounced recipe ingestion for {}: {}", userEmail, ex.getMessage(), ex);
            notificationService.addNotification(userEmail, "Error during recipe embeddings: " + ex.getMessage());
        }
    }

    private List<Recipe> convertSpoonacularToRecipes(JSONArray spoonacularRecipes) {
        List<Recipe> recipes = new ArrayList<>();

        for (int i = 0; i < spoonacularRecipes.length(); i++) {
            try {
                JSONObject spoonRecipe = spoonacularRecipes.getJSONObject(i);
                Integer spoonacularId = spoonRecipe.getInt("id");
                
                // Check if recipe already exists in database
                Optional<Recipe> existingRecipe = recipeRepository.findBySpoonacularId(spoonacularId);
                if (existingRecipe.isPresent()) {
                    logger.info("Recipe with Spoonacular ID {} already exists, skipping", spoonacularId);
                    continue;
                }
                
                // Get detailed recipe information from Spoonacular
                logger.info("Fetching detailed recipe information for ID: {}", spoonacularId);
                JSONObject recipeDetails = spoonacularService.getRecipeDetails(spoonacularId);
                
                if (recipeDetails == null) {
                    logger.warn("Could not fetch details for recipe ID: {}", spoonacularId);
                    continue;
                }
                
                // Create recipe from detailed information
                Recipe recipe = createRecipeFromSpoonacularDetails(recipeDetails);
                recipes.add(recipe);
                
            } catch (Exception e) {
                logger.error("Error converting Spoonacular recipe {}: {}", i, e.getMessage());
            }
        }

        return recipes;
    }
    
    /**
     * Create Recipe entity from detailed Spoonacular data
     */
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
            java.util.List<String> dishTypes = toStringList(recipeDetails.getJSONArray("dishTypes"));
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
    
    private java.util.List<String> toStringList(JSONArray jsonArray) {
        java.util.List<String> list = new ArrayList<>();
        for (int i = 0; i < jsonArray.length(); i++) {
            list.add(jsonArray.getString(i));
        }
        return list;
    }
    
    private String capitalize(String str) {
        if (str == null || str.isEmpty()) return str;
        return str.substring(0, 1).toUpperCase() + str.substring(1).toLowerCase();
    }
}


