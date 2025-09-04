package com.smartgrocery.backend.service;

import com.smartgrocery.backend.entity.Recipe;
import com.smartgrocery.backend.service.YouTubeService;
import org.json.JSONArray;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.http.MediaType;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.stream.Collectors;
import jakarta.annotation.PostConstruct;

@Service
public class LangChainService {

    private static final Logger logger = LoggerFactory.getLogger(LangChainService.class);

    @Value("${langchain.service.url:http://smartgrocery-langchain:8001}")
    private String langchainServiceUrl;

    @Autowired
    private YouTubeService youTubeService;

    private WebClient webClient;

    public LangChainService() { }

    @PostConstruct
    private void initClient() {
        this.webClient = WebClient.builder()
                .baseUrl(langchainServiceUrl)
                .build();
        logger.info("LangChainService WebClient initialized with baseUrl={}", langchainServiceUrl);
    }

    /**
     * Create embeddings for recipes using the Python LangChain service
     */
    public boolean createRecipeEmbeddings(List<Recipe> recipes) {
        try {
            logger.info("Creating embeddings for {} recipes using LangChain service", recipes.size());

            // Convert recipes to JSON format expected by Python service
            JSONArray recipesJson = new JSONArray();
            for (Recipe recipe : recipes) {
                JSONObject recipeJson = new JSONObject();
                recipeJson.put("id", recipe.getId());
                recipeJson.put("title", recipe.getTitle());
                // Extract simple text from complex JSON structures
                String simpleInstructions = extractSimpleTextFromJson(recipe.getInstructionsJson());
                String simpleIngredients = extractSimpleTextFromJson(recipe.getIngredientsJson());
                
                recipeJson.put("instructions", simpleInstructions);
                
                // Handle optional fields
                if (simpleIngredients != null && !simpleIngredients.trim().isEmpty()) {
                    recipeJson.put("ingredients", simpleIngredients);
                }
                if (recipe.getCuisine() != null) {
                    recipeJson.put("cuisine", recipe.getCuisine());
                }
                if (recipe.getMealType() != null) {
                    recipeJson.put("meal_type", recipe.getMealType());
                }
                if (recipe.getDifficulty() != null) {
                    recipeJson.put("difficulty", recipe.getDifficulty());
                }
                
                                    recipesJson.put(recipeJson);
                }
        
                // Debug: Log the JSON being sent
                logger.info("Sending recipes JSON to LangChain service: {}", recipesJson.toString());
        
                // Call Python LangChain service
                String response = webClient.post()
                    .uri("/embeddings/create")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(recipesJson.toString())
                    .retrieve()
                    .bodyToMono(String.class)
                    .block();

            if (response != null) {
                JSONObject responseJson = new JSONObject(response);
                boolean success = responseJson.getBoolean("success");
                int count = responseJson.getInt("count");
                String message = responseJson.getString("message");
                
                logger.info("Embedding creation response: success={}, count={}, message={}", 
                           success, count, message);
                
                return success;
            }

            return false;

        } catch (Exception e) {
            logger.error("Error creating recipe embeddings: {}", e.getMessage(), e);
            return false;
        }
    }

    /**
     * Search recipes using RAG via the Python LangChain service
     */
    public JSONArray searchRecipes(List<String> ingredients, String mealType, 
                                  String difficulty, int limit) {
        try {
            logger.info("Searching recipes for ingredients: {}, mealType: {}, difficulty: {}, limit: {}", 
                       ingredients, mealType, difficulty, limit);

            // Create search query
            JSONObject searchQuery = new JSONObject();
            searchQuery.put("ingredients", new JSONArray(ingredients));
            searchQuery.put("limit", limit);
            
            if (mealType != null && !mealType.trim().isEmpty()) {
                searchQuery.put("meal_type", mealType);
            }
            if (difficulty != null && !difficulty.trim().isEmpty()) {
                searchQuery.put("difficulty", difficulty);
            }

            // Call Python LangChain service
            logger.info("Sending JSON to Python service: {}", searchQuery.toString());
            String response = webClient.post()
                    .uri("/search/recipes")
                    .bodyValue(searchQuery.toString())
                    .header("Content-Type", "application/json")
                    .retrieve()
                    .bodyToMono(String.class)
                    .block();

            if (response != null) {
                JSONObject responseJson = new JSONObject(response);
                boolean success = responseJson.getBoolean("success");
                
                if (success) {
                    JSONArray recipes = responseJson.getJSONArray("recipes");
                    int count = responseJson.getInt("count");
                    logger.info("Found {} recipes using RAG", count);
                    return recipes;
                } else {
                    logger.warn("Recipe search failed: {}", response);
                    return new JSONArray();
                }
            }

            return new JSONArray();

        } catch (Exception e) {
            logger.error("Error searching recipes: {}", e.getMessage(), e);
            return new JSONArray();
        }
    }

