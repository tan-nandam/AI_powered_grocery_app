#!/usr/bin/env python3
"""
Test script for the LangChain service
"""

import requests
import json
import os

# Service URL
BASE_URL = "http://localhost:8001"

def test_health():
    """Test health endpoint"""
    print("Testing health endpoint...")
    try:
        response = requests.get(f"{BASE_URL}/health")
        print(f"Status: {response.status_code}")
        print(f"Response: {response.json()}")
        return response.status_code == 200
    except Exception as e:
        print(f"Error: {e}")
        return False

def test_embedding_creation():
    """Test embedding creation with sample recipes"""
    print("\nTesting embedding creation...")
    
    # Sample recipe data
    sample_recipes = [
        {
            "id": 1,
            "title": "Chicken Pasta",
            "instructions": "Cook pasta, grill chicken, combine with sauce",
            "ingredients": "pasta, chicken, tomato sauce",
            "cuisine": "Italian",
            "meal_type": "dinner",
            "difficulty": "easy"
        },
        {
            "id": 2,
            "title": "Vegetable Stir Fry",
            "instructions": "Chop vegetables, stir fry with soy sauce",
            "ingredients": "broccoli, carrots, soy sauce",
            "cuisine": "Asian",
            "meal_type": "lunch",
            "difficulty": "medium"
        }
    ]
    
    try:
        response = requests.post(
            f"{BASE_URL}/embeddings/create",
            json=sample_recipes,
            headers={"Content-Type": "application/json"}
        )
        print(f"Status: {response.status_code}")
        print(f"Response: {response.json()}")
        return response.status_code == 200
    except Exception as e:
        print(f"Error: {e}")
        return False

def test_recipe_search():
    """Test recipe search"""
    print("\nTesting recipe search...")
    
    search_query = {
        "ingredients": ["chicken", "pasta"],
        "meal_type": "dinner",
        "limit": 3
    }
    
    try:
        response = requests.post(
            f"{BASE_URL}/search/recipes",
            json=search_query,
            headers={"Content-Type": "application/json"}
        )
        print(f"Status: {response.status_code}")
        print(f"Response: {response.json()}")
        return response.status_code == 200
    except Exception as e:
        print(f"Error: {e}")
        return False

def test_collection_count():
    """Test collection count endpoint"""
    print("\nTesting collection count...")
    try:
        response = requests.get(f"{BASE_URL}/collections/recipes/count")
        print(f"Status: {response.status_code}")
        print(f"Response: {response.json()}")
        return response.status_code == 200
    except Exception as e:
        print(f"Error: {e}")
        return False

def main():
    """Run all tests"""
    print("🧪 Testing LangChain Service")
    print("=" * 40)
    
    # Check if service is running
    if not test_health():
        print("❌ Service is not running or unhealthy")
        return
    
    print("✅ Service is healthy")
    
    # Test embedding creation
    if test_embedding_creation():
        print("✅ Embedding creation works")
    else:
        print("❌ Embedding creation failed")
    
    # Test collection count
    if test_collection_count():
        print("✅ Collection count works")
    else:
        print("❌ Collection count failed")
    
    # Test recipe search
    if test_recipe_search():
        print("✅ Recipe search works")
    else:
        print("❌ Recipe search failed")
    
    print("\n🎯 Test completed!")

if __name__ == "__main__":
    main()
