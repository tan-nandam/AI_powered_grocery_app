package com.smartgrocery.backend.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.json.JSONArray;
import org.json.JSONObject;
import reactor.core.publisher.Mono;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class SpoonacularService {

    private static final Logger logger = LoggerFactory.getLogger(SpoonacularService.class);
    
    @Value("${spoonacular.api.key:}")
    private String apiKey;
    
    @Value("${spoonacular.api.base-url:https://api.spoonacular.com/recipes}")
    private String baseUrl;
    
    private final WebClient webClient;
    
    public SpoonacularService() {
        this.webClient = WebClient.builder()
                .baseUrl("https://api.spoonacular.com/recipes")
                .build();
    }
    
    /**
     * Find recipes by ingredients using Spoonacular API
     */
    public JSONArray findRecipesByIngredients(List<String> ingredients, int maxRecipes) {
        try {
            if (apiKey == null || apiKey.trim().isEmpty()) {
                logger.warn("Spoonacular API key not configured, returning empty results");
                return new JSONArray();
            }
            
            // Join ingredients with commas
            String ingredientsParam = ingredients.stream()
                    .map(String::trim)
                    .collect(Collectors.joining(","));
            
            String url = String.format("%s/findByIngredients?apiKey=%s&ingredients=%s&number=%d&ranking=2&ignorePantry=true",
                    baseUrl, apiKey, ingredientsParam, maxRecipes);
            
            logger.info("Fetching recipes from Spoonacular for ingredients: {}", ingredients);
            
            String response = webClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/findByIngredients")
                            .queryParam("apiKey", apiKey)
                            .queryParam("ingredients", ingredientsParam)
                            .queryParam("number", maxRecipes)
                            .queryParam("ranking", 2)
                            .queryParam("ignorePantry", true)
                            .build())
                    .retrieve()
                    .bodyToMono(String.class)
                    .block();
            
            if (response != null && !response.trim().isEmpty()) {
                JSONArray recipes = new JSONArray(response);
                logger.info("Found {} recipes from Spoonacular", recipes.length());
                return recipes;
            } else {
                logger.warn("Empty response from Spoonacular API");
                return new JSONArray();
            }
            
        } catch (Exception e) {
            logger.error("Error fetching recipes from Spoonacular: {}", e.getMessage(), e);
            return new JSONArray();
        }
    }
    
    /**
     * Get detailed recipe information by recipe ID
     */
    public JSONObject getRecipeDetails(int recipeId) {
        try {
            if (apiKey == null || apiKey.trim().isEmpty()) {
                logger.warn("Spoonacular API key not configured");
                return null;
            }
            
            String response = webClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/" + recipeId + "/information")
                            .queryParam("apiKey", apiKey)
                            .queryParam("includeNutrition", true)
                            .build())
                    .retrieve()
                    .bodyToMono(String.class)
                    .block();
            
            if (response != null && !response.trim().isEmpty()) {
                return new JSONObject(response);
            }
            
        } catch (Exception e) {
            logger.error("Error fetching recipe details for ID {}: {}", recipeId, e.getMessage(), e);
        }
        
        return null;
    }
    
    /**
     * Get recipe instructions by recipe ID
     */
    public JSONArray getRecipeInstructions(int recipeId) {
        try {
            if (apiKey == null || apiKey.trim().isEmpty()) {
                logger.warn("Spoonacular API key not configured");
                return new JSONArray();
            }
            
            String response = webClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/" + recipeId + "/analyzedInstructions")
                            .queryParam("apiKey", apiKey)
                            .build())
                    .retrieve()
                    .bodyToMono(String.class)
                    .block();
            
            if (response != null && !response.trim().isEmpty()) {
                return new JSONArray(response);
            }
            
        } catch (Exception e) {
            logger.error("Error fetching recipe instructions for ID {}: {}", recipeId, e.getMessage(), e);
        }
        
        return new JSONArray();
    }
}
