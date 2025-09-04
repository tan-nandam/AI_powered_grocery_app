from fastapi import FastAPI, HTTPException, Request
from fastapi.middleware.cors import CORSMiddleware
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse
from pydantic import BaseModel
from typing import List, Optional, Dict, Any
import os
import json
import logging
from dotenv import load_dotenv

# Load environment variables from .env file
load_dotenv()

# LangChain imports
from langchain_openai import OpenAIEmbeddings, ChatOpenAI
from langchain_community.vectorstores import Chroma
from langchain.text_splitter import RecursiveCharacterTextSplitter
from langchain.schema import Document

# Configure logging
logging.basicConfig(level=logging.INFO)
logger = logging.getLogger(__name__)

app = FastAPI(title="Recipe RAG Service", version="1.0.0")

# Add validation error handler
@app.exception_handler(RequestValidationError)
async def validation_exception_handler(request: Request, exc: RequestValidationError):
    """Handle validation errors and log detailed information"""
    logger.error(f"Validation error: {exc.errors()}")
    logger.error(f"Request body: {await request.body()}")
    return JSONResponse(
        status_code=422,
        content={"detail": "Validation error", "errors": exc.errors()}
    )

# CORS middleware
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

# Pydantic models
class Recipe(BaseModel):
    id: Optional[int] = None  # Make id optional since we don't always have it
    title: str
    instructions: Optional[str] = ""  # Make instructions optional with default empty string
    ingredients: Optional[str] = None
    cuisine: Optional[str] = None
    meal_type: Optional[str] = None
    difficulty: Optional[str] = None

class RecipeQuery(BaseModel):
    ingredients: List[str]
    meal_type: Optional[str] = None
    difficulty: Optional[str] = None
    limit: int = 5

class EnhancedRecipeQuery(BaseModel):
    ingredients: List[str]
    meal_type: Optional[str] = None
    difficulty: Optional[str] = None
    prep_time: Optional[str] = None  # Quick, Medium, Long
    dietary_preference: Optional[str] = None  # veg, nonveg, vegan
    cuisine: Optional[str] = None
    limit: int = 5

class EmbeddingResponse(BaseModel):
    success: bool
    message: str
    count: int

class SearchResponse(BaseModel):
    success: bool
    recipes: List[Dict[str, Any]]
    count: int

# Global variables
embeddings = None
vectorstore = None
chat_model = None
collection_name = "recipes"

def initialize_langchain():
    """Initialize LangChain components"""
    global embeddings, vectorstore, chat_model
    
    try:
        # Get OpenAI API key from environment
        api_key = os.getenv("OPENAI_API_KEY")
        if not api_key:
            raise ValueError("OPENAI_API_KEY environment variable not set")
        
        # Initialize OpenAI embeddings with explicit base URL
        embeddings = OpenAIEmbeddings(
            model="text-embedding-3-small",
            openai_api_key=api_key,
            openai_api_base="https://api.openai.com/v1"
        )
        
        # Initialize OpenAI chat model for intelligent recommendations
        chat_model = ChatOpenAI(
            model="gpt-3.5-turbo",
            openai_api_key=api_key,
            temperature=0.7,
            openai_api_base="https://api.openai.com/v1"
        )
        
        # Initialize ChromaDB vector store
        vectorstore = Chroma(
            collection_name=collection_name,
            embedding_function=embeddings,
            persist_directory="./chroma_db"
        )
        
        logger.info("LangChain components initialized successfully")
        return True
        
    except Exception as e:
        logger.error(f"Failed to initialize LangChain: {str(e)}")
        return False

def get_langchain_components():
    """Get LangChain components, initializing if needed"""
    global embeddings, vectorstore, chat_model
    
    if embeddings is None or vectorstore is None or chat_model is None:
        if not initialize_langchain():
            raise HTTPException(status_code=500, detail="Failed to initialize LangChain components")
    
    return embeddings, vectorstore, chat_model

@app.on_event("startup")
async def startup_event():
    """Initialize service on startup"""
    if not initialize_langchain():
        logger.error("Failed to initialize LangChain components")

@app.get("/health")
async def health_check():
    """Health check endpoint"""
    return {
        "status": "healthy",
        "langchain_initialized": embeddings is not None and vectorstore is not None,
        "collection_name": collection_name
    }

