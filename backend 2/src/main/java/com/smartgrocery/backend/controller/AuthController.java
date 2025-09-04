package com.smartgrocery.backend.controller;

import com.smartgrocery.backend.dto.AuthResponse;
import com.smartgrocery.backend.dto.LoginRequest;
import com.smartgrocery.backend.dto.RegisterRequest;
import com.smartgrocery.backend.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@CrossOrigin(origins = "*")
public class AuthController {
    
    @Autowired
    private AuthService authService;
    
    @GetMapping("/test")
    public ResponseEntity<String> test() {
        return ResponseEntity.ok("Backend is working! Authentication service is ready.");
    }
    
    @GetMapping("/test-protected")
    public ResponseEntity<String> testProtected() {
        return ResponseEntity.ok("Protected endpoint working! JWT authentication successful.");
    }
    
    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        try {
            System.out.println("Received registration request for: " + request.getEmail());
            AuthResponse response = authService.register(request);
            System.out.println("Registration response: " + response.isSuccess());
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            System.err.println("Registration controller error: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().body(AuthResponse.error("Registration failed: " + e.getMessage()));
        }
    }
    
    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        try {
            System.out.println("Received login request for: " + request.getEmail());
            AuthResponse response = authService.login(request);
            System.out.println("Login response: " + response.isSuccess());
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            System.err.println("Login controller error: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.badRequest().body(AuthResponse.error("Login failed: " + e.getMessage()));
        }
    }
} 