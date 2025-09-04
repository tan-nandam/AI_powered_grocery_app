package com.smartgrocery.backend.service;

import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

@Service
public class AIClientService {

    @Value("${openai.api.key}")
    private String openAiApiKey;

    private static final String OPENAI_ENDPOINT = "https://api.openai.com/v1/chat/completions";
    private static final String MODEL = "gpt-4";

    /**
     * Makes a generic OpenAI API call with the given prompt
     */
    public String callOpenAI(String prompt) {
        return callOpenAI(prompt, 0, 42); // Default temperature and seed
    }

    /**
     * Makes an OpenAI API call with custom temperature and seed
     */
    public String callOpenAI(String prompt, double temperature, int seed) {
        try {
            RestTemplate restTemplate = new RestTemplate();
            JSONObject requestBody = buildRequestBody(prompt, temperature, seed);
            HttpHeaders headers = buildHeaders();
            HttpEntity<String> entity = new HttpEntity<>(requestBody.toString(), headers);

            ResponseEntity<String> response = restTemplate.postForEntity(OPENAI_ENDPOINT, entity, String.class);
            
            // Debug logging
            System.out.println("DEBUG: OpenAI API Response Status: " + response.getStatusCode());
            System.out.println("DEBUG: OpenAI API Response Body: " + response.getBody());
            
            String extractedContent = extractContentFromResponse(response.getBody());
            System.out.println("DEBUG: Extracted Content: " + extractedContent);
            
            return extractedContent;
        } catch (Exception e) {
            System.err.println("Error calling OpenAI API: " + e.getMessage());
            e.printStackTrace();
            throw new RuntimeException("OpenAI API call failed", e);
        }
    }

    /**
     * Makes an OpenAI API call and returns the raw response for debugging
     */
    public String callOpenAIWithDebug(String prompt) {
        try {
            System.out.println("DEBUG: OpenAI API Key configured: " + (openAiApiKey != null && !openAiApiKey.isEmpty()));
            System.out.println("DEBUG: Sending request to OpenAI with prompt length: " + prompt.length());

            RestTemplate restTemplate = new RestTemplate();
            JSONObject requestBody = buildRequestBody(prompt, 0.7, 42);
            HttpHeaders headers = buildHeaders();
            HttpEntity<String> entity = new HttpEntity<>(requestBody.toString(), headers);

            ResponseEntity<String> response = restTemplate.postForEntity(OPENAI_ENDPOINT, entity, String.class);
            System.out.println("DEBUG: OpenAI response status: " + response.getStatusCode());

            return extractContentFromResponse(response.getBody());
        } catch (Exception e) {
            System.err.println("Error in OpenAI API call with debug: " + e.getMessage());
            e.printStackTrace();
            return "[]"; // Return empty JSON array as fallback
        }
    }

    /**
     * Builds the request body for OpenAI API
     */
    private JSONObject buildRequestBody(String prompt, double temperature, int seed) {
        JSONObject requestBody = new JSONObject();
        requestBody.put("model", MODEL);
        requestBody.put("temperature", temperature);
        requestBody.put("seed", seed);

        JSONArray messages = new JSONArray();
        JSONObject userMessage = new JSONObject();
        userMessage.put("role", "user");
        userMessage.put("content", prompt);
        messages.put(userMessage);
        requestBody.put("messages", messages);

        return requestBody;
    }

    /**
     * Builds HTTP headers for OpenAI API
     */
    private HttpHeaders buildHeaders() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(openAiApiKey);
        return headers;
    }

    /**
     * Extracts content from OpenAI API response
     */
    private String extractContentFromResponse(String responseBody) {
        JSONObject responseJson = new JSONObject(responseBody);
        return responseJson
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content");
    }

    /**
     * Gets the OpenAI API key (for backward compatibility)
     */
    public String getOpenAiApiKey() {
        return openAiApiKey;
    }
} 