@app.post("/embeddings/create", response_model=EmbeddingResponse)
async def create_embeddings(recipes: List[Recipe]):
    """Create embeddings for recipes and store in ChromaDB"""
    try:
        embeddings, vectorstore, chat_model = get_langchain_components()
        
        # Debug: Log the received data
        logger.info(f"Received {len(recipes)} recipes for embedding creation")
        if recipes:
            logger.info(f"First recipe: id={recipes[0].id}, title={recipes[0].title}")
            logger.info(f"First recipe instructions length: {len(recipes[0].instructions) if recipes[0].instructions else 0}")
            logger.info(f"First recipe ingredients length: {len(recipes[0].ingredients) if recipes[0].ingredients else 0}")
            
            # Log the first recipe structure for debugging
            logger.info(f"First recipe structure: {recipes[0].dict()}")
        
        if not recipes:
            return EmbeddingResponse(
                success=False,
                message="No recipes provided",
                count=0
            )
        
        # First, check for existing recipes to avoid duplicates
        existing_data = vectorstore.get()
        existing_titles = set()
        if existing_data and existing_data["metadatas"]:
            for metadata in existing_data["metadatas"]:
                if metadata and "title" in metadata:
                    title = metadata["title"]
                    if isinstance(title, bytes):
                        title = title.decode('utf-8', errors='ignore')
                    existing_titles.add(title.lower().strip())
        
        # Prepare documents for embedding (deduplicated)
        documents = []
        unique_recipes = set()
        added_count = 0
        
        for recipe in recipes:
            # Create a unique key for deduplication
            recipe_key = f"{recipe.title.lower().strip()}_{recipe.cuisine or ''}_{recipe.meal_type or ''}"
            
            # Skip if we've already processed this exact recipe in this batch
            if recipe_key in unique_recipes:
                logger.info(f"Skipping duplicate recipe in batch: {recipe.title}")
                continue
            
            # Skip if this recipe already exists in the vector store
            if recipe.title.lower().strip() in existing_titles:
                logger.info(f"Skipping existing recipe: {recipe.title}")
                continue
            
            # Create recipe text for embedding
            recipe_text = f"Title: {recipe.title}\n"
            if recipe.ingredients:
                recipe_text += f"Ingredients: {recipe.ingredients}\n"
            if recipe.cuisine:
                recipe_text += f"Cuisine: {recipe.cuisine}\n"
            if recipe.meal_type:
                recipe_text += f"Meal Type: {recipe.meal_type}\n"
            if recipe.difficulty:
                recipe_text += f"Difficulty: {recipe.difficulty}\n"
            recipe_text += f"Instructions: {recipe.instructions}"
            
            # Create document with metadata
            doc = Document(
                page_content=recipe_text,
                metadata={
                    "id": recipe.id,
                    "title": recipe.title,
                    "cuisine": recipe.cuisine or "",
                    "meal_type": recipe.meal_type or "",
                    "difficulty": recipe.difficulty or ""
                }
            )
            documents.append(doc)
            unique_recipes.add(recipe_key)
            added_count += 1
        
        if documents:
            # Add documents to vector store
            vectorstore.add_documents(documents)
            logger.info(f"Added {added_count} new unique recipes to vector store")
        else:
            logger.info("No new unique recipes to add")
        
        # Persist to disk
        vectorstore.persist()
        
        logger.info(f"Successfully created embeddings for {len(recipes)} recipes")
        
        return EmbeddingResponse(
            success=True,
            message=f"Successfully created embeddings for {len(recipes)} recipes",
            count=len(recipes)
        )
        
    except Exception as e:
        logger.error(f"Error creating embeddings: {str(e)}")
        raise HTTPException(status_code=500, detail=f"Failed to create embeddings: {str(e)}")

