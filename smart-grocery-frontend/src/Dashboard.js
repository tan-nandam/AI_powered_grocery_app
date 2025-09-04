import React, { useState, useEffect } from 'react';
import axios from 'axios';
import './Dashboard.css';

const Dashboard = ({ user, onLogout }) => {
  const [activeSection, setActiveSection] = useState('dashboard');
  const [sidebarCollapsed, setSidebarCollapsed] = useState(false);
  const [currentUser, setCurrentUser] = useState(user);
  const [showLogoutDropdown, setShowLogoutDropdown] = useState(false);
  
  // Dashboard dynamic data
  const [recentReceipts, setRecentReceipts] = useState([]);
  const [inventoryData, setInventoryData] = useState([]);
  const [monthlyBudget, setMonthlyBudget] = useState(300); // Default $300
  const [monthlySpent, setMonthlySpent] = useState(0);
  const [isEditingBudget, setIsEditingBudget] = useState(false);
  const [budgetInput, setBudgetInput] = useState('');
  const [dashboardLoading, setDashboardLoading] = useState(false);
  const [lastDataUpdate, setLastDataUpdate] = useState(Date.now()); // Track data changes

  // Session persistence - check localStorage on component mount
  useEffect(() => {
    const storedUser = localStorage.getItem('user');
    const storedToken = localStorage.getItem('token');
    
    console.log('Stored user data:', storedUser);
    console.log('Stored token:', storedToken);
    
    if (storedUser && storedToken) {
      const userData = JSON.parse(storedUser);
      console.log('Parsed user data:', userData);
      setCurrentUser(userData);
    } else {
      // If no stored session, redirect to login
      onLogout();
    }
  }, [onLogout]);

  // Handle clicking outside dropdown to close it
  useEffect(() => {
    const handleClickOutside = (event) => {
      if (showLogoutDropdown && !event.target.closest('.user-profile')) {
        setShowLogoutDropdown(false);
      }
    };

    document.addEventListener('mousedown', handleClickOutside);
    return () => {
      document.removeEventListener('mousedown', handleClickOutside);
    };
  }, [showLogoutDropdown]);

  const userInitials = currentUser?.firstName?.charAt(0) || 'U';
  
  console.log('Current user:', currentUser);
  console.log('User initials:', userInitials);
  console.log('Show logout dropdown:', showLogoutDropdown);

  const handleLogout = () => {
    localStorage.removeItem('user');
    localStorage.removeItem('token');
    onLogout();
  };

  const toggleLogoutDropdown = () => {
    setShowLogoutDropdown(!showLogoutDropdown);
  };

  // Fetch dashboard data
  const fetchDashboardData = async () => {
    setDashboardLoading(true);
    try {
      const token = localStorage.getItem('token');
      const headers = token ? { Authorization: `Bearer ${token}` } : {};
      
      // Get all grocery items (no date filtering for dashboard)
      const inventoryResponse = await axios.get(`http://localhost:8080/api/grocery-items`, {
        headers
      });
      
      const items = typeof inventoryResponse.data === 'string' ? JSON.parse(inventoryResponse.data) : inventoryResponse.data;
      setInventoryData(items);
      
      // Calculate total spent (all items)
      const totalSpent = items.reduce((sum, item) => sum + parseFloat(item.totalSpent || 0), 0);
      setMonthlySpent(totalSpent);
      
      // Group items by receipt date for recent receipts
      const receiptGroups = items.reduce((groups, item) => {
        const receiptDate = item.receiptDate;
        if (!groups[receiptDate]) {
          groups[receiptDate] = [];
        }
        groups[receiptDate].push(item);
        return groups;
      }, {});
      
      // Get last 5 unique receipt dates
      const sortedDates = Object.keys(receiptGroups).sort((a, b) => new Date(b) - new Date(a)).slice(0, 5);
      console.log('Receipt groups found:', Object.keys(receiptGroups).length);
      console.log('Sorted dates:', sortedDates);
      
      const receipts = sortedDates.map((date, index) => ({
        id: `#${String(index + 1).padStart(3, '0')}`,
        date: date,
        displayDate: formatReceiptDate(date),
        itemCount: receiptGroups[date].length,
        totalAmount: receiptGroups[date].reduce((sum, item) => sum + parseFloat(item.totalSpent || 0), 0)
      }));
      
      console.log('Generated receipts:', receipts);
      setRecentReceipts(receipts);
      
    } catch (error) {
      console.error('Error fetching dashboard data:', error);
    } finally {
      setDashboardLoading(false);
    }
  };

  // Function to refresh dashboard data (called when DB changes)
  const refreshDashboardData = () => {
    setLastDataUpdate(Date.now());
    if (activeSection === 'dashboard') {
      fetchDashboardData();
    }
  };

  // Format receipt date for display
  const formatReceiptDate = (dateString) => {
    const date = new Date(dateString);
    const today = new Date();
    const yesterday = new Date(today);
    yesterday.setDate(yesterday.getDate() - 1);
    
    // Calculate days difference
    const timeDiff = today.getTime() - date.getTime();
    const daysDiff = Math.floor(timeDiff / (1000 * 3600 * 24));
    
    if (date.toDateString() === today.toDateString()) {
      return 'Today';
    } else if (date.toDateString() === yesterday.toDateString()) {
      return 'Yesterday';
    } else if (daysDiff <= 7 && daysDiff > 1) {
      // Show "3 days ago", "5 days ago", etc. for recent dates
      return `${daysDiff} days ago`;
    } else {
      // Show full date for older dates
      return date.toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' });
    }
  };

  // Handle budget editing
  const handleBudgetEdit = () => {
    setBudgetInput(monthlyBudget.toString());
    setIsEditingBudget(true);
  };

  const handleBudgetSave = () => {
    const newBudget = parseFloat(budgetInput);
    if (!isNaN(newBudget) && newBudget > 0) {
      setMonthlyBudget(newBudget);
      localStorage.setItem('monthlyBudget', newBudget.toString());
    }
    setIsEditingBudget(false);
  };

  const handleBudgetCancel = () => {
    setIsEditingBudget(false);
    setBudgetInput('');
  };

  // Load budget from localStorage on mount
  useEffect(() => {
    const savedBudget = localStorage.getItem('monthlyBudget');
    if (savedBudget) {
      setMonthlyBudget(parseFloat(savedBudget));
    }
  }, []);

  // Initial dashboard load on component mount
  useEffect(() => {
    if (activeSection === 'dashboard') {
      setDashboardLoading(true);
    }
  }, []);

  // Fetch dashboard data when component mounts or when activeSection changes to dashboard
  useEffect(() => {
    if (activeSection === 'dashboard') {
      fetchDashboardData();
    }
  }, [activeSection]);

  // Global function to refresh dashboard (can be called from other components)
  window.refreshDashboard = refreshDashboardData;

  // Get budget progress and color
  const getBudgetStatus = () => {
    const percentage = (monthlySpent / monthlyBudget) * 100;
    let color = '#42b883'; // Green (good)
    let status = 'Good';
    
    if (percentage >= 90) {
      color = '#e74c3c'; // Red (over budget)
      status = 'Over Budget';
    } else if (percentage >= 75) {
      color = '#f39c12'; // Orange (warning)
      status = 'High';
    } else if (percentage >= 50) {
      color = '#3498db'; // Blue (moderate)
      status = 'Moderate';
    }
    
    return { percentage: Math.min(percentage, 100), color, status };
  };

  const renderDashboard = () => (
    <div className="dashboard-content">
      <div className="welcome-section">
        <h1>Welcome back, {currentUser?.firstName} {currentUser?.lastName}!</h1>
        <p>Here's what's happening with your grocery tracking today.</p>
      </div>
      
      {dashboardLoading ? (
        <div className="dashboard-loading">
          <div className="spinner-container">
            <div className="spinner"></div>
            <p>Loading your dashboard...</p>
          </div>
        </div>
      ) : (
        <div className="dashboard-widgets">
        <div className="widget recent-runs">
          <div className="widget-header">
            <h3>Recent Receipts</h3>
            <a href="#view-more" onClick={() => setActiveSection('upload-receipt')}>View more</a>
          </div>
          <div className="widget-content">
            {recentReceipts.length > 0 ? (
              recentReceipts.map((receipt, index) => (
                <div key={index} className="receipt-item">
                  <span className="receipt-id">{receipt.id}</span>
                  <span className="receipt-date">{receipt.displayDate}</span>
                  <span className="receipt-amount">${receipt.totalAmount.toFixed(2)}</span>
                </div>
              ))
            ) : (
              <div className="no-data">
                <p>No receipts uploaded this month</p>
                <button 
                  className="upload-first-receipt"
                  onClick={() => setActiveSection('upload-receipt')}
                >
                  Upload First Receipt
                </button>
              </div>
            )}
          </div>
        </div>

        <div className="widget open-items">
          <div className="widget-header">
            <h3>Inventory Items</h3>
            <a href="#see-all" onClick={() => setActiveSection('grocery-tracker')}>See all</a>
          </div>
          <div className="widget-content">
            <div className="item-count">
              <span className="count-number">{inventoryData.reduce((sum, item) => sum + item.quantity, 0)}</span>
              <span className="count-label">Total Items</span>
            </div>
            <div className="item-breakdown">
              <span className="breakdown-item">
                <span className="dot critical"></span>
                {inventoryData.filter(item => item.expiryStatus === 'Expired' || item.expiryStatus === 'Expiring Soon').length} Expiring Soon
              </span>
              <span className="breakdown-item">
                <span className="dot medium"></span>
                {inventoryData.filter(item => item.expiryStatus === 'Fresh').length} Fresh
              </span>
              <span className="breakdown-item">
                <span className="dot low"></span>
                {inventoryData.filter(item => item.expiryStatus === 'Unknown').length} Unknown
              </span>
            </div>
          </div>
        </div>

        <div className="widget quick-actions">
          <div className="widget-header">
            <h3>Quick Actions</h3>
          </div>
          <div className="widget-content">
            <button 
              className="action-btn primary"
              onClick={() => setActiveSection('upload-receipt')}
            >
              <span className="icon">📷</span>
              Upload Receipt
            </button>
            <button 
              className="action-btn secondary"
              onClick={() => setActiveSection('grocery-tracker')}
            >
              <span className="icon">📦</span>
              View Inventory
            </button>
            <button 
              className="action-btn secondary"
              onClick={() => setActiveSection('recommended-meals')}
            >
              <span className="icon">🍽️</span>
              Meal Ideas
            </button>
            <button 
              className="action-btn secondary"
              onClick={() => setActiveSection('ask-agent')}
            >
              <span className="icon">🤖</span>
              Ask an Agent
            </button>
          </div>
        </div>

        <div className="widget coverage-score">
          <div className="widget-header">
            <h3>Budget Status</h3>
            <button 
              className="edit-budget-btn"
              onClick={handleBudgetEdit}
              title="Edit Budget"
            >
              ✏️
            </button>
          </div>
          <div className="widget-content">
            <div className="score-display">
              <span className="score-number">${monthlySpent.toFixed(2)}</span>
              <span className="score-label">Total Spent</span>
            </div>
            <div className="budget-info">
              <div className="budget-limits">
                {isEditingBudget ? (
                  <div className="budget-edit">
                    <input
                      type="number"
                      value={budgetInput}
                      onChange={(e) => setBudgetInput(e.target.value)}
                      placeholder="Enter budget"
                      className="budget-input"
                    />
                    <button onClick={handleBudgetSave} className="save-btn">✓</button>
                    <button onClick={handleBudgetCancel} className="cancel-btn">✗</button>
                  </div>
                ) : (
                  <span className="budget-limit">Budget: ${monthlyBudget.toFixed(2)}</span>
                )}
              </div>
              <span className={`budget-status ${getBudgetStatus().status.toLowerCase().replace(' ', '-')}`}>
                {getBudgetStatus().status}
              </span>
            </div>
            <div className="score-indicator">
              <div className="progress-bar">
                <div 
                  className="progress-fill" 
                  style={{ 
                    width: `${getBudgetStatus().percentage}%`,
                    backgroundColor: getBudgetStatus().color
                  }}
                ></div>
              </div>
              <div className="budget-remaining">
                ${Math.max(0, monthlyBudget - monthlySpent).toFixed(2)} remaining
              </div>
            </div>
          </div>
        </div>
      </div>
      )}
    </div>
  );

  const renderUploadReceipt = () => (
    <div className="grocery-tracker-content">
      <div className="tracker-header">
        <h1>Upload Receipt</h1>
        <p>Upload receipts and extract grocery items with AI</p>
      </div>
      
      <GroceryTracker />
    </div>
  );

  const renderGroceryTracker = () => (
    <div className="grocery-tracker-content">
      <div className="tracker-header">
        <h1>Grocery Tracker</h1>
        <p>View and manage your grocery inventory</p>
      </div>
      
      <GroceryInventory />
    </div>
  );

  const renderRecommendedMeals = () => (
    <div className="recommended-meals-content">
      <div className="meals-header">
        <h1>Recommended Meals</h1>
        <p>AI-powered meal suggestions based on your grocery items with YouTube videos</p>
      </div>
      
      <MealRecommendations />
    </div>
  );

  const renderAskAgent = () => (
    <div className="ask-agent-content">
      <div className="agent-header">
        <h1>Ask an Agent</h1>
        <p>Get help and answers from our AI assistant</p>
      </div>
      
      <div className="coming-soon">
        <h3>🤖 AI Assistant</h3>
        <p>Ask questions about your groceries, get cooking tips, nutritional advice, and more from our intelligent assistant!</p>
      </div>
    </div>
  );

  return (
    <div className="dashboard-container">
      {/* Left Sidebar */}
      <div className={`sidebar ${sidebarCollapsed ? 'collapsed' : ''}`}>
        <div className="sidebar-header">
          <button 
            className="menu-toggle"
            onClick={() => setSidebarCollapsed(!sidebarCollapsed)}
          >
            ☰
          </button>
          <div className="logo">K</div>
        </div>

        <nav className="sidebar-nav">
          <div className="nav-section">
            <h4 className={sidebarCollapsed ? 'hidden' : ''}>WORKFLOW</h4>
            <ul>
              <li className={activeSection === 'dashboard' ? 'active' : ''}>
                <button onClick={() => setActiveSection('dashboard')} title="Home">
                  <span className="icon">🏠</span>
                  <span className="label">Home</span>
                </button>
              </li>
              <li className={activeSection === 'upload-receipt' ? 'active' : ''}>
                <button onClick={() => setActiveSection('upload-receipt')} title="Upload Receipt">
                  <span className="icon">📄</span>
                  <span className="label">Upload Receipt</span>
                </button>
              </li>
              <li className={activeSection === 'grocery-tracker' ? 'active' : ''}>
                <button onClick={() => setActiveSection('grocery-tracker')} title="Grocery Tracker">
                  <span className="icon">🛒</span>
                  <span className="label">Grocery Tracker</span>
                </button>
              </li>
              <li className={activeSection === 'recommended-meals' ? 'active' : ''}>
                <button onClick={() => setActiveSection('recommended-meals')} title="Recommended Meals">
                  <span className="icon">🍽️</span>
                  <span className="label">Recommended Meals</span>
                </button>
              </li>
              <li className={activeSection === 'ask-agent' ? 'active' : ''}>
                <button onClick={() => setActiveSection('ask-agent')} title="Ask an Agent">
                  <span className="icon">🤖</span>
                  <span className="label">Ask an Agent</span>
                </button>
              </li>
            </ul>
          </div>
        </nav>
      </div>

      {/* Main Content */}
      <div className="main-content">
        {/* Top Header */}
        <header className="top-header">
          <div className="header-left">
            <h2>
              {activeSection === 'dashboard' && 'Dashboard'}
              {activeSection === 'upload-receipt' && 'Upload Receipt'}
              {activeSection === 'grocery-tracker' && 'Grocery Tracker'}
              {activeSection === 'recommended-meals' && 'Recommended Meals'}
              {activeSection === 'ask-agent' && 'Ask an Agent'}
            </h2>
          </div>
          <div className="header-right">
            <div className="user-profile" onClick={toggleLogoutDropdown}>
              <span className="user-name">{currentUser?.firstName} {currentUser?.lastName}</span>
              <button className="dropdown-arrow">▼</button>
              
              {showLogoutDropdown && (
                <div className="logout-dropdown">
                  <button className="logout-btn" onClick={handleLogout}>
                    <span className="icon">🚪</span>
                    Logout
                  </button>
                </div>
              )}
            </div>
          </div>
        </header>

        {/* Content Area */}
        <div className="content-area">
          {activeSection === 'dashboard' && renderDashboard()}
          {activeSection === 'upload-receipt' && renderUploadReceipt()}
          {activeSection === 'grocery-tracker' && renderGroceryTracker()}
          {activeSection === 'recommended-meals' && renderRecommendedMeals()}
          {activeSection === 'ask-agent' && renderAskAgent()}
        </div>
      </div>
    </div>
  );
};

