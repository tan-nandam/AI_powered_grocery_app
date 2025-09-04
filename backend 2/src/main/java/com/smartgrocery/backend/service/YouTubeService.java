package com.smartgrocery.backend.service;

import java.util.ArrayList;
import java.util.List;

import org.json.JSONArray;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

@Service
public class YouTubeService {
    
    @Value("${YOUTUBE_API_KEY:}")
    private String youtubeApiKey;
    
    private static final String YOUTUBE_SEARCH_URL = "https://www.googleapis.com/youtube/v3/search";
    private static final String YOUTUBE_VIDEOS_URL = "https://www.googleapis.com/youtube/v3/videos";
    
    public List<JSONObject> searchRecipeVideos(String searchQuery, int maxResults) {
        List<JSONObject> videos = new ArrayList<>();
        
        try {
            if (youtubeApiKey == null || youtubeApiKey.isEmpty()) {
                System.err.println("YouTube API key not configured");
                return createMockVideos(searchQuery, maxResults);
            }
            
            // Try multiple search strategies for better results
            List<String> searchQueries = generateSearchVariations(searchQuery);
            
            for (String query : searchQueries) {
                System.out.println("Trying YouTube search with query: " + query);
                
                List<JSONObject> queryResults = performSingleSearch(query, maxResults);
                
                // Filter and score results based on relevance
                List<JSONObject> filteredResults = filterAndScoreResults(queryResults, searchQuery);
                
                videos.addAll(filteredResults);
                
                // If we have enough good results, break early
                if (videos.size() >= maxResults) {
                    break;
                }
            }
            
            // Remove duplicates and limit results
            videos = removeDuplicatesAndLimit(videos, maxResults);
            
        } catch (Exception e) {
            System.err.println("Error searching YouTube videos: " + e.getMessage());
            e.printStackTrace();
            // Return mock videos as fallback
            return createMockVideos(searchQuery, maxResults);
        }
        
        return videos;
    }
    
    private List<JSONObject> performSingleSearch(String query, int maxResults) {
        List<JSONObject> videos = new ArrayList<>();
        
        try {
            // Build search URL with enhanced parameters
            String url = UriComponentsBuilder.fromHttpUrl(YOUTUBE_SEARCH_URL)
                    .queryParam("part", "snippet")
                    .queryParam("q", query)
                    .queryParam("type", "video")
                    .queryParam("maxResults", maxResults * 2) // Get more results to filter
                    .queryParam("order", "relevance")
                    .queryParam("videoCategoryId", "26") // Howto & Style category
                    .queryParam("videoDefinition", "any")
                    .queryParam("videoDuration", "medium") // Prefer medium length videos (4-20 min)
                    .queryParam("key", youtubeApiKey)
                    .build()
                    .toUriString();
            
            RestTemplate restTemplate = new RestTemplate();
            ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
            
            JSONObject responseJson = new JSONObject(response.getBody());
            JSONArray items = responseJson.getJSONArray("items");
            
            // Get video IDs for duration lookup
            List<String> videoIds = new ArrayList<>();
            for (int i = 0; i < items.length(); i++) {
                JSONObject item = items.getJSONObject(i);
                String videoId = item.getJSONObject("id").getString("videoId");
                videoIds.add(videoId);
            }
            
            if (videoIds.isEmpty()) {
                return videos;
            }
            
            // Get video details (duration, etc.)
            String videoDetailsUrl = UriComponentsBuilder.fromHttpUrl(YOUTUBE_VIDEOS_URL)
                    .queryParam("part", "contentDetails,statistics")
                    .queryParam("id", String.join(",", videoIds))
                    .queryParam("key", youtubeApiKey)
                    .build()
                    .toUriString();
            
            ResponseEntity<String> detailsResponse = restTemplate.getForEntity(videoDetailsUrl, String.class);
            JSONObject detailsJson = new JSONObject(detailsResponse.getBody());
            JSONArray detailsItems = detailsJson.getJSONArray("items");
            
            // Combine search results with details
            for (int i = 0; i < items.length() && i < detailsItems.length(); i++) {
                JSONObject searchItem = items.getJSONObject(i);
                JSONObject detailsItem = detailsItems.getJSONObject(i);
                
                JSONObject video = new JSONObject();
                JSONObject snippet = searchItem.getJSONObject("snippet");
                
                video.put("videoId", searchItem.getJSONObject("id").getString("videoId"));
                video.put("title", snippet.getString("title"));
                video.put("description", snippet.optString("description", ""));
                video.put("channelTitle", snippet.getString("channelTitle"));
                video.put("publishedAt", snippet.getString("publishedAt"));
                
                // Thumbnail
                JSONObject thumbnails = snippet.getJSONObject("thumbnails");
                if (thumbnails.has("high")) {
                    video.put("thumbnail", thumbnails.getJSONObject("high").getString("url"));
                } else if (thumbnails.has("medium")) {
                    video.put("thumbnail", thumbnails.getJSONObject("medium").getString("url"));
                } else {
                    video.put("thumbnail", thumbnails.getJSONObject("default").getString("url"));
                }
                
                // Duration
                String duration = detailsItem.getJSONObject("contentDetails").getString("duration");
                video.put("duration", formatDuration(duration));
                
                // View count
                JSONObject statistics = detailsItem.optJSONObject("statistics");
                if (statistics != null) {
                    video.put("viewCount", statistics.optString("viewCount", "0"));
                }
                
                videos.add(video);
            }
            
        } catch (Exception e) {
            System.err.println("Error in single YouTube search: " + e.getMessage());
        }
        
        return videos;
    }
    