@app.post("/search/recipes", response_model=SearchResponse)
async def search_recipes(query: RecipeQuery):
    """Search recipes using RAG based on ingredients and preferences"""
    try:
        embeddings, vectorstore, chat_model = get_langchain_components()
        
        # Create search query
        search_text = f"Ingredients: {', '.join(query.ingredients)}"
        if query.meal_type:
            search_text += f" Meal type: {query.meal_type}"
        if query.difficulty:
            search_text += f" Difficulty: {query.difficulty}"
        
        # Search vector store
        results = vectorstore.similarity_search_with_score(
            search_text,
            k=query.limit
        )
        
        logger.info(f"Raw search results: {len(results)} documents found")
        
        # Format results with deduplication
        recipes = []
        seen_titles = set()
        
        for i, (doc, score) in enumerate(results):
            logger.info(f"Processing document {i}: metadata={doc.metadata}, content_type={type(doc.page_content)}")
            # Handle bytes objects in metadata
            def safe_get_metadata(key):
                value = doc.metadata.get(key)
                if isinstance(value, bytes):
                    return value.decode('utf-8', errors='ignore')
                return value
            
            # Handle bytes in page_content as well
            content = doc.page_content
            if isinstance(content, bytes):
                content = content.decode('utf-8', errors='ignore')
            
            title = safe_get_metadata("title")
            
            # Skip if we've already seen this recipe title
            if title.lower().strip() in seen_titles:
                logger.info(f"Skipping duplicate recipe in results: {title}")
                continue
            
            seen_titles.add(title.lower().strip())
            
            recipes.append({
                "id": safe_get_metadata("id"),
                "title": title,
                "cuisine": safe_get_metadata("cuisine"),
                "meal_type": safe_get_metadata("meal_type"),
                "difficulty": safe_get_metadata("difficulty"),
                "content": content,
                "similarity_score": float(score)
            })
        
        logger.info(f"Found {len(recipes)} recipes for query: {search_text}")
        
        # Debug: Log the recipes structure
        logger.info(f"Recipes structure: {recipes}")
        
        try:
            response = SearchResponse(
                success=True,
                recipes=recipes,
                count=len(recipes)
            )
            logger.info("SearchResponse created successfully")
            return response
        except Exception as e:
            logger.error(f"Error creating SearchResponse: {str(e)}")
            logger.error(f"Recipes data: {recipes}")
            raise HTTPException(status_code=500, detail=f"Failed to create response: {str(e)}")
        
    except Exception as e:
        logger.error(f"Error searching recipes: {str(e)}")
        raise HTTPException(status_code=500, detail=f"Failed to search recipes: {str(e)}")

