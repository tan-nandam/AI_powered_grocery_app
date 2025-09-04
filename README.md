# Smart Grocery App - AI-Powered Grocery Management

A comprehensive smart grocery management application that combines traditional web development with cutting-edge AI technologies to provide an intelligent grocery shopping and meal planning experience.

## 🚀 Features

### Core Functionality
- **User Authentication**: Complete JWT-based authentication system with registration and login
- **Receipt Processing**: OCR-powered receipt scanning with AI-powered item extraction
- **Inventory Management**: Track grocery items with expiry dates and quantity management
- **AI Recipe Recommendations**: RAG-powered recipe suggestions based on current inventory
- **Recipe Database**: Comprehensive recipe storage with detailed information
- **YouTube Integration**: Recipe recommendations include cooking videos

### Advanced AI Features
- **Semantic Search**: Vector-based recipe matching using ChromaDB
- **Intelligent Parsing**: AI extracts grocery items from receipt text using OpenAI
- **Smart Recommendations**: Context-aware recipe suggestions with multiple filters
- **Multi-modal Integration**: Text + video content for enhanced user experience

## 🏗️ Architecture

This is a full-stack microservices application built with:

- **Frontend**: React.js with modern hooks and responsive design
- **Backend**: Spring Boot REST API with JWT authentication
- **AI Service**: Python FastAPI service with LangChain integration
- **Database**: PostgreSQL with ChromaDB for vector storage
- **Infrastructure**: Docker containerization for easy deployment

## 🛠️ Technology Stack

### Frontend
- React 19.1.0
- Axios for HTTP requests
- Custom CSS with responsive design
- Local storage for session management

### Backend
- Spring Boot 3.5.3
- Java 21
- Spring Security with JWT
- PostgreSQL with JPA/Hibernate
- Maven for dependency management

### AI Services
- Python FastAPI
- LangChain for RAG implementation
- OpenAI GPT for text processing
- ChromaDB for vector storage
- Tesseract OCR for receipt processing

### External APIs
- Spoonacular API for recipe data
- YouTube API for cooking videos
- OpenAI API for AI processing

## 📁 Project Structure

```
smart_grocery_app/
├── smart-grocery-frontend/     # React frontend application
├── backend/                    # Spring Boot backend API
├── langchain-service/          # Python AI service
├── docker-compose.yml          # Docker orchestration
└── README.md
```

## 🚀 Getting Started

### Prerequisites
- Docker and Docker Compose
- Java 21 (for local development)
- Node.js (for frontend development)
- Python 3.8+ (for AI service)

### Quick Start with Docker

1. **Clone the repository**
   ```bash
   git clone https://github.com/tan-nandam/AI_powered_grocery_app.git
   cd AI_powered_grocery_app
   ```

2. **Set up environment variables**
   Copy the example environment file and configure your API keys:
   ```bash
   cp env.example .env
   ```
   
   Then edit the `.env` file with your actual API keys:
   ```env
   OPENAI_API_KEY=your_openai_api_key_here
   SPOONACULAR_API_KEY=your_spoonacular_api_key_here
   JWT_SECRET=your-256-bit-secret-key-here
   ```

3. **Start the application**
   ```bash
   docker-compose up --build
   ```

4. **Access the application**
   - Frontend: http://localhost:3000
   - Backend API: http://localhost:8080
   - AI Service: http://localhost:8001
   - ChromaDB: http://localhost:8000

### Manual Setup (Development)

#### Backend Setup
```bash
cd backend
./mvnw clean install
./mvnw spring-boot:run
```

#### Frontend Setup
```bash
cd smart-grocery-frontend
npm install
npm start
```

#### AI Service Setup
```bash
cd langchain-service
python -m venv venv
source venv/bin/activate  # On Windows: venv\Scripts\activate
pip install -r requirements.txt
python main.py
```

## 📊 Database Schema

### Users Table
- User authentication and profile data
- JWT token management

### Food Items Table
- Grocery inventory with expiry tracking
- Quantity and price management
- Receipt date tracking

### Recipes Table
- Recipe storage with JSON fields for complex data
- Integration with Spoonacular API
- Vector embeddings for AI search

## 🔧 API Endpoints

### Authentication
- `POST /api/auth/register` - User registration
- `POST /api/auth/login` - User login
- `GET /api/auth/test` - Service health check

### Receipt Processing
- `POST /api/upload` - Upload receipt for OCR processing
- `POST /api/feedback/add-item` - Add extracted items to inventory

### Inventory Management
- `GET /api/grocery-items` - Get user's inventory
- `DELETE /api/grocery-items/{id}` - Remove items
- `PUT /api/grocery-items/{id}/complete` - Mark items as consumed

### Recipe Recommendations
- `GET /api/recipes/recommendations/complete` - AI-powered recommendations
- `GET /api/recipes/recommendations/inventory-based` - Based on current inventory
- `GET /api/meal-recommendations` - Enhanced meal suggestions

## 🤖 AI Features

### RAG (Retrieval-Augmented Generation)
- Vector-based recipe search using ChromaDB
- Semantic matching of ingredients to recipes
- Context-aware recommendations

### Intelligent Receipt Processing
- OCR text extraction using Tesseract
- AI-powered item classification and extraction
- Automatic expiry date prediction

### Smart Recommendations
- Multi-criteria filtering (meal type, difficulty, prep time, dietary preferences)
- YouTube video integration for cooking instructions
- Personalized suggestions based on user inventory

## 🐳 Docker Configuration

The application uses Docker Compose for orchestration:

- **Backend Container**: Spring Boot application (Port 8080)
- **LangChain Service Container**: Python AI service (Port 8001)
- **ChromaDB Container**: Vector database (Port 8000)
- **Network Configuration**: Inter-service communication
- **Volume Management**: Persistent data storage

## 📱 User Interface

### Dashboard Features
- Recent receipts overview
- Inventory management with expiry tracking
- Budget tracking and spending analysis
- AI-powered recipe recommendations
- Favorites management

### Responsive Design
- Mobile-first approach
- Cross-platform compatibility
- Modern UI/UX with intuitive navigation

## 🔒 Security Features

- JWT-based authentication
- Password encryption
- CORS configuration
- Input validation
- SQL injection prevention

## 📈 Performance Optimizations

- Vector database for fast recipe search
- Caching mechanisms
- Optimized database queries
- Efficient image processing

## 🧪 Testing

The application includes comprehensive testing:
- Unit tests for backend services
- Integration tests for API endpoints
- Frontend component testing
- End-to-end testing capabilities

## 📝 Contributing

1. Fork the repository
2. Create a feature branch (`git checkout -b feature/amazing-feature`)
3. Commit your changes (`git commit -m 'Add some amazing feature'`)
4. Push to the branch (`git push origin feature/amazing-feature`)
5. Open a Pull Request

## 📄 License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.

## 👨‍💻 Author

**Tanush Anandam**
- GitHub: [@tan-nandam](https://github.com/tan-nandam)
- Project Link: [https://github.com/tan-nandam/AI_powered_grocery_app](https://github.com/tan-nandam/AI_powered_grocery_app)

## 🙏 Acknowledgments

- OpenAI for AI processing capabilities
- Spoonacular for recipe data
- LangChain for RAG implementation
- Spring Boot and React communities
- All open-source contributors

## 📞 Support

If you have any questions or need help, please open an issue in the GitHub repository.

---

**Built with ❤️ using modern AI technologies**