// GroceryTracker Component with Real Backend Integration
const GroceryTracker = () => {
  const [file, setFile] = useState(null);
  const [groceryItems, setGroceryItems] = useState([]);
  const [loading, setLoading] = useState(false);
  const [showAddItemModal, setShowAddItemModal] = useState(false);
  const [newItem, setNewItem] = useState({ name: '', quantity: 1, price: '', category: '' });
  const [feedbackMsg, setFeedbackMsg] = useState('');
  const [rawResponse, setRawResponse] = useState('');
  const [receiptTimestamp, setReceiptTimestamp] = useState(null);
  const [showConfirmModal, setShowConfirmModal] = useState(false);
  const [saving, setSaving] = useState(false);

  const handleFileChange = (e) => {
    setFile(e.target.files[0]);
  };

  const handleUpload = async () => {
    if (!file) return;
    setLoading(true);
    const formData = new FormData();
    formData.append("file", file);

    try {
      // Get token from localStorage
      const token = localStorage.getItem('token');
      const headers = {
        "Content-Type": "multipart/form-data",
      };
      if (token) {
        headers.Authorization = `Bearer ${token}`;
      }
      
      const res = await axios.post("http://localhost:8080/api/upload", formData, {
        headers,
      });
      
      let data = res.data;
      let parsed = [];
      
      // Try to parse as JSON array
      try {
        if (typeof data === "string") {
          parsed = JSON.parse(data);
        } else {
          parsed = data;
        }
        
        // Debug logging
        console.log("Raw backend response:", data);
        console.log("Parsed items:", parsed);
        console.log("Number of items:", parsed.length);
        
        // Check for duplicates
        const itemNames = parsed.map(item => item.displayName || item.item);
        const duplicates = itemNames.filter((item, index) => itemNames.indexOf(item) !== index);
        if (duplicates.length > 0) {
          console.warn("Duplicate items detected:", duplicates);
        }
        
        // Remove duplicates based on item name and price
        const uniqueItems = parsed.filter((item, index, arr) => {
          const itemKey = `${item.displayName || item.item}-${item.price}`;
          return arr.findIndex(i => `${i.displayName || i.item}-${i.price}` === itemKey) === index;
        });
        
        if (uniqueItems.length !== parsed.length) {
          console.log(`Removed ${parsed.length - uniqueItems.length} duplicate items`);
        }
        
        // Store items in temporary state with timestamp
        setGroceryItems(uniqueItems);
        setReceiptTimestamp(new Date().toISOString());
        setRawResponse("");
      } catch (e) {
        setGroceryItems([]);
        setRawResponse(data);
      }
    } catch (error) {
      setGroceryItems([]);
      setRawResponse("Error: " + (error.response?.data || error.message));
    }
    setLoading(false);
  };

  const handleRemoveItem = (itemToRemove, indexToRemove) => {
    // Remove only the specific instance by index
    setGroceryItems(groceryItems.filter((item, index) => index !== indexToRemove));
    setFeedbackMsg(`Removed '${itemToRemove.displayName || itemToRemove.item}' from list.`);
    setTimeout(() => setFeedbackMsg(""), 2000);
  };

  const handleAddItem = async () => {
    if (!newItem.name || !newItem.price) return;
    
    try {
      let category = newItem.category;
      
      // If no category provided, classify using LLM
      if (!category || category === '') {
        try {
          const classifyResponse = await axios.post('http://localhost:8080/api/classify-item', {
            itemName: newItem.name
          });
          category = classifyResponse.data.category;
        } catch (error) {
          console.error('Error classifying item:', error);
          category = 'Other';
        }
      }
      
      // Generate display name for manually added item
      let displayName = newItem.name;
      try {
        const displayNameResponse = await axios.post('http://localhost:8080/api/generate-display-name', {
          itemName: newItem.name
        });
        displayName = displayNameResponse.data.displayName || newItem.name;
      } catch (error) {
        console.error('Error generating display name:', error);
        displayName = newItem.name; // Fallback to original name
      }

      // Add to temporary state (no API call to save yet)  
      setGroceryItems([...groceryItems, {
        item: newItem.name,
        qty: newItem.quantity,
        price: newItem.quantity * parseFloat(newItem.price), // Calculate total price = quantity × unit price
        category: category,
        displayName: displayName
      }]);
      
      setFeedbackMsg(`Added '${newItem.name}' to list.`);
      setTimeout(() => setFeedbackMsg(""), 2000);
      setNewItem({ name: '', quantity: 1, price: '', category: '' });
      setShowAddItemModal(false);
    } catch (error) {
      console.error('Error adding item:', error);
    }
  };

  const categories = ['Dairy', 'Bakery', 'Produce', 'Meat', 'Grains', 'Snacks', 'Beverages', 'Other'];

  const handleSaveToDatabase = async () => {
    if (groceryItems.length === 0) return;
    
    setSaving(true);
    try {
      // Get token from localStorage
      const token = localStorage.getItem('token');
      const headers = token ? { Authorization: `Bearer ${token}` } : {};
      
      // Save all items to database with receipt timestamp
      const savePromises = groceryItems.map(item => 
        axios.post("http://localhost:8080/api/feedback/add-item", {
          item: item.item,
          qty: item.qty,
          price: parseFloat(item.price),
          category: item.category,
          displayName: item.displayName, // Include display name for database storage
          receiptTimestamp: receiptTimestamp,
          existsInDb: item.existsInDb || false  // Preserve the existsInDb flag
        }, { headers })
      );
      
      await Promise.all(savePromises);
      
      setFeedbackMsg(`Successfully saved ${groceryItems.length} items to database!`);
      setTimeout(() => setFeedbackMsg(""), 3000);
      
      // Refresh dashboard data since database changed
      if (window.refreshDashboard) {
        window.refreshDashboard();
      }
      
      // Clear temporary state
      setGroceryItems([]);
      setReceiptTimestamp(null);
      setShowConfirmModal(false);
      // Don't clear file - user might want to upload same receipt again
    } catch (error) {
      console.error('Error saving items to database:', error);
      setFeedbackMsg('Error saving items to database. Please try again.');
      setTimeout(() => setFeedbackMsg(""), 3000);
    }
    setSaving(false);
  };

  return (
    <div className="grocery-tracker">
      {/* Upload Section */}
      <div className="upload-section">
        <div className="upload-card">
          <h3>Upload Receipt</h3>
          <p>Upload a photo or PDF of your grocery receipt to extract items</p>
          <div className="upload-area">
            <input 
              type="file" 
              accept="image/*,application/pdf" 
              onChange={handleFileChange}
              id="file-upload"
            />
            <label htmlFor="file-upload" className="upload-button">
              {file ? file.name : 'Choose File'}
            </label>
          </div>
          <button 
            onClick={handleUpload} 
            disabled={loading || !file}
            className="upload-btn"
          >
            {loading ? 'Processing...' : 'Upload & Extract'}
          </button>
        </div>
      </div>

      {/* Feedback Message */}
      {feedbackMsg && (
        <div className="feedback-message success">{feedbackMsg}</div>
      )}

      {/* Items Display */}
      {groceryItems.length > 0 && (
        <div className="items-section">
          <div className="section-header">
            <h3>Extracted Items</h3>
            <div className="section-actions">
              <button 
                className="add-item-btn"
                onClick={() => setShowAddItemModal(true)}
              >
                + Add Item
              </button>
              <button 
                className="submit-btn"
                onClick={() => setShowConfirmModal(true)}
                disabled={groceryItems.length === 0}
              >
                Save to Database
              </button>
            </div>
          </div>
          
          <div className="items-grid">
            {groceryItems.map((item, index) => (
              <div key={`${item.item}-${item.price}-${index}`} className="item-tile">
                <button 
                  className="remove-btn"
                  onClick={() => handleRemoveItem(item, index)}
                  title="Remove item"
                >
                  ✕
                </button>
                <div className="item-content">
                  <h4>{item.displayName || item.item}</h4>
                  {item.displayName && item.displayName !== item.item && (
                    <div className="original-name">({item.item})</div>
                  )}
                  <div className="item-details">
                    <span className="quantity">Qty: {item.qty}</span>
                    <span className="price">${item.price}</span>
                  </div>
                  <div className="category-badge">{item.category || 'Other'}</div>
                </div>
              </div>
            ))}
          </div>
        </div>
      )}

      {/* Raw Response Display (for debugging) */}
      {rawResponse && (
        <div className="raw-response">
          <h3>Raw OCR Response:</h3>
          <pre>{rawResponse}</pre>
        </div>
      )}

      {/* Add Item Modal */}
      {showAddItemModal && (
        <div className="modal-overlay">
          <div className="modal">
            <div className="modal-header">
              <h3>Add New Item</h3>
              <button 
                className="close-btn"
                onClick={() => setShowAddItemModal(false)}
              >
                ✕
              </button>
            </div>
            <div className="modal-content">
              <div className="form-group">
                <label>Item Name</label>
                <input
                  type="text"
                  value={newItem.name}
                  onChange={(e) => setNewItem({...newItem, name: e.target.value})}
                  placeholder="Enter item name"
                />
              </div>
              <div className="form-row">
                <div className="form-group">
                  <label>Quantity</label>
                  <input
                    type="number"
                    value={newItem.quantity}
                    onChange={(e) => setNewItem({...newItem, quantity: parseInt(e.target.value)})}
                    min="1"
                  />
                </div>
                <div className="form-group">
                  <label>Price ($)</label>
                  <input
                    type="number"
                    step="0.01"
                    value={newItem.price}
                    onChange={(e) => setNewItem({...newItem, price: e.target.value})}
                    placeholder="0.00"
                  />
                </div>
              </div>
              <div className="form-group">
                <label>Category (Auto-classified by AI)</label>
                <select
                  value={newItem.category}
                  onChange={(e) => setNewItem({...newItem, category: e.target.value})}
                >
                  <option value="">Let AI classify automatically</option>
                  <option value="Dairy">Dairy</option>
                  <option value="Bakery">Bakery</option>
                  <option value="Produce">Produce</option>
                  <option value="Meat">Meat</option>
                  <option value="Grains">Grains</option>
                  <option value="Snacks">Snacks</option>
                  <option value="Beverages">Beverages</option>
                  <option value="Frozen">Frozen</option>
                  <option value="Canned">Canned</option>
                  <option value="Condiments">Condiments</option>
                  <option value="Spices">Spices</option>
                  <option value="Personal Care">Personal Care</option>
                  <option value="Household">Household</option>
                  <option value="Other">Other</option>
                </select>
                <small style={{ color: '#65676b', fontSize: '0.875rem' }}>
                  Leave empty to let AI automatically classify the item
                </small>
              </div>
            </div>
            <div className="modal-footer">
              <button 
                className="cancel-btn"
                onClick={() => setShowAddItemModal(false)}
              >
                Cancel
              </button>
              <button 
                className="save-btn"
                onClick={handleAddItem}
              >
                Add Item
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Confirmation Modal */}
      {showConfirmModal && (
        <div className="modal-overlay">
          <div className="modal">
            <div className="modal-header">
              <h3>Confirm Save</h3>
              <button 
                className="close-btn"
                onClick={() => setShowConfirmModal(false)}
              >
                ✕
              </button>
            </div>
            <div className="modal-content">
              <p>Are you sure you want to save {groceryItems.length} items to the database?</p>
              <p className="receipt-info">Receipt Date: {receiptTimestamp ? new Date(receiptTimestamp).toLocaleString() : 'N/A'}</p>
            </div>
            <div className="modal-footer">
              <button 
                className="cancel-btn"
                onClick={() => setShowConfirmModal(false)}
              >
                Cancel
              </button>
              <button 
                className="save-btn"
                onClick={handleSaveToDatabase}
                disabled={saving}
              >
                {saving ? 'Saving...' : 'Confirm Save'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

// GroceryInventory Component with Date Range Picker
const GroceryInventory = () => {
  const [groceryItems, setGroceryItems] = useState([]);
  const [loading, setLoading] = useState(false);
  const [selectedDateRange, setSelectedDateRange] = useState(() => {
    const today = new Date();
    const weekAgo = new Date(today);
    weekAgo.setDate(today.getDate() - 7);
    return {
      startDate: weekAgo,
      endDate: today,
      label: `${weekAgo.toLocaleDateString('en-US', { month: 'short', day: 'numeric' })} - ${today.toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' })}`
    };
  });
  const [showDatePicker, setShowDatePicker] = useState(false);
  const [tempDateRange, setTempDateRange] = useState(null);
  const [feedbackMsg, setFeedbackMsg] = useState('');
  const [consumeQuantities, setConsumeQuantities] = useState({}); // Track consume quantities for each item

  // Helper function to get week start and end dates
  function getWeekDates(date) {
    const d = new Date(date);
    const day = d.getDay();
    const diff = d.getDate() - day; // First day of week (Sunday)
    const startDate = new Date(d.setDate(diff));
    const endDate = new Date(startDate);
    endDate.setDate(startDate.getDate() + 6);
    
    return {
      start: startDate,
      end: endDate,
      label: `${startDate.toLocaleDateString('en-US', { month: 'short', day: 'numeric' })} - ${endDate.toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' })}`
    };
  }

  // Load grocery items for selected date range
  const loadGroceryItems = async (dateRange) => {
    setLoading(true);
    try {
      const token = localStorage.getItem('token');
      const headers = token ? { Authorization: `Bearer ${token}` } : {};
      
      const startDate = dateRange.startDate.toISOString().split('T')[0];
      const endDate = dateRange.endDate.toISOString().split('T')[0];
      
      const response = await axios.get(`http://localhost:8080/api/grocery-items`, {
        params: { startDate, endDate },
        headers
      });
      
      const items = typeof response.data === 'string' ? JSON.parse(response.data) : response.data;
      
      // Remove duplicates based on item name and receipt date
      const uniqueItems = items.filter((item, index, arr) => {
        const itemKey = `${item.itemName}-${item.receiptDate}-${item.price}`;
        return arr.findIndex(i => `${i.itemName}-${i.receiptDate}-${i.price}` === itemKey) === index;
      });
      
      console.log(`Removed ${items.length - uniqueItems.length} duplicate items`);
      setGroceryItems(uniqueItems);
    } catch (error) {
      console.error('Error fetching grocery items:', error);
      setGroceryItems([]);
    }
    setLoading(false);
  };

  // Load items when component mounts or date range changes
  useEffect(() => {
    loadGroceryItems(selectedDateRange);
    setConsumeQuantities({}); // Reset consume quantities when date range changes
  }, [selectedDateRange]);

  // Initialize consume quantities when items load
  useEffect(() => {
    const initialQuantities = {};
    groceryItems.forEach(item => {
      initialQuantities[item.id] = 1; // Default to 1
    });
    setConsumeQuantities(initialQuantities);
  }, [groceryItems]);

  // Date picker functions
  const handleDateRangeSelect = (startDate, endDate) => {
    setTempDateRange({
      startDate: new Date(startDate),
      endDate: new Date(endDate),
      label: `${new Date(startDate).toLocaleDateString('en-US', { month: 'short', day: 'numeric' })} - ${new Date(endDate).toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' })}`
    });
  };

  const handleDatePickerDone = () => {
    if (tempDateRange) {
      setSelectedDateRange(tempDateRange);
      setTempDateRange(null);
    }
    setShowDatePicker(false);
  };

  const handleDatePickerCancel = () => {
    setTempDateRange(null);
    setShowDatePicker(false);
  };

  // Mark item as completed (partial or full)
  const markItemCompleted = async (itemId, itemName, quantityToComplete, totalQuantity) => {
    try {
      const token = localStorage.getItem('token');
      const headers = token ? { Authorization: `Bearer ${token}` } : {};
      
      if (quantityToComplete >= totalQuantity) {
        // Complete entire item - use DELETE endpoint
        await axios.delete(`http://localhost:8080/api/grocery-items/${itemId}`, { headers });
        
        // Remove item from local state
        setGroceryItems(groceryItems.filter(item => item.id !== itemId));
        setFeedbackMsg(`✅ "${itemName}" completely consumed!`);
      } else {
        // Partial completion - use PUT endpoint
        await axios.put(`http://localhost:8080/api/grocery-items/${itemId}/complete`, {
          quantityToComplete: quantityToComplete
        }, { headers });
        
        // Update item quantity in local state
        setGroceryItems(groceryItems.map(item => 
          item.id === itemId 
            ? { ...item, quantity: item.quantity - quantityToComplete }
            : item
        ));
        setFeedbackMsg(`✅ "${itemName}" - ${quantityToComplete} consumed, ${totalQuantity - quantityToComplete} remaining`);
      }
      
      // Refresh dashboard data since database changed
      if (window.refreshDashboard) {
        window.refreshDashboard();
      }
      
      setTimeout(() => setFeedbackMsg(''), 3000);
    } catch (error) {
      console.error('Error marking item as completed:', error);
      setFeedbackMsg('❌ Error marking item as completed');
      setTimeout(() => setFeedbackMsg(''), 3000);
    }
  };

  // Handle +/- buttons for consume quantity
  const updateConsumeQuantity = (itemId, delta, maxQuantity) => {
    setConsumeQuantities(prev => {
      const currentQty = prev[itemId] || 1;
      const newQty = Math.max(1, Math.min(maxQuantity, currentQty + delta));
      return { ...prev, [itemId]: newQty };
    });
  };

  // Handle consume action with selected quantity
  const handleCompleteItem = (item) => {
    const quantityToComplete = consumeQuantities[item.id] || 1;
    markItemCompleted(item.id, item.itemName, quantityToComplete, item.quantity);
  };

  // Group items by category
  const groupedItems = groceryItems.reduce((groups, item) => {
    const category = item.category || 'Other';
    if (!groups[category]) {
      groups[category] = [];
    }
    groups[category].push(item);
    return groups;
  }, {});

  return (
    <div className="grocery-inventory">
      {/* Date Range Selector */}
      <div className="date-range-selector">
        <button 
          className="date-range-btn" 
          onClick={() => setShowDatePicker(true)}
        >
          <span className="calendar-icon">📅</span>
          <div className="date-range-display">
            <h3>{selectedDateRange.label}</h3>
            <p>Custom Date Range</p>
          </div>
          <span className="dropdown-arrow">▼</span>
        </button>
      </div>

      {/* Date Picker Modal */}
      {showDatePicker && (
        <div className="date-picker-modal">
          <div className="date-picker-content">
            <div className="date-picker-header">
              <h3>Select Date Range</h3>
              <button className="close-btn" onClick={handleDatePickerCancel}>✕</button>
            </div>
            <div className="date-picker-body">
              <div className="date-input-row">
                <div className="date-input-group">
                  <label>From</label>
                  <input 
                    type="date" 
                    value={tempDateRange?.startDate?.toISOString().split('T')[0] || selectedDateRange.startDate.toISOString().split('T')[0]}
                    onChange={(e) => {
                      const startDate = new Date(e.target.value);
                      const endDate = tempDateRange?.endDate || selectedDateRange.endDate;
                      handleDateRangeSelect(startDate, endDate);
                    }}
                  />
                </div>
                <div className="date-input-group">
                  <label>To</label>
                  <input 
                    type="date" 
                    value={tempDateRange?.endDate?.toISOString().split('T')[0] || selectedDateRange.endDate.toISOString().split('T')[0]}
                    onChange={(e) => {
                      const endDate = new Date(e.target.value);
                      const startDate = tempDateRange?.startDate || selectedDateRange.startDate;
                      handleDateRangeSelect(startDate, endDate);
                    }}
                  />
                </div>
              </div>
              <div className="quick-ranges">
                <button onClick={() => handleDateRangeSelect(new Date(Date.now() - 7*24*60*60*1000), new Date())}>Last 7 days</button>
                <button onClick={() => handleDateRangeSelect(new Date(Date.now() - 30*24*60*60*1000), new Date())}>Last 30 days</button>
                <button onClick={() => handleDateRangeSelect(new Date(Date.now() - 90*24*60*60*1000), new Date())}>Last 3 months</button>
              </div>
            </div>
            <div className="date-picker-footer">
              <button className="cancel-btn" onClick={handleDatePickerCancel}>Cancel</button>
              <button className="done-btn" onClick={handleDatePickerDone}>Done</button>
            </div>
          </div>
        </div>
      )}

      {/* Feedback Message */}
      {feedbackMsg && (
        <div className="feedback-message success">{feedbackMsg}</div>
      )}

      {/* Loading State */}
      {loading && (
        <div className="loading-state">
          <p>Loading grocery items...</p>
        </div>
      )}

      {/* Items Display */}
      {!loading && (
        <div className="inventory-content">
          {groceryItems.length === 0 ? (
            <div className="empty-state">
              <h3>📦 No Items Found</h3>
              <p>No grocery items found for this week. Try uploading some receipts!</p>
            </div>
          ) : (
            <div className="inventory-table">
              <div className="table-header">
                <h3>📊 Grocery Items ({groceryItems.length} total)</h3>
                <div className="table-stats">
                  <span>Total Items: {groceryItems.reduce((sum, item) => sum + item.quantity, 0)}</span>
                  <span>Total Spent: ${groceryItems.reduce((sum, item) => sum + parseFloat(item.totalSpent || 0), 0).toFixed(2)}</span>
                </div>
              </div>

              {Object.keys(groupedItems).map(category => (
                <div key={category} className="category-section">
                  <h4 className="category-title">{category} ({groupedItems[category].length} items)</h4>
                  <div className="items-table">
                    <div className="table-row table-header-row">
                      <div className="table-cell">Item</div>
                      <div className="table-cell">Quantity</div>
                      <div className="table-cell">Total Spent So Far</div>
                      <div className="table-cell">Expiry Status</div>
                      <div className="table-cell">Action</div>
                    </div>
                    {groupedItems[category].map(item => {
                      // Helper function to get expiry status display
                      const getExpiryDisplay = (status) => {
                        switch(status) {
                          case 'Fresh': return <span className="expiry-fresh">🟢 Fresh</span>;
                          case 'Expiring Soon': return <span className="expiry-soon">🟡 Expiring Soon</span>;
                          case 'Expired': return <span className="expiry-expired">🔴 Expired</span>;
                          default: return <span className="expiry-unknown">⚪ Unknown</span>;
                        }
                      };

                      return (
                        <div key={item.id} className="table-row">
                          <div className="table-cell item-name">{item.itemName}</div>
                          <div className="table-cell">{item.quantity}</div>
                          <div className="table-cell">${parseFloat(item.totalSpent || 0).toFixed(2)}</div>
                          <div className="table-cell">{getExpiryDisplay(item.expiryStatus)}</div>
                          <div className="table-cell">
                            <div className="consume-controls">
                              <button 
                                className="quantity-btn minus"
                                onClick={() => updateConsumeQuantity(item.id, -1, item.quantity)}
                                disabled={consumeQuantities[item.id] <= 1}
                                title="Decrease quantity"
                              >
                                −
                              </button>
                              <span className="consume-quantity">
                                {consumeQuantities[item.id] || 1}
                              </span>
                              <button 
                                className="quantity-btn plus"
                                onClick={() => updateConsumeQuantity(item.id, 1, item.quantity)}
                                disabled={consumeQuantities[item.id] >= item.quantity}
                                title="Increase quantity"
                              >
                                +
                              </button>
                              <button 
                                className="consume-btn"
                                onClick={() => handleCompleteItem(item)}
                                title={`Mark ${consumeQuantities[item.id] || 1} as consumed`}
                              >
                                ✓
                              </button>
                            </div>
                          </div>
                        </div>
                      );
                    })}
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
};

// MealRecommendations Component
const MealRecommendations = () => {
  const [recipes, setRecipes] = useState([]);
  const [loading, setLoading] = useState(false);
  const [loadingMore, setLoadingMore] = useState(false);
  const [hasMore, setHasMore] = useState(true);
  const [filters, setFilters] = useState({
    mealType: '',
    difficulty: '',
    maxPrepTime: ''
  });
  const [activeView, setActiveView] = useState('recommendations'); // 'recommendations' or 'favorites'
  const [selectedVideo, setSelectedVideo] = useState(null);
  const [showVideoModal, setShowVideoModal] = useState(false);
  const [feedbackMsg, setFeedbackMsg] = useState('');

  // Load initial recommendations
  useEffect(() => {
    if (activeView === 'recommendations') {
      loadRecommendations(true);
    } else {
      loadFavorites();
    }
  }, [filters, activeView]);

  const loadRecommendations = async (reset = false) => {
    // Prevent multiple simultaneous requests
    if (loading || loadingMore) {
      return;
    }

    if (reset) {
      setLoading(true);
      // Clear existing recipes immediately when changing filters to show skeleton
      setRecipes([]);
    } else {
      setLoadingMore(true);
    }

    try {
      const token = localStorage.getItem('token');
      const headers = token ? { Authorization: `Bearer ${token}` } : {};
      
      const params = new URLSearchParams({
        mealType: filters.mealType || 'Any',
        difficulty: filters.difficulty || 'Any',
        prepTime: filters.maxPrepTime || 'Any',
        dietaryPreference: 'Any', // Add more filters as needed
        cuisine: 'Any',
        limit: '10'
      });
      
      // 1. Get user's grocery items to use as ingredients
      const inventoryResponse = await axios.get(`http://localhost:8080/api/grocery-items`, { headers });
      const ingredients = inventoryResponse.data.map(item => item.itemName).join(',');
      
      if (!ingredients) {
        setFeedbackMsg("You don't have any grocery items to get recommendations for. Please add some items first!");
        setLoading(false);
        setLoadingMore(false);
        return;
      }
      
      params.append('ingredients', ingredients);

      const response = await axios.get(`http://localhost:8080/api/recipes/recommendations/complete?${params.toString()}`, { headers });

      let newRecipes = [];
      if (response.data && response.data.ai_recommendations) {
        // The data is now nested, let's process it correctly
        newRecipes = response.data.youtube_videos.map(item => ({
          ...item.recipe,
          videos: item.videos
        }));
      }

      if (reset) {
        setRecipes(newRecipes);
      } else {
        setRecipes(prev => [...prev, ...(newRecipes || [])]);
      }
      
      // Handle cases where backend returns fewer recipes than requested
      setHasMore(response.data.hasMore || false);
      
      // Show message if no recipes found
      if (!newRecipes || newRecipes.length === 0) {
        if (reset) {
          setFeedbackMsg('No recipes found with your current ingredients and filters. Try adjusting your filters or add more ingredients.');
        } else {
          setFeedbackMsg('No more recipes available. Try different filters for more options.');
        }
        setTimeout(() => setFeedbackMsg(''), 5000);
      }
      
    } catch (error) {
      console.error('Error loading meal recommendations:', error);
      setFeedbackMsg('Error loading recommendations. Please try again.');
      setTimeout(() => setFeedbackMsg(''), 3000);
    } finally {
      setLoading(false);
      setLoadingMore(false);
    }
  };

  const loadFavorites = async () => {
    setLoading(true);
    try {
      const token = localStorage.getItem('token');
      const headers = token ? { Authorization: `Bearer ${token}` } : {};
      
      const params = new URLSearchParams({
        mealType: filters.mealType
      });

      const response = await axios.get(`http://localhost:8080/api/favorites?${params}`, { headers });
      const data = typeof response.data === 'string' ? JSON.parse(response.data) : response.data;
      
      setRecipes(data.recipes || []);
      setHasMore(false); // No pagination for favorites
      
    } catch (error) {
      console.error('Error loading favorite recipes:', error);
      setFeedbackMsg('Error loading favorites. Please try again.');
      setTimeout(() => setFeedbackMsg(''), 3000);
    } finally {
      setLoading(false);
    }
  };

  const handleFilterChange = (filterName, value) => {
    setFilters(prev => ({ ...prev, [filterName]: value }));
  };

  const clearFilters = () => {
    setFilters({
      mealType: '',
      difficulty: '',
      maxPrepTime: ''
    });
  };

  const toggleFavorite = async (recipe) => {
    try {
      const token = localStorage.getItem('token');
      const headers = token ? { Authorization: `Bearer ${token}` } : {};
      
      if (recipe.isFavorited) {
        // Remove from favorites
        await axios.delete(`http://localhost:8080/api/favorites/remove?youtubeVideoId=${recipe.youtubeVideoId}`, { headers });
        setFeedbackMsg('Recipe removed from favorites!');
        
        // Update local state
        setRecipes(prev => prev.map(r => 
          r.youtubeVideoId === recipe.youtubeVideoId 
            ? { ...r, isFavorited: false }
            : r
        ));
        
        // If we're in favorites view, remove the recipe
        if (activeView === 'favorites') {
          setRecipes(prev => prev.filter(r => r.youtubeVideoId !== recipe.youtubeVideoId));
        }
        
      } else {
        // Add to favorites
        await axios.post('http://localhost:8080/api/favorites/add', recipe, { headers });
        setFeedbackMsg('Recipe added to favorites!');
        
        // Update local state
        setRecipes(prev => prev.map(r => 
          r.youtubeVideoId === recipe.youtubeVideoId 
            ? { ...r, isFavorited: true }
            : r
        ));
      }
      
      setTimeout(() => setFeedbackMsg(''), 3000);
      
    } catch (error) {
      console.error('Error toggling favorite:', error);
      setFeedbackMsg('Error updating favorites. Please try again.');
      setTimeout(() => setFeedbackMsg(''), 3000);
    }
  };

  const openVideoModal = (recipe) => {
    setSelectedVideo(recipe);
    setShowVideoModal(true);
  };

  const closeVideoModal = () => {
    setSelectedVideo(null);
    setShowVideoModal(false);
  };

  return (
    <div className="meal-recommendations">
      {/* Header with View Toggle */}
      <div className="recommendations-header">
        <div className="view-toggle">
          <button 
            className={`toggle-btn ${activeView === 'recommendations' ? 'active' : ''}`}
            onClick={() => setActiveView('recommendations')}
          >
            🍽️ Recommendations
          </button>
          <button 
            className={`toggle-btn ${activeView === 'favorites' ? 'active' : ''}`}
            onClick={() => setActiveView('favorites')}
          >
            ❤️ Favorites
          </button>
        </div>
      </div>

      {/* Feedback Message */}
      {feedbackMsg && (
        <div className="feedback-message success">{feedbackMsg}</div>
      )}

      {/* Filters */}
      <div className="filters-section">
        <div className="filters-grid">
          <div className="filter-group">
            <label>Meal Type</label>
            <select 
              value={filters.mealType} 
              onChange={(e) => handleFilterChange('mealType', e.target.value)}
              className="filter-select"
            >
              <option value="">Any</option>
              <option value="Breakfast">Breakfast</option>
              <option value="Lunch">Lunch</option>
              <option value="Brunch">Brunch</option>
              <option value="Dinner">Dinner</option>
              <option value="Snack">Snack</option>
              <option value="Dessert">Dessert</option>
              <option value="Soup">Soup</option>
            </select>
          </div>
          
          <div className="filter-group">
            <label>Difficulty</label>
            <select 
              value={filters.difficulty} 
              onChange={(e) => handleFilterChange('difficulty', e.target.value)}
              className="filter-select"
            >
              <option value="">Any</option>
              <option value="Easy">Easy</option>
              <option value="Medium">Medium</option>
              <option value="Hard">Hard</option>
            </select>
          </div>
          
          <div className="filter-group">
            <label>Prep Time</label>
            <select 
              value={filters.maxPrepTime} 
              onChange={(e) => handleFilterChange('maxPrepTime', e.target.value)}
              className="filter-select"
            >
              <option value="">Any</option>
              <option value="15">Under 15 mins</option>
              <option value="30">Under 30 mins</option>
              <option value="60">Under 60 mins</option>
            </select>
          </div>
          <div className="filter-actions">
            <button className="clear-filters-btn" onClick={clearFilters}>
              Clear Filters
            </button>
          </div>
        </div>
      </div>

      {/* Loading State - Show skeleton when loading */}
      {loading && (
        <div className="recipes-grid">
          {[...Array(8)].map((_, index) => (
            <div key={`skeleton-${index}`} className="recipe-card skeleton-card">
              <div className="recipe-thumbnail skeleton-thumbnail">
                <div className="skeleton-image"></div>
                <div className="skeleton-play-overlay"></div>
              </div>
              <div className="recipe-content">
                <div className="recipe-header">
                  <div className="skeleton-title"></div>
                  <div className="skeleton-heart"></div>
                </div>
                <div className="skeleton-description"></div>
                <div className="recipe-meta">
                  <div className="skeleton-meta-item"></div>
                  <div className="skeleton-meta-item"></div>
                  <div className="skeleton-meta-item"></div>
                </div>
                <div className="skeleton-channel"></div>
                <div className="skeleton-ingredients">
                  <div className="skeleton-ingredient-tag"></div>
                  <div className="skeleton-ingredient-tag"></div>
                  <div className="skeleton-ingredient-tag"></div>
                </div>
              </div>
            </div>
          ))}
        </div>
      )}

      {/* Recipes Grid - Show when not loading and has recipes */}
      {!loading && recipes.length > 0 && (
        <div className="recipes-grid">
          {recipes.map((recipe, index) => (
            <div key={recipe.id || index} className="recipe-card">
              <div className="recipe-thumbnail" onClick={() => openVideoModal(recipe)}>
                <img 
                  src={recipe.videos && recipe.videos.length > 0 ? recipe.videos[0].thumbnail : 'https://via.placeholder.com/320x180?text=Recipe+Video'} 
                  alt={recipe.title}
                  onError={(e) => {
                    e.target.src = 'https://via.placeholder.com/320x180?text=Recipe+Video';
                  }}
                />
                <div className="play-overlay">
                  <div className="play-button">▶</div>
                </div>
                <div className="video-duration">{recipe.videos && recipe.videos.length > 0 ? recipe.videos[0].duration : ''}</div>
              </div>
              
              <div className="recipe-content">
                <div className="recipe-header">
                  <h3 className="recipe-title">{recipe.title}</h3>
                  <button 
                    className={`favorite-btn ${recipe.isFavorited ? 'favorited' : ''}`}
                    onClick={() => toggleFavorite(recipe)}
                    title={recipe.isFavorited ? 'Remove from favorites' : 'Add to favorites'}
                  >
                    {recipe.isFavorited ? '❤️' : '🤍'}
                  </button>
                </div>
                
                <p className="recipe-description">{recipe.description}</p>
                
                <div className="recipe-meta">
                  <span className="prep-time">⏱️ {recipe.prepTime}</span>
                  <span className="difficulty">📊 {recipe.difficulty}</span>
                  <span className="meal-type">🍽️ {recipe.mealType}</span>
                </div>
                
                <div className="recipe-channel">
                  <span>📺 {recipe.youtubeChannel}</span>
                </div>
                
                {recipe.usedIngredients && recipe.usedIngredients.length > 0 && (
                  <div className="used-ingredients">
                    <strong>Using your ingredients:</strong>
                    <div className="ingredients-list">
                      {recipe.usedIngredients.slice(0, 3).map((ingredient, i) => (
                        <span key={i} className="ingredient-tag">{ingredient}</span>
                      ))}
                      {recipe.usedIngredients.length > 3 && (
                        <span className="more-ingredients">+{recipe.usedIngredients.length - 3} more</span>
                      )}
                    </div>
                  </div>
                )}
              </div>
            </div>
          ))}
        </div>
      )}

      {/* Empty State */}
      {!loading && recipes.length === 0 && (
        <div className="empty-state">
          <div className="empty-content">
            {activeView === 'recommendations' ? (
              <>
                <h3>🔍 No Recipes Found</h3>
                <p>Try adjusting your filters or add more items to your inventory for better recommendations.</p>
                <button 
                  className="primary-btn"
                  onClick={() => loadRecommendations(true)}
                >
                  Refresh Recommendations
                </button>
              </>
            ) : (
              <>
                <h3>❤️ No Favorite Recipes Yet</h3>
                <p>Start browsing recommendations and add recipes to your favorites!</p>
                <button 
                  className="primary-btn"
                  onClick={() => setActiveView('recommendations')}
                >
                  Browse Recommendations
                </button>
              </>
            )}
          </div>
        </div>
      )}

      {/* Load More Button */}
      {!loading && activeView === 'recommendations' && recipes.length > 0 && (
        <div className="load-more-section">
          {hasMore ? (
            <button 
              className="load-more-btn"
              onClick={() => loadRecommendations(false)}
              disabled={loadingMore}
            >
              {loadingMore ? 'Loading More...' : 'Load More Recipes'}
            </button>
          ) : (
            <div className="end-of-results">
              <p>You've reached the end of recommendations!</p>
              <p>Try adjusting your filters or add more items to your inventory for different suggestions.</p>
            </div>
          )}
        </div>
      )}

      {/* Video Modal */}
      {showVideoModal && selectedVideo && (
        <div className="video-modal-overlay" onClick={closeVideoModal}>
          <div className="video-modal-content" onClick={(e) => e.stopPropagation()}>
            <div className="modal-header">
              <h3>{selectedVideo.videos && selectedVideo.videos[0] ? selectedVideo.videos[0].title : selectedVideo.title}</h3>
              <button className="close-btn" onClick={closeVideoModal}>✕</button>
            </div>
            <div className="video-container">
              {selectedVideo.videos && selectedVideo.videos[0] && selectedVideo.videos[0].videoId ? (
                <iframe
                  width="100%"
                  height="400"
                  src={`https://www.youtube.com/embed/${selectedVideo.videos[0].videoId}?autoplay=1`}
                  title={selectedVideo.videos[0].title}
                  frameBorder="0"
                  allow="accelerometer; autoplay; clipboard-write; encrypted-media; gyroscope; picture-in-picture"
                  allowFullScreen
                ></iframe>
              ) : (
                <div className="video-unavailable">
                  <div className="unavailable-content">
                    <h4>Video Not Available</h4>
                    <p>Sorry, no video tutorial is available for this recipe at the moment.</p>
                    <p>You can still view the recipe details and ingredients below.</p>
                  </div>
                </div>
              )}
            </div>
            <div className="video-info">
              <div className="video-meta">
                <span>📺 {selectedVideo.youtubeChannel}</span>
                <span>⏱️ {selectedVideo.prepTime}</span>
                <span>📊 {selectedVideo.difficulty}</span>
              </div>
              <div className="recipe-details">
                <p><strong>Description:</strong> {selectedVideo.description}</p>
                {selectedVideo.ingredients && selectedVideo.ingredients.length > 0 && (
                  <div className="modal-ingredients">
                    <strong>Ingredients needed:</strong>
                    <ul>
                      {selectedVideo.ingredients.map((ingredient, index) => (
                        <li key={index}>{ingredient}</li>
                      ))}
                    </ul>
                  </div>
                )}
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
};

export default Dashboard; 