@app.post("/search/recipes/enhanced", response_model=SearchResponse)
async def enhanced_recipe_search(query: EnhancedRecipeQuery):
    """Enhanced recipe search using AI with RAG context for intelligent meal recommendations"""
    logger.info(f"ENHANCED SEARCH REQUEST: meal_type={query.meal_type}, ingredients={query.ingredients}")
    try:
        embeddings, vectorstore, chat_model = get_langchain_components()
        
        # VALIDATION STEP: Check if requested filters exist in database
        available_filters = get_available_filters_data()
        
        # Validate meal type (case-insensitive)
        if query.meal_type and query.meal_type.lower() != "any":
            available_meal_types_lower = [mt.lower() for mt in available_filters["meal_types"]]
            if query.meal_type.lower() not in available_meal_types_lower:
                logger.info(f"VALIDATION FAILED: Meal type '{query.meal_type}' not available. Available: {available_filters['meal_types']}")
                return SearchResponse(
                    success=True,
                    recipes=[],
                    count=0
                )
        
        # Validate difficulty (case-insensitive)
        if query.difficulty and query.difficulty.lower() != "any":
            available_difficulties_lower = [d.lower() for d in available_filters["difficulties"]]
            if query.difficulty.lower() not in available_difficulties_lower:
                logger.info(f"VALIDATION FAILED: Difficulty '{query.difficulty}' not available. Available: {available_filters['difficulties']}")
                return SearchResponse(
                    success=True,
                    recipes=[],
                    count=0
                )
        
        # Validate cuisine (case-insensitive)
        if query.cuisine and query.cuisine.lower() != "any":
            available_cuisines_lower = [c.lower() for c in available_filters["cuisines"]]
            if query.cuisine.lower() not in available_cuisines_lower:
                logger.info(f"VALIDATION FAILED: Cuisine '{query.cuisine}' not available. Available: {available_filters['cuisines']}")
                return SearchResponse(
                    success=True,
                    recipes=[],
                    count=0
                )
        
        logger.info("VALIDATION PASSED: All requested filters are available in database")
        
        # Build search query with filters
        search_text = f"Ingredients: {', '.join(query.ingredients)}"
        if query.meal_type and query.meal_type.lower() != "any":
            search_text += f" Meal type: {query.meal_type}"
        if query.difficulty and query.difficulty.lower() != "any":
            search_text += f" Difficulty: {query.difficulty}"
        if query.cuisine and query.cuisine.lower() != "any":
            search_text += f" Cuisine: {query.cuisine}"
        
        # Search vector store for relevant recipes
        results = vectorstore.similarity_search_with_score(
            search_text,
            k=min(query.limit * 2, 20)  # Get more results for AI to choose from
        )
        
        logger.info(f"Found {len(results)} potential recipes for enhanced search")
        
        if not results:
            return SearchResponse(
                success=True,
                recipes=[],
                count=0
            )
        
        # Prepare context for AI with deduplication
        recipe_context = []
        seen_titles = set()
        
        for doc, score in results:
            # Handle bytes objects in metadata
            def safe_get_metadata(key):
                value = doc.metadata.get(key)
                if isinstance(value, bytes):
                    return value.decode('utf-8', errors='ignore')
                return value
            
            # Handle bytes in page_content
            content = doc.page_content
            if isinstance(content, bytes):
                content = content.decode('utf-8', errors='ignore')
            
            title = safe_get_metadata("title")
            
            # Skip if we've already seen this recipe title
            if title.lower().strip() in seen_titles:
                logger.info(f"Skipping duplicate recipe in enhanced search: {title}")
                continue
            
            seen_titles.add(title.lower().strip())
            
            recipe_context.append({
                "title": title,
                "cuisine": safe_get_metadata("cuisine"),
                "meal_type": safe_get_metadata("meal_type"),
                "difficulty": safe_get_metadata("difficulty"),
                "content": content,
                "similarity_score": float(score)
            })
        
        # Apply strict filtering by requested criteria
        filtered_context = recipe_context
        logger.info(f"FILTERING: Starting with {len(recipe_context)} recipes")
        
        if query.meal_type and query.meal_type.lower() != "any":
            filtered_context = [recipe for recipe in filtered_context 
                              if recipe.get("meal_type", "").lower() == query.meal_type.lower()]
            logger.info(f"FILTERING: After meal_type filter: {len(filtered_context)} recipes")
        
        if query.difficulty and query.difficulty.lower() != "any":
            filtered_context = [recipe for recipe in filtered_context 
                              if recipe.get("difficulty", "").lower() == query.difficulty.lower()]
            logger.info(f"FILTERING: After difficulty filter: {len(filtered_context)} recipes")
        
        if query.cuisine and query.cuisine.lower() != "any":
            filtered_context = [recipe for recipe in filtered_context 
                              if recipe.get("cuisine", "").lower() == query.cuisine.lower()]
            logger.info(f"FILTERING: After cuisine filter: {len(filtered_context)} recipes")
        
        # If no recipes match after filtering, return empty result
        if not filtered_context:
            logger.info(f"FILTERING: No recipes found matching all criteria - returning empty result")
            return SearchResponse(
                success=True,
                recipes=[],
                count=0
            )
        
        # Use AI to intelligently rank and select the best recipes from the filtered set
        ai_prompt = f"""
        You are a culinary expert. Based on the user's available ingredients and preferences, select and rank the best recipe recommendations.

        User Preferences:
        - Ingredients: {', '.join(query.ingredients)}
        - Meal Type: {query.meal_type or 'Any'}
        - Difficulty: {query.difficulty or 'Any'}
        - Prep Time: {query.prep_time or 'Any'}
        - Dietary Preference: {query.dietary_preference or 'Any'}
        - Cuisine: {query.cuisine or 'Any'}

        Available Recipes (already validated and filtered):
        {json.dumps(filtered_context, indent=2)}

        Instructions:
        1. The recipes above have already been validated and filtered to match the user's preferences
        2. Rank these recipes based on:
           - How well they use the user's available ingredients
           - Relevance to their meal type and preferences
           - Cooking difficulty and prep time preferences
           - Overall recipe quality and appeal
        3. Apply additional dietary filtering if specified (veg/nonveg/vegan)
        4. Return exactly {min(query.limit, len(filtered_context))} best recipes
        5. Prioritize recipes that make the best use of available ingredients

        IMPORTANT: Return ONLY a valid JSON array with the selected recipes. Each recipe must have this exact structure:
        [
            {{
                "title": "Recipe Title",
                "cuisine": "Cuisine Type",
                "meal_type": "Meal Type",
                "difficulty": "Difficulty Level",
                "content": "Full recipe content",
                "similarity_score": 0.85
            }}
        ]

        Do not include any text before or after the JSON array. Return only the JSON.
        """
        
        # Get AI recommendations
        ai_response = chat_model.invoke(ai_prompt)
        ai_content = ai_response.content
        
        # Parse AI response and extract recipes
        try:
            logger.info(f"AI processing {len(filtered_context)} validated recipes")
            
            # Clean the AI response
            cleaned_content = ai_content.strip()
            
            # Try to extract JSON from AI response
            if "```json" in cleaned_content:
                json_start = cleaned_content.find("```json") + 7
                json_end = cleaned_content.find("```", json_start)
                cleaned_content = cleaned_content[json_start:json_end].strip()
            elif "```" in cleaned_content:
                json_start = cleaned_content.find("```") + 3
                json_end = cleaned_content.find("```", json_start)
                cleaned_content = cleaned_content[json_start:json_end].strip()
            
            # Try to find JSON array boundaries
            if cleaned_content.startswith('[') and cleaned_content.endswith(']'):
                pass  # Already a JSON array
            elif '[' in cleaned_content and ']' in cleaned_content:
                start_idx = cleaned_content.find('[')
                end_idx = cleaned_content.rfind(']') + 1
                cleaned_content = cleaned_content[start_idx:end_idx]
            
            selected_recipes = json.loads(cleaned_content)
            
            # Ensure we have the right number of recipes
            if len(selected_recipes) > query.limit:
                selected_recipes = selected_recipes[:query.limit]
            
            logger.info(f"AI selected {len(selected_recipes)} recipes from {len(filtered_context)} validated options")
            
            return SearchResponse(
                success=True,
                recipes=selected_recipes,
                count=len(selected_recipes)
            )
            
        except json.JSONDecodeError as e:
            logger.error(f"Failed to parse AI response: {e}")
            logger.error(f"AI response: {ai_content}")
            
            # Fallback to similarity-based ranking of the already filtered recipes
            sorted_recipes = sorted(filtered_context, key=lambda x: x.get("similarity_score", 0), reverse=True)
            final_recipes = sorted_recipes[:query.limit]
            
            logger.info(f"Fallback: returning {len(final_recipes)} recipes based on similarity from validated set")
            
            return SearchResponse(
                success=True,
                recipes=final_recipes,
                count=len(final_recipes)
            )
        
    except Exception as e:
        logger.error(f"Error in enhanced recipe search: {str(e)}")
        raise HTTPException(status_code=500, detail=f"Failed to perform enhanced search: {str(e)}")