    /**
     * Enhanced recipe search using AI with RAG context for intelligent meal recommendations
     */
    public JSONArray enhancedRecipeSearch(List<String> ingredients, String mealType, String difficulty, 
                                        String prepTime, String dietaryPreference, String cuisine, int limit) {
        try {
            // Build enhanced search query
            JSONObject searchQuery = new JSONObject();
            searchQuery.put("ingredients", ingredients);
            searchQuery.put("limit", limit);
            
            if (mealType != null && !mealType.trim().isEmpty() && !mealType.equalsIgnoreCase("any")) {
                searchQuery.put("meal_type", mealType);
            }
            if (difficulty != null && !difficulty.trim().isEmpty() && !difficulty.equalsIgnoreCase("any")) {
                searchQuery.put("difficulty", difficulty);
            }
            if (prepTime != null && !prepTime.trim().isEmpty() && !prepTime.equalsIgnoreCase("any")) {
                searchQuery.put("prep_time", prepTime);
            }
            if (dietaryPreference != null && !dietaryPreference.trim().isEmpty() && !dietaryPreference.equalsIgnoreCase("any")) {
                searchQuery.put("dietary_preference", dietaryPreference);
            }
            if (cuisine != null && !cuisine.trim().isEmpty() && !cuisine.equalsIgnoreCase("any")) {
                searchQuery.put("cuisine", cuisine);
            }

            // Call Python LangChain service enhanced endpoint
            logger.info("Sending enhanced search to Python service: {}", searchQuery.toString());
            String response = webClient.post()
                    .uri("/search/recipes/enhanced")
                    .bodyValue(searchQuery.toString())
                    .header("Content-Type", "application/json")
                    .retrieve()
                    .bodyToMono(String.class)
                    .block();

            if (response != null) {
                JSONObject responseJson = new JSONObject(response);
                boolean success = responseJson.getBoolean("success");
                
                if (success) {
                    JSONArray recipes = responseJson.getJSONArray("recipes");
                    int count = responseJson.getInt("count");
                    logger.info("AI found {} enhanced recipe recommendations", count);
                    return recipes;
                } else {
                    logger.warn("Enhanced recipe search failed: {}", response);
                    return new JSONArray();
                }
            }

            return new JSONArray();

        } catch (Exception e) {
            logger.error("Error in enhanced recipe search: {}", e.getMessage(), e);
            return new JSONArray();
        }
    }

