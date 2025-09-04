package com.smartgrocery.backend.service;

import com.smartgrocery.backend.entity.FoodItem;
import com.smartgrocery.backend.entity.Recipe;
import com.smartgrocery.backend.repository.FoodItemRepository;
import com.smartgrocery.backend.repository.RecipeRepository;
import com.smartgrocery.backend.repository.UserRepository;
import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.openai.OpenAiEmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.chroma.ChromaEmbeddingStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.json.JSONArray;
import org.json.JSONObject;

import jakarta.annotation.PostConstruct;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class RagRecipeService {

    private static final Logger logger = LoggerFactory.getLogger(RagRecipeService.class);

    @Autowired
    private SpoonacularService spoonacularService;

    @Autowired
    private FoodItemRepository foodItemRepository;

    @Autowired
    private RecipeRepository recipeRepository;

    @Autowired
    private UserRepository userRepository;

    @Value("${openai.api.key}")
    private String openAiApiKey;

    @Value("${openai.api.base-url:https://api.openai.com}")
    private String openAiBaseUrl;

    @Value("${rag.chroma.url:http://smartgrocery-chroma:8000}")
    private String chromaUrl;

    @Value("${rag.chroma.collection:recipes}")
    private String chromaCollection;

    private EmbeddingModel embeddingModel;
    private EmbeddingStore<TextSegment> embeddingStore;

    @PostConstruct
    private void initializeEmbeddingComponents() {
        try {
            logger.info("Initializing RAG components...");
            logger.info("OpenAI API Key: {}", openAiApiKey != null ? "***" + openAiApiKey.substring(Math.max(0, openAiApiKey.length() - 4)) : "NULL");
            logger.info("OpenAI Base URL: {}", openAiBaseUrl);
            logger.info("ChromaDB URL: {}", chromaUrl);
            logger.info("ChromaDB Collection: {}", chromaCollection);
            
            // Initialize OpenAI embedding model
            this.embeddingModel = OpenAiEmbeddingModel.builder()
                    .apiKey(openAiApiKey)
                    .baseUrl(openAiBaseUrl)
                    .modelName("text-embedding-3-small")
                    .build();

            // Initialize ChromaDB embedding store
            this.embeddingStore = ChromaEmbeddingStore.builder()
                    .baseUrl(chromaUrl)
                    .collectionName(chromaCollection)
                    .build();

            logger.info("RAG components initialized successfully (url={}, collection={})", chromaUrl, chromaCollection);
        } catch (Exception e) {
            logger.error("Failed to initialize RAG components: {}", e.getMessage(), e);
            logger.error("Stack trace:", e);
        }
    }

    /**
     * Generate personalized recipe recommendations using RAG
     */
    public JSONArray generatePersonalizedRecommendations(String userEmail, String mealType, 
                                                       String difficulty, int limit) {
        try {
            // Get user's available ingredients
            List<String> availableIngredients = getUserAvailableIngredients(userEmail);
            if (availableIngredients.isEmpty()) {
                logger.warn("No available ingredients found for user: {}", userEmail);
                return new JSONArray();
            }

            // Fetch recipes from Spoonacular based on available ingredients
            JSONArray spoonacularRecipes = spoonacularService.findRecipesByIngredients(availableIngredients, 50);
            
            // Process and store recipes in our database
            List<Recipe> processedRecipes = processAndStoreRecipes(spoonacularRecipes);
            
            // Create embeddings for recipes and store in vector database
            createRecipeEmbeddings(processedRecipes);
            
            // Perform semantic search using RAG
            List<Recipe> recommendedRecipes = performSemanticSearch(availableIngredients, mealType, difficulty, limit);
            
            // Convert to JSON response
            return convertRecipesToJson(recommendedRecipes, availableIngredients);
            
        } catch (Exception e) {
            logger.error("Error generating personalized recommendations: {}", e.getMessage(), e);
            return new JSONArray();
        }
    }

    /**
     * Ingest recipes for a user's current inventory: fetch from Spoonacular, persist, and index embeddings
     */
    public void ingestUserInventoryRecipes(String userEmail) {
        try {
            List<String> availableIngredients = getUserAvailableIngredients(userEmail);
            if (availableIngredients.isEmpty()) {
                logger.warn("No ingredients to ingest for user {}", userEmail);
                return;
            }
            JSONArray spoonacularRecipes = spoonacularService.findRecipesByIngredients(availableIngredients, 50);
            List<Recipe> processedRecipes = processAndStoreRecipes(spoonacularRecipes);
            createRecipeEmbeddings(processedRecipes);
            logger.info("Ingested {} recipes for user {}", processedRecipes.size(), userEmail);
        } catch (Exception e) {
            logger.error("Error ingesting recipes for user {}: {}", userEmail, e.getMessage(), e);
        }
    }

    /**
     * Get user's available ingredients from their grocery items
     */
    private List<String> getUserAvailableIngredients(String userEmail) {
        try {
            Optional<com.smartgrocery.backend.entity.User> userOpt = userRepository.findByEmail(userEmail);
            if (userOpt.isEmpty()) {
                logger.warn("No user found for email: {}", userEmail);
                return new ArrayList<>();
            }

            String userIdStr = userOpt.get().getId().toString();
            // Try by numeric user id stored as string
            List<FoodItem> itemsById = foodItemRepository.findByUserId(userIdStr);
            // Also try by email in case existing rows used email in user_id column
            List<FoodItem> itemsByEmail = foodItemRepository.findByUserId(userEmail);

            List<FoodItem> combined = new ArrayList<>();
            if (itemsById != null) combined.addAll(itemsById);
            if (itemsByEmail != null) combined.addAll(
                itemsByEmail.stream()
                    .filter(i -> itemsById == null || itemsById.stream().noneMatch(j -> j.getId().equals(i.getId())))
                    .toList()
            );

            if (combined.isEmpty()) {
                logger.warn("No available ingredients found for user: {} (checked userId='{}' and email)", userEmail, userIdStr);
                return new ArrayList<>();
            }

            return combined.stream()
                    .map(FoodItem::getItemName)
                    .filter(Objects::nonNull)
                    .map(String::toLowerCase)
                    .distinct()
                    .collect(Collectors.toList());
        } catch (Exception e) {
            logger.error("Error fetching user ingredients: {}", e.getMessage(), e);
            return new ArrayList<>();
        }
    }

    // Removed fallback helper - only use provided user's items

    /**
     * Process Spoonacular recipes and store in our database
     */
    private List<Recipe> processAndStoreRecipes(JSONArray spoonacularRecipes) {
        List<Recipe> processedRecipes = new ArrayList<>();
        
        for (int i = 0; i < spoonacularRecipes.length(); i++) {
            try {
                JSONObject recipeJson = spoonacularRecipes.getJSONObject(i);
                Integer spoonacularId = recipeJson.getInt("id");
                
                // Check if recipe already exists
                Optional<Recipe> existingRecipe = recipeRepository.findBySpoonacularId(spoonacularId);
                if (existingRecipe.isPresent()) {
                    processedRecipes.add(existingRecipe.get());
                    continue;
                }
                
                // Get detailed recipe information
                JSONObject recipeDetails = spoonacularService.getRecipeDetails(spoonacularId);
                if (recipeDetails == null) continue;
                
                // Create and save recipe entity
                Recipe recipe = createRecipeFromSpoonacular(recipeDetails);
                Recipe savedRecipe = recipeRepository.save(recipe);
                processedRecipes.add(savedRecipe);
                
                logger.debug("Processed and stored recipe: {}", recipe.getTitle());
                
            } catch (Exception e) {
                logger.error("Error processing recipe at index {}: {}", i, e.getMessage());
            }
        }
        
        return processedRecipes;
    }

    /**
     * Create Recipe entity from Spoonacular data
     */
    private Recipe createRecipeFromSpoonacular(JSONObject recipeDetails) {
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
        
        // Ingredients
        if (recipeDetails.has("extendedIngredients")) {
            JSONArray ingredients = recipeDetails.getJSONArray("extendedIngredients");
            recipe.setIngredientsJson(ingredients.toString());
        }
        
        // Instructions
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
        int minutes = recipe.getReadyInMinutes() != null ? recipe.getReadyInMinutes() : 0;
        if (minutes <= 20) recipe.setDifficulty("Easy");
        else if (minutes <= 45) recipe.setDifficulty("Medium");
        else recipe.setDifficulty("Hard");
        
        // Default meal type if not derived
        if (recipe.getMealType() == null || recipe.getMealType().isBlank()) {
            recipe.setMealType("Dinner");
        }
        
        // Default cuisine
        if (recipe.getCuisine() == null || recipe.getCuisine().isBlank()) {
            recipe.setCuisine("International");
        }
        
        return recipe;
    }

    private java.util.List<String> toStringList(JSONArray arr) {
        java.util.List<String> list = new java.util.ArrayList<>();
        for (int i = 0; i < arr.length(); i++) list.add(arr.optString(i));
        return list;
    }

    private String capitalize(String s) {
        if (s == null || s.isBlank()) return s;
        String t = s.trim();
        return Character.toUpperCase(t.charAt(0)) + t.substring(1).toLowerCase();
    }

    /**
     * Create embeddings for recipes and store in vector database
     */
    private void createRecipeEmbeddings(List<Recipe> recipes) {
        try {
            for (Recipe recipe : recipes) {
                // Prefix text with a marker containing the recipeId so we can recover it on retrieval
                String recipeTextBody = createRecipeText(recipe);
                String recipeTextWithId = "RECIPE_ID:" + recipe.getId() + "\n" + recipeTextBody;

                // Generate embedding
                Embedding embedding = embeddingModel.embed(recipeTextWithId).content();

                // Store in embedding store (no metadata; id embedded in text)
                TextSegment segment = TextSegment.from(recipeTextWithId);
                embeddingStore.add(embedding, segment);
            }
            logger.info("Created embeddings for {} recipes", recipes.size());
        } catch (Exception e) {
            logger.error("Error creating recipe embeddings: {}", e.getMessage(), e);
        }
    }

    /**
     * Create text representation of recipe for embedding
     */
    private String createRecipeText(Recipe recipe) {
        StringBuilder text = new StringBuilder();
        text.append(recipe.getTitle()).append(" ");
        
        if (recipe.getIngredientsJson() != null) {
            text.append(recipe.getIngredientsJson()).append(" ");
        }
        
        if (recipe.getDescription() != null) {
            text.append(recipe.getDescription()).append(" ");
        }
        
        if (recipe.getCuisine() != null) {
            text.append(recipe.getCuisine()).append(" ");
        }
        
        return text.toString();
    }

    /**
     * Perform semantic search using RAG
     */
    private List<Recipe> performSemanticSearch(List<String> ingredients, String mealType, 
                                             String difficulty, int limit) {
        try {
            String queryText = createSearchQuery(ingredients, mealType, difficulty);
            logger.info("RAG query: {}", queryText);
            Embedding queryEmbedding = embeddingModel.embed(queryText).content();
            java.util.List<dev.langchain4j.store.embedding.EmbeddingMatch<TextSegment>> matches = 
                embeddingStore.findRelevant(queryEmbedding, Math.max(limit, 10));
            logger.info("RAG matches returned: {}", matches != null ? matches.size() : 0);

            java.util.List<Long> recipeIds = new java.util.ArrayList<>();
            if (matches != null) {
                for (dev.langchain4j.store.embedding.EmbeddingMatch<TextSegment> match : matches) {
                    TextSegment seg = match.embedded();
                    String text = seg != null ? seg.text() : null;
                    if (text == null) {
                        logger.warn("RAG match has no embedded text; cannot extract recipeId");
                        continue;
                    }
                    if (text.startsWith("RECIPE_ID:")) {
                        int nl = text.indexOf('\n');
                        String idStr = nl > 0 ? text.substring("RECIPE_ID:".length(), nl) : text.substring("RECIPE_ID:".length());
                        idStr = idStr.trim();
                        try {
                            Long id = Long.valueOf(idStr);
                            if (!recipeIds.contains(id)) {
                                recipeIds.add(id);
                            }
                        } catch (NumberFormatException ignore) { }
                    }
                    if (recipeIds.size() >= limit) break;
                }
            }

            if (!recipeIds.isEmpty()) {
                logger.info("RAG derived recipeIds: {}", recipeIds);
                return recipeRepository.findAllById(recipeIds);
            }

            // Fallback: DB-based ranking by ingredient overlap
            logger.warn("RAG returned no usable matches; using DB ingredient-overlap ranking fallback");
            java.util.List<Recipe> all = recipeRepository.findAll();
            java.util.List<Recipe> ranked = all.stream()
                .sorted((a,b) -> {
                    double ma = 0.0, mb = 0.0;
                    try {
                        org.json.JSONArray ia = a.getIngredientsJson() != null ? new org.json.JSONArray(a.getIngredientsJson()) : new org.json.JSONArray();
                        org.json.JSONArray ib = b.getIngredientsJson() != null ? new org.json.JSONArray(b.getIngredientsJson()) : new org.json.JSONArray();
                        ma = calculateIngredientMatch(ia, ingredients);
                        mb = calculateIngredientMatch(ib, ingredients);
                    } catch (Exception ignored) {}
                    return Double.compare(mb, ma);
                })
                .limit(limit)
                .collect(java.util.stream.Collectors.toList());
            return ranked;
        } catch (Exception e) {
            logger.error("Error performing semantic search: {}", e.getMessage(), e);
            return new java.util.ArrayList<>();
        }
    }

    /**
     * Create search query text
     */
    private String createSearchQuery(List<String> ingredients, String mealType, String difficulty) {
        StringBuilder query = new StringBuilder();
        
        // Add ingredients
        query.append("Ingredients: ").append(String.join(", ", ingredients)).append(" ");
        
        // Add meal type if specified
        if (mealType != null && !mealType.trim().isEmpty()) {
            query.append("Meal type: ").append(mealType).append(" ");
        }
        
        // Add difficulty if specified
        if (difficulty != null && !difficulty.trim().isEmpty()) {
            query.append("Difficulty: ").append(difficulty).append(" ");
        }
        
        return query.toString();
    }

    /**
     * Convert recipes to JSON response
     */
    private JSONArray convertRecipesToJson(List<Recipe> recipes, List<String> availableIngredients) {
        JSONArray result = new JSONArray();
        
        for (Recipe recipe : recipes) {
            JSONObject recipeJson = new JSONObject();
            recipeJson.put("id", recipe.getId());
            recipeJson.put("spoonacularId", recipe.getSpoonacularId());
            recipeJson.put("title", recipe.getTitle());
            recipeJson.put("imageUrl", recipe.getImageUrl());
            recipeJson.put("servings", recipe.getServings());
            recipeJson.put("difficulty", recipe.getDifficulty());
            recipeJson.put("mealType", recipe.getMealType());
            recipeJson.put("cuisine", recipe.getCuisine());
            
            // Add ingredients information
            if (recipe.getIngredientsJson() != null) {
                try {
                    JSONArray ingredients = new JSONArray(recipe.getIngredientsJson());
                    recipeJson.put("ingredients", ingredients);
                    
                    // Calculate ingredient match percentage
                    double matchPercentage = calculateIngredientMatch(ingredients, availableIngredients);
                    recipeJson.put("ingredientMatch", Math.round(matchPercentage * 100.0) / 100.0);
                    
                } catch (Exception e) {
                    logger.warn("Error parsing ingredients for recipe {}: {}", recipe.getId(), e.getMessage());
                }
            }
            
            result.put(recipeJson);
        }
        
        return result;
    }

    /**
     * Calculate ingredient match percentage
     */
    private double calculateIngredientMatch(JSONArray recipeIngredients, List<String> availableIngredients) {
        if (recipeIngredients.length() == 0 || availableIngredients.isEmpty()) {
            return 0.0;
        }
        
        int matches = 0;
        for (int i = 0; i < recipeIngredients.length(); i++) {
            try {
                JSONObject ingredient = recipeIngredients.getJSONObject(i);
                String ingredientName = ingredient.getString("name").toLowerCase();
                
                if (availableIngredients.stream().anyMatch(available -> 
                    ingredientName.contains(available) || available.contains(ingredientName))) {
                    matches++;
                }
            } catch (Exception e) {
                // Skip invalid ingredients
            }
        }
        
        return (double) matches / recipeIngredients.length();
    }

    /**
     * Fetch recipes from Spoonacular using this user's grocery items (userId or email in food_items.user_id)
     */
    public org.json.JSONArray fetchSpoonacularByUserItems(String userIdOrEmail, int maxRecipes) {
        try {
            List<FoodItem> items = foodItemRepository.findByUserId(userIdOrEmail);
            if (items == null || items.isEmpty()) {
                logger.warn("No grocery items found for userId/email: {}", userIdOrEmail);
                return new org.json.JSONArray();
            }

            // Prefer canonical names where available; filter out beverages/snacks to improve hit rate
            List<String> ingredients = items.stream()
                    .filter(i -> i.getCategory() == null || (!i.getCategory().equalsIgnoreCase("BEVERAGES") && !i.getCategory().equalsIgnoreCase("SNACKS")))
                    .map(i -> {
                        String name = (i.getCanonicalName() != null && !i.getCanonicalName().isBlank()) ? i.getCanonicalName() : i.getItemName();
                        return normalizeIngredient(name);
                    })
                    .filter(Objects::nonNull)
                    .map(String::trim)
                    .filter(s -> !s.isEmpty())
                    .map(String::toLowerCase)
                    .distinct()
                    .limit(12) // keep the list concise for better Spoonacular matching
                    .collect(Collectors.toList());

            logger.info("Spoonacular preview ingredients ({}): {}", ingredients.size(), ingredients);

            if (ingredients.isEmpty()) {
                logger.warn("No usable ingredients after normalization for userId/email: {}", userIdOrEmail);
                return new org.json.JSONArray();
            }

            return spoonacularService.findRecipesByIngredients(ingredients, Math.max(maxRecipes, 8));
        } catch (Exception e) {
            logger.error("Error fetching Spoonacular recipes for {}: {}", userIdOrEmail, e.getMessage(), e);
            return new org.json.JSONArray();
        }
    }

    private String normalizeIngredient(String raw) {
        if (raw == null) return null;
        String s = raw.toLowerCase().trim();
        // Strip obvious branding/noise
        s = s.replaceAll("reese", "");
        s = s.replaceAll("m&m'?s", "");
        s = s.replaceAll("king size", "");
        s = s.replaceAll("folgers", "");
        s = s.replaceAll("chunk ", "");
        s = s.replaceAll("\\s+", " ").trim();
        // Map common variants
        if (s.equals("parmesan")) s = "parmesan cheese";
        if (s.equals("egg")) s = "eggs";
        if (s.equals("bread")) s = "bread";
        if (s.equals("milk")) s = "milk";
        if (s.equals("chicken")) s = "chicken";
        if (s.equals("peanut butter")) s = "peanut butter";
        if (s.equals("cheese")) s = "cheese";
        return s;
    }
}