@app.get("/collections/{collection_name}/count")
async def get_collection_count(collection_name: str):
    """Get the count of documents in a collection"""
    try:
        embeddings, vectorstore, chat_model = get_langchain_components()
        
        # Get collection count
        count = len(vectorstore.get()["ids"]) if vectorstore.get() else 0
        
        return {"count": count}
        
    except Exception as e:
        logger.error(f"Error getting collection count: {str(e)}")
        raise HTTPException(status_code=500, detail=f"Failed to get collection count: {str(e)}")

@app.get("/collections/{collection_name}/details")
async def get_collection_details(collection_name: str, limit: int = 5):
    """Get details of documents in a collection (for viewing embeddings)"""
    try:
        embeddings, vectorstore, chat_model = get_langchain_components()
        
        # Get collection data
        collection_data = vectorstore.get()
        if not collection_data or not collection_data["ids"]:
            return {"message": "Collection is empty", "data": []}
        
        # Limit the number of results
        ids = collection_data["ids"][:limit]
        documents = collection_data["documents"][:limit]
        metadatas = collection_data["metadatas"][:limit]
        
        # Format results
        results = []
        for i in range(len(ids)):
            # Handle bytes objects in metadata
            def safe_metadata_value(value):
                if isinstance(value, bytes):
                    return value.decode('utf-8', errors='ignore')
                return value
            
            # Clean metadata
            clean_metadata = {}
            if metadatas[i]:
                for key, value in metadatas[i].items():
                    clean_metadata[key] = safe_metadata_value(value)
            
            # Handle bytes in document content
            doc_content = documents[i]
            if isinstance(doc_content, bytes):
                doc_content = doc_content.decode('utf-8', errors='ignore')
            
            results.append({
                "id": ids[i],
                "document": doc_content[:200] + "..." if len(doc_content) > 200 else doc_content,  # Truncate long content
                "metadata": clean_metadata
            })
        
        return {
            "collection_name": collection_name,
            "total_count": len(collection_data["ids"]),
            "showing": len(results),
            "data": results
        }
        
    except Exception as e:
        logger.error(f"Error getting collection details: {str(e)}")
        raise HTTPException(status_code=500, detail=f"Failed to get collection details: {str(e)}")

