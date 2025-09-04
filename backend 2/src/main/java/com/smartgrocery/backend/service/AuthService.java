package com.smartgrocery.backend.service;

import com.smartgrocery.backend.dto.AuthResponse;
import com.smartgrocery.backend.dto.LoginRequest;
import com.smartgrocery.backend.dto.RegisterRequest;
import com.smartgrocery.backend.entity.User;
import com.smartgrocery.backend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Optional;

@Service
public class AuthService {
    
    @Autowired
    private UserRepository userRepository;
    
    @Autowired
    private JwtService jwtService;
    
    @Autowired
    private PasswordEncoder passwordEncoder;
    
    public AuthResponse register(RegisterRequest request) {
        try {
            System.out.println("Registration attempt for email: " + request.getEmail());
            
            // Check if passwords match
            if (!request.getPassword().equals(request.getConfirmPassword())) {
                System.out.println("Password mismatch for email: " + request.getEmail());
                return AuthResponse.error("Passwords do not match");
            }
            
            // Check if email already exists
            if (userRepository.existsByEmail(request.getEmail())) {
                System.out.println("Email already exists: " + request.getEmail());
                return AuthResponse.error("Email already registered");
            }
            
            // Create new user (automatically verified)
            User user = new User();
            user.setFirstName(request.getFirstName());
            user.setLastName(request.getLastName());
            user.setEmail(request.getEmail());
            user.setPhoneNumber(request.getPhoneNumber());
            user.setPassword(passwordEncoder.encode(request.getPassword()));
            user.setIsVerified(true);
            user.setCreatedAt(LocalDateTime.now());
            user.setUpdatedAt(LocalDateTime.now());
            
            // Save user
            User savedUser = userRepository.save(user);
            System.out.println("User saved successfully with ID: " + savedUser.getId());
            
            // Generate JWT token for immediate login
            String token = jwtService.generateToken(savedUser);
            System.out.println("JWT token generated successfully");
            
            return new AuthResponse("Registration successful! You are now logged in.", token, true, 
                savedUser.getFirstName(), savedUser.getLastName(), savedUser.getEmail());
            
        } catch (Exception e) {
            System.err.println("Registration exception details:");
            System.err.println("Exception type: " + e.getClass().getName());
            System.err.println("Exception message: " + e.getMessage());
            e.printStackTrace();
            return AuthResponse.error("Registration failed: " + e.getMessage());
        }
    }
    
    public AuthResponse login(LoginRequest request) {
        try {
            System.out.println("Login attempt for email: " + request.getEmail());
            
            Optional<User> userOpt = userRepository.findByEmail(request.getEmail());
            if (userOpt.isEmpty()) {
                System.out.println("User not found for email: " + request.getEmail());
                return AuthResponse.error("Invalid email or password");
            }
            
            User user = userOpt.get();
            System.out.println("User found: " + user.getEmail() + ", Verified: " + user.getIsVerified());
            
            // Check if user is verified
            if (!user.getIsVerified()) {
                System.out.println("User not verified: " + request.getEmail());
                return AuthResponse.error("Account not verified. Please contact support.");
            }
            
            // Check password
            if (!passwordEncoder.matches(request.getPassword(), user.getPassword())) {
                System.out.println("Password mismatch for email: " + request.getEmail());
                return AuthResponse.error("Invalid email or password");
            }
            
            System.out.println("Password verified successfully for: " + request.getEmail());
            
            // Generate JWT token
            String token = jwtService.generateToken(user);
            System.out.println("JWT token generated successfully for login");
            
            return new AuthResponse("Login successful!", token, true, 
                user.getFirstName(), user.getLastName(), user.getEmail());
            
        } catch (Exception e) {
            System.err.println("Login exception details:");
            System.err.println("Exception type: " + e.getClass().getName());
            System.err.println("Exception message: " + e.getMessage());
            e.printStackTrace();
            return AuthResponse.error("Login failed: " + e.getMessage());
        }
    }
} 