    /**
     * Get AI-enhanced recipe recommendations with YouTube videos
     * This combines RAG-based AI recommendations with top-rated YouTube cooking videos
     */
    public JSONObject getEnhancedRecommendationsWithVideos(List<String> ingredients, String mealType, String difficulty, 
                                                          String prepTime, String dietaryPreference, String cuisine, int limit) {
        try {
            logger.info("Getting enhanced AI recommendations with YouTube videos for ingredients: {}", ingredients);
            
            // Get AI recipe recommendations from Python service
            JSONArray aiRecommendations = enhancedRecipeSearch(ingredients, mealType, difficulty, prepTime, dietaryPreference, cuisine, limit);
            
            // Create response object
            JSONObject response = new JSONObject();
            response.put("success", true);
            response.put("ai_recommendations", aiRecommendations);
            response.put("youtube_videos", new JSONArray());
            
            // Add YouTube videos for each recipe recommendation
            if (aiRecommendations.length() > 0) {
                JSONArray videosArray = new JSONArray();
                
                for (int i = 0; i < aiRecommendations.length(); i++) {
                    try {
                        JSONObject recipe = aiRecommendations.getJSONObject(i);
                        String recipeTitle = recipe.getString("title");
                        
                        // Search for YouTube videos for this recipe
                        List<org.json.JSONObject> videos = youTubeService.searchRecipeVideos(recipeTitle, 2); // Get top 2 videos per recipe
                        
                        // Convert to JSONArray and add to response
                        JSONArray recipeVideos = new JSONArray();
                        for (org.json.JSONObject video : videos) {
                            recipeVideos.put(video);
                        }
                        
                        // Add recipe with its videos
                        JSONObject recipeWithVideos = new JSONObject();
                        recipeWithVideos.put("recipe", recipe);
                        recipeWithVideos.put("videos", recipeVideos);
                        videosArray.put(recipeWithVideos);
                        
                    } catch (Exception e) {
                        logger.warn("Error getting videos for recipe {}: {}", i, e.getMessage());
                        // Continue with other recipes
                    }
                }
                
                response.put("youtube_videos", videosArray);
            }
            
            logger.info("Successfully generated enhanced recommendations with {} recipes and YouTube videos", aiRecommendations.length());
            return response;
            
        } catch (Exception e) {
            logger.error("Error getting enhanced recommendations with videos: {}", e.getMessage(), e);
            
            // Return error response
            JSONObject errorResponse = new JSONObject();
            errorResponse.put("success", false);
            errorResponse.put("error", e.getMessage());
            errorResponse.put("ai_recommendations", new JSONArray());
            errorResponse.put("youtube_videos", new JSONArray());
            return errorResponse;
        }
    }

    /**
     * Get the count of embeddings in the collection
     */
    public int getEmbeddingCount() {
        try {
            String response = webClient.get()
                    .uri("/collections/recipes/count")
                    .retrieve()
                    .bodyToMono(String.class)
                    .block();

            if (response != null) {
                JSONObject responseJson = new JSONObject(response);
                return responseJson.getInt("count");
            }

            return 0;

        } catch (Exception e) {
            logger.error("Error getting embedding count: {}", e.getMessage(), e);
            return 0;
        }
    }

    /**
     * Check if the LangChain service is healthy
     */
    public boolean isServiceHealthy() {
        try {
            String response = webClient.get()
                    .uri("/health")
                    .retrieve()
                    .bodyToMono(String.class)
                    .block();

            if (response != null) {
                JSONObject responseJson = new JSONObject(response);
                return responseJson.getString("status").equals("healthy");
            }

            return false;

        } catch (Exception e) {
            logger.error("Error checking LangChain service health: {}", e.getMessage(), e);
            return false;
        }
    }

    /**
     * Extract simple text from complex JSON structures
     * This method simplifies complex nested JSON into readable text for embeddings
     */
    private String extractSimpleTextFromJson(String jsonString) {
        if (jsonString == null || jsonString.trim().isEmpty()) {
            return "";
        }
        
        try {
            // Try to parse as JSON and extract meaningful text
            JSONArray jsonArray = new JSONArray(jsonString);
            StringBuilder textBuilder = new StringBuilder();
            
            for (int i = 0; i < jsonArray.length(); i++) {
                JSONObject item = jsonArray.getJSONObject(i);
                
                // Extract name if present
                if (item.has("name") && !item.getString("name").trim().isEmpty()) {
                    textBuilder.append(item.getString("name")).append(": ");
                }
                
                // Extract steps if present
                if (item.has("steps")) {
                    JSONArray steps = item.getJSONArray("steps");
                    for (int j = 0; j < steps.length(); j++) {
                        JSONObject step = steps.getJSONObject(j);
                        if (step.has("step")) {
                            textBuilder.append(step.getString("step")).append(" ");
                        }
                    }
                }
            }
            
            String result = textBuilder.toString().trim();
            // Limit length to avoid extremely long strings
            if (result.length() > 1000) {
                result = result.substring(0, 1000) + "...";
            }
            return result;
            
        } catch (Exception e) {
            // If JSON parsing fails, return a simplified version of the original string
            String simplified = jsonString.replaceAll("[\\{\\}\"\\[\\]]", " ")
                                       .replaceAll("\\s+", " ")
                                       .trim();
            if (simplified.length() > 1000) {
                simplified = simplified.substring(0, 1000) + "...";
            }
            return simplified;
        }
    }
}