def get_available_filters_data():
    """Helper function to get available filter options from the database"""
    try:
        embeddings, vectorstore, chat_model = get_langchain_components()
        
        # Get all documents with metadata
        collection_data = vectorstore.get()
        if not collection_data or not collection_data["metadatas"]:
            return {
                "meal_types": [],
                "difficulties": [],
                "cuisines": [],
                "total_recipes": 0
            }
        
        # Extract unique values for each filter type
        meal_types = set()
        difficulties = set()
        cuisines = set()
        
        for metadata in collection_data["metadatas"]:
            if metadata:
                # Handle meal_type
                meal_type = metadata.get("meal_type", "")
                if isinstance(meal_type, bytes):
                    meal_type = meal_type.decode('utf-8', errors='ignore')
                if meal_type and meal_type.strip():
                    meal_types.add(meal_type.strip())
                
                # Handle difficulty
                difficulty = metadata.get("difficulty", "")
                if isinstance(difficulty, bytes):
                    difficulty = difficulty.decode('utf-8', errors='ignore')
                if difficulty and difficulty.strip():
                    difficulties.add(difficulty.strip())
                
                # Handle cuisine
                cuisine = metadata.get("cuisine", "")
                if isinstance(cuisine, bytes):
                    cuisine = cuisine.decode('utf-8', errors='ignore')
                if cuisine and cuisine.strip():
                    cuisines.add(cuisine.strip())
        
        return {
            "meal_types": sorted(list(meal_types)),
            "difficulties": sorted(list(difficulties)),
            "cuisines": sorted(list(cuisines)),
            "total_recipes": len(collection_data["ids"])
        }
        
    except Exception as e:
        logger.error(f"Error getting available filters: {str(e)}")
        return {
            "meal_types": [],
            "difficulties": [],
            "cuisines": [],
            "total_recipes": 0
        }

@app.get("/available-filters")
async def get_available_filters():
    """Get available filter options from the database"""
    try:
        return get_available_filters_data()
    except Exception as e:
        logger.error(f"Error getting available filters: {str(e)}")
        raise HTTPException(status_code=500, detail=f"Failed to get available filters: {str(e)}")

@app.delete("/collections/{collection_name}")
async def clear_collection(collection_name: str):
    """Clear a collection (for testing/reset purposes)"""
    try:
        embeddings, vectorstore, chat_model = get_langchain_components()
        
        # Get all documents first to get their IDs
        all_data = vectorstore._collection.get()
        if all_data and all_data.get("ids"):
            # Delete all documents by their IDs
            vectorstore._collection.delete(ids=all_data["ids"])
            vectorstore.persist()
            logger.info(f"Cleared {len(all_data['ids'])} documents from collection: {collection_name}")
        else:
            logger.info(f"Collection {collection_name} is already empty")
        
        return {"message": f"Collection {collection_name} cleared successfully"}
        
    except Exception as e:
        logger.error(f"Error clearing collection: {str(e)}")
        raise HTTPException(status_code=500, detail=f"Failed to clear collection: {str(e)}")

if __name__ == "__main__":
    import uvicorn
    uvicorn.run(app, host="0.0.0.0", port=8001)