    private String formatDuration(String isoDuration) {
        try {
            // Convert ISO 8601 duration (PT15M33S) to readable format (15:33)
            String duration = isoDuration.replace("PT", "");
            
            int hours = 0;
            int minutes = 0;
            int seconds = 0;
            
            if (duration.contains("H")) {
                hours = Integer.parseInt(duration.substring(0, duration.indexOf("H")));
                duration = duration.substring(duration.indexOf("H") + 1);
            }
            
            if (duration.contains("M")) {
                minutes = Integer.parseInt(duration.substring(0, duration.indexOf("M")));
                duration = duration.substring(duration.indexOf("M") + 1);
            }
            
            if (duration.contains("S")) {
                seconds = Integer.parseInt(duration.substring(0, duration.indexOf("S")));
            }
            
            if (hours > 0) {
                return String.format("%d:%02d:%02d", hours, minutes, seconds);
            } else {
                return String.format("%d:%02d", minutes, seconds);
            }
        } catch (Exception e) {
            return "N/A";
        }
    }
    
    // Generate multiple search query variations for better results
    private List<String> generateSearchVariations(String originalQuery) {
        List<String> variations = new ArrayList<>();
        
        // Add original query first
        variations.add(originalQuery);
        
        // Extract recipe name from query (remove common cooking terms)
        String recipeName = originalQuery
                .replaceAll("(?i)\\b(how to make|recipe|tutorial|easy|cooking|homemade)\\b", "")
                .trim()
                .replaceAll("\\s+", " ");
        
        if (!recipeName.isEmpty() && !recipeName.equals(originalQuery)) {
            // Add variations with different cooking terms
            variations.add(recipeName + " recipe");
            variations.add("how to make " + recipeName);
            variations.add(recipeName + " cooking tutorial");
            variations.add("best " + recipeName + " recipe");
            variations.add(recipeName + " easy recipe");
        }
        
        return variations;
    }
    
    // Filter and score results based on cooking video relevance
    private List<JSONObject> filterAndScoreResults(List<JSONObject> videos, String originalQuery) {
        List<JSONObject> scoredVideos = new ArrayList<>();
        
        String[] cookingKeywords = {"recipe", "cooking", "how to make", "tutorial", "kitchen", "chef", "food", "baking"};
        String[] queryWords = originalQuery.toLowerCase().split("\\s+");
        
        for (JSONObject video : videos) {
            String title = video.optString("title", "").toLowerCase();
            String description = video.optString("description", "").toLowerCase();
            String channel = video.optString("channelTitle", "").toLowerCase();
            
            int score = 0;
            
            // Score based on cooking keywords in title
            for (String keyword : cookingKeywords) {
                if (title.contains(keyword)) score += 3;
                if (description.contains(keyword)) score += 1;
                if (channel.contains(keyword)) score += 2;
            }
            
            // Score based on query words in title
            for (String word : queryWords) {
                if (word.length() > 2 && title.contains(word)) score += 5;
                if (word.length() > 2 && description.contains(word)) score += 2;
            }
            
            // Bonus for popular cooking channels (heuristic)
            if (channel.contains("kitchen") || channel.contains("chef") || 
                channel.contains("cooking") || channel.contains("recipe")) {
                score += 2;
            }
            
            // Only include videos with reasonable cooking relevance
            if (score >= 3) {
                video.put("relevanceScore", score);
                scoredVideos.add(video);
            }
        }
        
        // Sort by score (descending)
        scoredVideos.sort((a, b) -> Integer.compare(
            b.optInt("relevanceScore", 0), 
            a.optInt("relevanceScore", 0)
        ));
        
        return scoredVideos;
    }
    
    // Remove duplicate videos and limit results
    private List<JSONObject> removeDuplicatesAndLimit(List<JSONObject> videos, int maxResults) {
        List<JSONObject> uniqueVideos = new ArrayList<>();
        List<String> seenVideoIds = new ArrayList<>();
        
        for (JSONObject video : videos) {
            String videoId = video.optString("videoId", "");
            if (!videoId.isEmpty() && !seenVideoIds.contains(videoId)) {
                seenVideoIds.add(videoId);
                uniqueVideos.add(video);
                
                if (uniqueVideos.size() >= maxResults) {
                    break;
                }
            }
        }
        
        return uniqueVideos;
    }
    
    // Mock videos for when YouTube API is not available
    private List<JSONObject> createMockVideos(String searchQuery, int maxResults) {
        List<JSONObject> mockVideos = new ArrayList<>();
        
        for (int i = 1; i <= Math.min(maxResults, 3); i++) {
            JSONObject video = new JSONObject();
            video.put("videoId", "mock_video_" + i);
            video.put("title", searchQuery + " - Recipe Tutorial " + i);
            video.put("description", "Learn how to make " + searchQuery + " step by step!");
            video.put("channelTitle", "Cooking Channel " + i);
            video.put("thumbnail", "https://via.placeholder.com/320x180?text=" + searchQuery.replace(" ", "+"));
            video.put("duration", "12:3" + i);
            video.put("viewCount", String.valueOf(10000 * i));
            mockVideos.add(video);
        }
        
        return mockVideos;
    }
} 